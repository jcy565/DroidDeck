package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.AppEventLog.Hint
import com.droiddeck.launcher.session.AppEventLog.ModelFailure
import android.content.Context
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardOpenOption
import java.nio.channels.FileChannel
import java.nio.channels.Channels
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import com.droiddeck.launcher.session.SessionState

/** Optional, pinned model downloaded only by explicit user action. No prompts are transmitted. */
internal object HighQualityAiModel {
    private fun directory(context: Context) = File(context.noBackupFilesDir, "offline-ai")
    private fun target(context: Context, model: AiModelCatalog.Model) = File(directory(context), "${model.sha}.gguf")
    private const val TEST_PREFS = "ai_model_tests_worker_rss_v4"
    private val verified = mutableMapOf<String, Pair<Long, Long>>()

    fun installed(context: Context, model: AiModelCatalog.Model = AiModelCatalog.selected(context)): Boolean =
        Files.isDirectory(directory(context).toPath(),NOFOLLOW_LINKS) &&
            target(context, model).let { Files.isRegularFile(it.toPath(),NOFOLLOW_LINKS) && it.length() == model.size }
    fun tested(context: Context, model: AiModelCatalog.Model): Boolean =
        installed(context, model) && context.getSharedPreferences(TEST_PREFS, Context.MODE_PRIVATE)
            .getLong(model.sha, 0L) in 1 until OfflineAi.RAM_BUDGET_BYTES
    fun markTested(context: Context, model: AiModelCatalog.Model, peakRss: Long) {
        check(installed(context, model))
        require(peakRss in 1 until OfflineAi.RAM_BUDGET_BYTES)
        check(context.getSharedPreferences(TEST_PREFS, Context.MODE_PRIVATE).edit().putLong(model.sha, peakRss).commit())
    }
    fun measuredPeak(context: Context, model: AiModelCatalog.Model): Long =
        context.getSharedPreferences(TEST_PREFS, Context.MODE_PRIVATE).getLong(model.sha, 0L)
    internal fun readyFile(context: Context, model: AiModelCatalog.Model): File? =
        if (tested(context, model)) verifiedFile(context, model) else null

    internal data class StoredModel(val sha: String, val bytes: Long, val completeFile: Boolean) {
        fun label(context: Context): String {
            val model = listOf(AiModelCatalog.light,AiModelCatalog.standard(context),AiModelCatalog.initial)
                .firstOrNull { it.sha == sha }
            return (model?.name ?: "이전 모델 ${sha.take(8)}") + if (completeFile) "" else " · 부분 다운로드"
        }
    }

    private val modelFileName = Regex("([0-9a-f]{64})\\.(gguf|part|etag)")
    internal fun storedModels(context: Context): List<StoredModel> {
        val dir = directory(context)
        if (!java.nio.file.Files.isDirectory(dir.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS)) return emptyList()
        val entries = dir.listFiles().orEmpty().mapNotNull { file ->
            val match = modelFileName.matchEntire(file.name) ?: return@mapNotNull null
            if (!java.nio.file.Files.isRegularFile(file.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS)) return@mapNotNull null
            match.groupValues[1] to file
        }.groupBy({ it.first },{ it.second })
        return entries.entries.map { (sha,files) ->
            StoredModel(sha,files.sumOf { it.length() },files.any { it.name.endsWith(".gguf") })
        }.sortedBy { it.sha }
    }

    // Deletion is a foreground model operation with a shared AI reservation,
    // never a directory wipe. Recheck the active model at the point of deletion.
    @Synchronized
    internal fun deleteUnused(context: Context, sha: String): Long {
        require(sha.matches(Regex("[0-9a-f]{64}")))
        check(LocalAiSlot.background(Thread.currentThread())) { "AI 모델 작업을 먼저 종료하세요." }
        check(!SessionState.running && SessionState.phase in setOf(
            com.droiddeck.launcher.session.SessionPhase.IDLE,com.droiddeck.launcher.session.SessionPhase.FAILED)) {
            "게임을 먼저 종료하세요."
        }
        require(sha != AiModelCatalog.selected(context).sha) { "현재 사용 중인 모델은 삭제할 수 없어요." }
        val dir = directory(context)
        val noFollow = java.nio.file.LinkOption.NOFOLLOW_LINKS
        require(java.nio.file.Files.isDirectory(dir.toPath(),noFollow))
        val files = listOf("gguf","part","etag").map { File(dir,"$sha.$it") }
        require(files.all { file -> java.nio.file.Files.notExists(file.toPath(),noFollow) ||
            java.nio.file.Files.isRegularFile(file.toPath(),noFollow) }) { "모델 파일 경로가 안전하지 않아요." }
        val present = files.filter { java.nio.file.Files.isRegularFile(it.toPath(),noFollow) }
        require(present.isNotEmpty()) { "이미 삭제되었거나 파일이 없어요." }
        val bytes = present.sumOf { it.length() }
        // A later failed or partial delete cannot leave a stale verification.
        verified.remove(sha)
        check(context.getSharedPreferences(TEST_PREFS, Context.MODE_PRIVATE).edit().remove(sha).commit())
        present.forEach { java.nio.file.Files.delete(it.toPath()) }
        return bytes
    }

    // Existing staging bytes reduce new storage needed whether a transfer can
    // resume or must restart. A restart must recheck real free space after truncation.
    private const val TRANSFER_RESERVE = 128L * 1024 * 1024
    internal fun hasTransferSpace(available: Long, size: Long, stagingBytes: Long): Boolean {
        if (available < 0L || stagingBytes < 0L || size !in 1L..(Long.MAX_VALUE - TRANSFER_RESERVE)) return false
        val total = size + TRANSFER_RESERVE
        return available >= total - stagingBytes.coerceAtMost(total)
    }

    private fun hex(digest: ByteArray) = digest.joinToString("") { "%02x".format(it.toInt() and 255) }

    fun verifiedFile(context: Context, model: AiModelCatalog.Model = AiModelCatalog.selected(context),
                     checkpoint: () -> Unit = {}): File? =
        verifiedFileObserved(context,model,checkpoint,null)

    @Synchronized
    internal fun verifiedFileObserved(context: Context, model: AiModelCatalog.Model,
                                      checkpoint: () -> Unit, progress: ((Long) -> Unit)?): File? {
        val file = target(context, model)
        if (!installed(context, model)) return null
        val stamp = file.length() to file.lastModified()
        if (verified[model.sha] != stamp) {
            val md = MessageDigest.getInstance("SHA-256")
            var bytes = 0L
            var lastPercent = 0L
            checkpoint()
            progress?.invoke(0L)
            Files.newInputStream(file.toPath(),NOFOLLOW_LINKS).buffered().use { input ->
                val buf = ByteArray(1024 * 1024)
                while (true) {
                    checkpoint()
                    check(!SessionState.running) { "게임 실행으로 AI 모델 확인이 중단되었습니다." }
                    val n = input.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                    bytes += n
                    // 100 is reserved for verified SHA, not merely the last byte read.
                    val percent = (bytes.toDouble() / stamp.first * 100.0).toLong().coerceIn(0L,99L)
                    if (percent > lastPercent) {
                        lastPercent = percent
                        progress?.invoke(percent)
                    }
                }
            }
            checkpoint()
            if (bytes != stamp.first || !installed(context,model) ||
                file.lastModified() != stamp.second || hex(md.digest()) != model.sha) {
                verified.remove(model.sha)
                context.getSharedPreferences(TEST_PREFS, Context.MODE_PRIVATE).edit().remove(model.sha).commit()
                return null
            }
            verified[model.sha] = stamp
            progress?.invoke(100L)
        }
        return file
    }

    @Synchronized
    fun download(context: Context, model: AiModelCatalog.Model = AiModelCatalog.selected(context), progress: (Int) -> Unit = {}) =
        transfer(context, model, {}, progress)

    @Synchronized
    fun transfer(context: Context, model: AiModelCatalog.Model, checkpoint: () -> Unit, progress: (Int) -> Unit) =
        transferObserved(context, model, checkpoint, {}, null, progress)

    // A completed local file can skip network, but reading its SHA after a process
    // restart may take time. Expose that distinct, measured phase before transfer.
    @Synchronized
    internal fun transferObserved(context: Context, model: AiModelCatalog.Model, checkpoint: () -> Unit,
                                  onTransfer: () -> Unit, integrity: ((Long) -> Unit)?,
                                  progress: (Int) -> Unit) = AiGameGate.work {
        checkpoint()
        if (verifiedFileObserved(context, model, checkpoint, integrity) != null) return@work
        checkpoint()
        onTransfer()
        val dir = directory(context)
        if (Files.notExists(dir.toPath(),NOFOLLOW_LINKS) && !dir.mkdirs()) throw ModelFailure(Hint.TRANSFER)
        if (!Files.isDirectory(dir.toPath(),NOFOLLOW_LINKS)) throw ModelFailure(Hint.MODEL_FILE)
        val part = File(dir, "${model.sha}.part")
        val validator = File(dir, "${model.sha}.etag")
        requireModelPath(target(context,model))
        requireModelPath(part)
        requireModelPath(validator)
        val etag = validator.takeIf { it.isFile && it.length() in 3L..256L }?.let { ContentTransactions.read(it,256).toString(Charsets.UTF_8) }
            ?.takeIf { it.matches(Regex("""["][a-zA-Z0-9_.:-]+["]""")) }
        // The download may have completed just before pause, process death or game start.
        // Reuse completed bytes only after the same trusted SHA-256 check, before any HTTP.
        if (recoverCompleteModelPart(part, model.size, model.sha, checkActive = { AiGameGate.check(); checkpoint() })) {
            AiGameGate.check(); checkpoint()
            if (!part.renameTo(target(context, model))) throw ModelFailure(Hint.TRANSFER)
            validator.delete()
            val installed = target(context, model)
            verified[model.sha] = installed.length() to installed.lastModified()
            return@work
        }
        val offset = if (etag != null && part.length() in 1L until model.size) part.length() else 0L
        val stagingBytes = if (java.nio.file.Files.isRegularFile(part.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS))
            part.length() else 0L
        if (!hasTransferSpace(dir.usableSpace, model.size, stagingBytes)) throw ModelFailure(Hint.MODEL_SPACE)
        check(!SessionState.running)
        run {
            var url = URL(model.url)
            var connection: HttpURLConnection? = null
            try {
                for (i in 0..5) {
                    checkpoint()
                    check(url.protocol == "https" && url.userInfo == null && url.port in listOf(-1, 443) && (url.host == "huggingface.co" || url.host.endsWith(".huggingface.co") || url.host.endsWith(".hf.co")))
                    val c = AiGameGate.track(url.openConnection() as HttpURLConnection)
                    connection = c
                    c.instanceFollowRedirects = false
                    c.connectTimeout = 15000
                    c.readTimeout = 30000
                    c.setRequestProperty("Accept-Encoding", "identity")
                    if (offset > 0) {
                        c.setRequestProperty("Range", "bytes=$offset-")
                        c.setRequestProperty("If-Range", requireNotNull(etag))
                    }
                    val status = c.responseCode
                    if (status in listOf(301, 302, 303, 307, 308)) {
                        url = URL(url, requireNotNull(c.getHeaderField("Location")))
                        try { c.disconnect() } finally { AiGameGate.release(c) }
                        connection = null
                        continue
                    }
                    checkpoint()
                    val received = c.getHeaderField("ETag")
                    val resume = status == 206 && offset > 0 && etag == received &&
                        c.getHeaderField("Content-Range") == "bytes $offset-${model.size - 1}/${model.size}"
                    if (!resume && status != 200) {
                        if (status == 206 || status == 416) validator.delete()
                        throw ModelFailure(Hint.MODEL_HTTP)
                    }
                    if (resume) {
                        if (!hasTransferSpace(dir.usableSpace, model.size, offset)) throw ModelFailure(Hint.MODEL_SPACE)
                    } else {
                        val reclaimable = if (java.nio.file.Files.isRegularFile(part.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS))
                            part.length() else 0L
                        if (!hasTransferSpace(dir.usableSpace, model.size, reclaimable)) throw ModelFailure(Hint.MODEL_SPACE)
                        validator.delete()
                        FileChannel.open(part.toPath(),StandardOpenOption.CREATE,StandardOpenOption.WRITE,
                            StandardOpenOption.TRUNCATE_EXISTING,NOFOLLOW_LINKS).use { it.force(true) }
                        if (!hasTransferSpace(dir.usableSpace, model.size, 0L)) throw ModelFailure(Hint.MODEL_SPACE)
                        if (received != null && received.length <= 256) {
                            Files.newOutputStream(validator.toPath(),StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE,NOFOLLOW_LINKS)
                                .use { it.write(received.toByteArray(Charsets.UTF_8)) }
                        }
                    }
                    val valid = receivePart(part, if (resume) offset else 0L, model.size, model.sha,
                        { c.inputStream }, { AiGameGate.check(); checkpoint() }, progress)
                    if (!valid) {
                        validator.delete()
                        part.delete()
                        throw ModelFailure(Hint.MODEL_FILE)
                    }
                    AiGameGate.check(); checkpoint()
                    if (!part.renameTo(target(context, model))) throw ModelFailure(Hint.TRANSFER)
                    validator.delete()
                    val installed = target(context, model)
                    verified[model.sha] = installed.length() to installed.lastModified()
                    return@work
                }
                throw ModelFailure(Hint.MODEL_HTTP)
            } finally { connection?.let { try { it.disconnect() } finally { AiGameGate.release(it) } } }
        }
    }

    private fun requireModelPath(file: File) {
        if (!Files.notExists(file.toPath(),NOFOLLOW_LINKS) && !Files.isRegularFile(file.toPath(),NOFOLLOW_LINKS))
            throw ModelFailure(Hint.MODEL_FILE)
    }

    internal fun receivePart(part: File, offset: Long, size: Long, sha: String,
                             source: () -> java.io.InputStream, checkpoint: () -> Unit,
                             progress: (Int) -> Unit): Boolean {
        if (!Files.isDirectory(part.parentFile!!.toPath(),NOFOLLOW_LINKS)) throw ModelFailure(Hint.MODEL_FILE)
        requireModelPath(part)
        val resume = offset > 0
        val md = MessageDigest.getInstance("SHA-256")
        var count = 0L
        if (resume) progress((offset.toDouble() / size * 100).toInt())
        if (resume) Files.newInputStream(part.toPath(),NOFOLLOW_LINKS).use { old ->
            val buffer = ByteArray(1048576)
            while (true) {
                checkpoint()
                val n = old.read(buffer)
                if (n < 0) break
                md.update(buffer, 0, n)
                count += n
            }
            require(count == offset)
        }
        source().buffered().use { input ->
            val mode = if (resume) StandardOpenOption.APPEND else StandardOpenOption.TRUNCATE_EXISTING
            FileChannel.open(part.toPath(),StandardOpenOption.CREATE,StandardOpenOption.WRITE,mode,NOFOLLOW_LINKS).use { channel ->
                val output = Channels.newOutputStream(channel)
                val buf = ByteArray(1024 * 1024)
                var last = -1
                while (true) {
                    checkpoint()
                    check(!Thread.currentThread().isInterrupted) { "다운로드 중단" }
                    val n = input.read(buf)
                    checkpoint()
                    if (n < 0) break
                    check(n.toLong() <= size - count)
                    count += n
                    md.update(buf, 0, n)
                    output.write(buf, 0, n)
                    val pct = (count.toDouble() / size * 100).toInt()
                    if (pct != last) { progress(pct); last = pct }
                }
                channel.force(true)
            }
        }
        if (count != size) throw ModelFailure(Hint.MODEL_SHORT)
        return hex(md.digest()) == sha
    }
}
