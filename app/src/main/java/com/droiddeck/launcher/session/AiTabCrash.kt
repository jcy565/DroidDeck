package com.droiddeck.launcher.session

import android.content.Context
import android.util.AtomicFile
import com.droiddeck.launcher.BuildConfig
import java.io.File

internal object AiTabCrash {
    @Volatile private var active = false
    private val identifier = Regex("[a-zA-Z0-9_.$<>-]{1,200}")

    fun setActive(value: Boolean) { active = value }

    internal fun summary(error: Throwable, aiTab: Boolean = true): String = buildString {
        append(if (aiTab) "DroidDeck AI 탭" else "DroidDeck 앱 오류 (세션 외)")
            .append(" · versionCode ").append(BuildConfig.VERSION_CODE).append('\n')
        var cause: Throwable? = error
        repeat(3) {
            val current = cause ?: return@repeat
            append(clean(current.javaClass.name)).append('\n')
            current.stackTrace.take(12).forEach { frame ->
                append("  ").append(clean(frame.className)).append('.').append(clean(frame.methodName))
                if (frame.lineNumber > 0) append(':').append(frame.lineNumber)
                append('\n')
            }
            cause = current.cause?.takeIf { it !== current }
        }
    }

    private fun clean(value: String) = value.takeIf(identifier::matches) ?: "?"

    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "ai-tab-crash-summary.txt"))

    fun record(context: Context, error: Throwable, outsideSession: Boolean) {
        val aiTab = active
        if (!aiTab && !outsideSession) return
        val target = file(context)
        val stream = target.startWrite()
        try {
            stream.write(summary(error, aiTab).toByteArray(Charsets.UTF_8))
            target.finishWrite(stream)
        } catch (failure: Throwable) {
            target.failWrite(stream)
            throw failure
        }
    }

    fun read(context: Context): String? = runCatching {
        file(context).openRead().bufferedReader().use { reader ->
            val buffer = CharArray(16_384)
            val count = reader.read(buffer)
            if (count > 0) String(buffer, 0, count) else null
        }
    }.getOrNull()
}
