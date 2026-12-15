package com.droiddeck.launcher.files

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
    private val verified = mutableSetOf<String>()
    private const val TEST_PREFS = "ai_model_tests_quality_rss_v3"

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
    private fun hex(digest: ByteArray) = digest.joinToString("") { "%02x".format(it.toInt() and 255) }

    @Synchronized
    fun verifiedFile(context: Context, model: AiModelCatalog.Model = AiModelCatalog.selected(context)): File? {
        val file = target(context, model)
        if (!installed(context, model)) return null
        if (model.sha !in verified) {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use { input ->
                val buf = ByteArray(1024 * 1024)
                while (true) {
                    check(!SessionState.running) { "게임 실행으로 AI 모델 확인이 중단되었습니다." }
                    val n = input.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                }
            }
            check(hex(md.digest()) == model.sha) { "고성능 AI 모델 무결성 확인 실패" }
            verified.add(model.sha)
        }
        return file
    }

    @Synchronized
    fun download(context: Context, model: AiModelCatalog.Model = AiModelCatalog.selected(context), progress: (Int) -> Unit = {}) = AiGameGate.work {
        if (verifiedFile(context, model) != null) return@work
        val dir = directory(context)
        check(dir.isDirectory || dir.mkdirs())
        check(dir.usableSpace - 128L * 1024 * 1024 >= model.size) { "모델을 저장할 여유 공간이 부족합니다." }
        check(!SessionState.running)
        val part = File.createTempFile("qwen4b-", ".part", dir)
        try {
            var url = URL(model.url)
            var connection: HttpURLConnection? = null
            try {
                for (i in 0..5) {
                    check(url.protocol == "https" && url.userInfo == null && url.port in listOf(-1, 443) && (url.host == "huggingface.co" || url.host.endsWith(".huggingface.co") || url.host.endsWith(".hf.co")))
                    val c = AiGameGate.track(url.openConnection() as HttpURLConnection)
                    connection = c
                    c.instanceFollowRedirects = false
                    c.connectTimeout = 15000
                    c.readTimeout = 30000
                    val status = c.responseCode
                    if (status in listOf(301, 302, 303, 307, 308)) {
                        url = URL(url, requireNotNull(c.getHeaderField("Location")))
                        try { c.disconnect() } finally { AiGameGate.release(c) }
                        connection = null
                        continue
                    }
                    check(status == 200) { "모델 다운로드 HTTP $status" }
                    val md = MessageDigest.getInstance("SHA-256")
                    var count = 0L
                    c.inputStream.buffered().use { input ->
                        FileOutputStream(part).use { output ->
                            val buf = ByteArray(1024 * 1024)
                            var last = -1
                            while (true) {
                                AiGameGate.check()
                                check(!Thread.currentThread().isInterrupted) { "다운로드 중단" }
                                val n = input.read(buf)
                                if (n < 0) break
                                check(n.toLong() <= model.size - count)
                                count += n
                                md.update(buf, 0, n)
                                output.write(buf, 0, n)
                                val pct = (count.toDouble() / model.size * 100).toInt()
                                if (pct != last) { progress(pct); last = pct }
                            }
                            output.fd.sync()
                        }
                    }
                    check(count == model.size && hex(md.digest()) == model.sha) { "모델 크기 또는 SHA-256 불일치" }
                    AiGameGate.check()
                    check(part.renameTo(target(context, model))) { "모델 저장 실패" }
                    verified.add(model.sha)
                    return@work
                }
                error("모델 다운로드 리디렉션 제한 초과")
            } finally { connection?.let { try { it.disconnect() } finally { AiGameGate.release(it) } } }
        } finally { part.delete() }
    }
}
