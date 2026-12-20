package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.AppEventLog.Hint
import com.droiddeck.launcher.session.AppEventLog.ModelFailure
import android.content.Context
import java.io.File
import java.io.FileOutputStream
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
        target(context, model).let { it.isFile && it.length() == model.size }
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

    private fun hex(digest: ByteArray) = digest.joinToString("") { "%02x".format(it.toInt() and 255) }

    @Synchronized
    fun verifiedFile(context: Context, model: AiModelCatalog.Model = AiModelCatalog.selected(context),
                     checkpoint: () -> Unit = {}): File? {
        val file = target(context, model)
        if (!installed(context, model)) return null
        val stamp = file.length() to file.lastModified()
        if (verified[model.sha] != stamp) {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use { input ->
                val buf = ByteArray(1024 * 1024)
                while (true) {
                    checkpoint()
                    check(!SessionState.running) { "게임 실행으로 AI 모델 확인이 중단되었습니다." }
                    val n = input.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                }
            }
            if (hex(md.digest()) != model.sha) {
                verified.remove(model.sha)
                context.getSharedPreferences(TEST_PREFS, Context.MODE_PRIVATE).edit().remove(model.sha).commit()
                return null
            }
            verified[model.sha] = stamp
        }
        return file
    }

    @Synchronized
    fun download(context: Context, model: AiModelCatalog.Model = AiModelCatalog.selected(context), progress: (Int) -> Unit = {}) =
        transfer(context, model, {}, progress)

    @Synchronized
    fun transfer(context: Context, model: AiModelCatalog.Model, checkpoint: () -> Unit, progress: (Int) -> Unit) = AiGameGate.work {
        checkpoint()
        if (verifiedFile(context, model, checkpoint) != null) return@work
        val dir = directory(context)
        if (!dir.isDirectory && !dir.mkdirs()) throw ModelFailure(Hint.TRANSFER)
        val part = File(dir, "${model.sha}.part")
        val validator = File(dir, "${model.sha}.etag")
        val etag = validator.takeIf { it.isFile && it.length() in 3L..256L }?.readText()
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
        if (dir.usableSpace - 128L * 1024 * 1024 < model.size - offset) throw ModelFailure(Hint.MODEL_SPACE)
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
                    if (!resume) {
                        if (dir.usableSpace + part.length() < model.size + 134217728L) throw ModelFailure(Hint.MODEL_SPACE)
                        validator.delete()
                        FileOutputStream(part).use { it.fd.sync() }
                        if (received != null && received.length <= 256) validator.writeText(received)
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

    internal fun receivePart(part: File, offset: Long, size: Long, sha: String,
                             source: () -> java.io.InputStream, checkpoint: () -> Unit,
                             progress: (Int) -> Unit): Boolean {
        val resume = offset > 0
        val md = MessageDigest.getInstance("SHA-256")
        var count = 0L
        if (resume) progress((offset.toDouble() / size * 100).toInt())
        if (resume) part.inputStream().use { old ->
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
            FileOutputStream(part, resume).use { output ->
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
                output.fd.sync()
            }
        }
        if (count != size) throw ModelFailure(Hint.MODEL_SHORT)
        return hex(md.digest()) == sha
    }
}
