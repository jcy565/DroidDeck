package com.droiddeck.launcher.files

import android.content.Context
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONObject
import org.json.JSONTokener
import com.droiddeck.launcher.session.SessionState
import com.droiddeck.launcher.session.SessionPhase

/** First mod adapter: existing scalar values in offline-game INI/CFG files. */
internal object ModStudio {
    fun supports(path: String) = path.substringAfterLast('.').lowercase() in setOf("ini", "cfg")
    data class Draft(val path: String, val preview: GameConfigPreview.Preview)

    fun parse(path: String, original: String, raw: String): Draft {
        require(supports(path) && raw.length <= 16384)
        val reader = JSONTokener(raw)
        val obj = reader.nextValue() as? JSONObject ?: error("모드 제안은 JSON이어야 합니다.")
        require(reader.nextClean() == '\u0000' && obj.keys().asSequence().toSet() == setOf("section", "updates"))
        val section = if (obj.isNull("section")) null else obj.get("section") as? String ?: error("잘못된 섹션")
        require(section == null || section.length in 1..256 && section.none { it.isISOControl() || it in "[]" })
        val changes = obj.getJSONObject("updates")
        require(changes.length() in 1..20)
        val values = changes.keys().asSequence().associateWith { key ->
            require(key.length in 1..128)
            val value = changes.get(key) as? String ?: error("값은 문자열이어야 합니다.")
            require(value.matches(Regex("(?i)(true|false|on|off|yes|no|[+-]?[0-9]{1,12}(\\.[0-9]{1,8})?)"))) {
                "초기 모드 제작은 숫자와 불리언 값만 지원합니다."
            }
            value
        }
        val preview = GameConfigPreview.preview(original, section, values)
        require(preview.changes.isNotEmpty()) { "변경된 설정이 없습니다." }
        // Do not turn a path, command or other string field into a scalar.
        require(preview.changes.all { it.before.matches(Regex("(?i)(true|false|on|off|yes|no|[+-]?[0-9]{1,12}(\\.[0-9]{1,8})?)")) })
        return Draft(path, preview)
    }

    fun generate(context: Context, root: File, path: String, request: String): Draft {
        require(request.isNotBlank() && request.length <= 1000 && supports(path))
        val original = LocalGameAdvisor.decode(GamePatchStore.readTarget(GamePatchStore.source(root, path)))
        require(original.length <= 2200) { "초기 AI 모드 제작은 2,200자 이하의 설정 파일만 지원합니다." }
        val raw = OfflineAi.analyze(context, request, original, mod = true)
        return parse(path, original, raw)
    }

    fun install(context: Context, root: File, draft: Draft): File = synchronized(SessionState.startLock) {
        check(!SessionState.running && SessionState.phase in setOf(SessionPhase.IDLE, SessionPhase.FAILED)) {
            "게임을 종료한 뒤 모드를 적용하세요."
        }
        GamePatchStore.apply(root, draft.path, draft.preview.original.toByteArray(Charsets.UTF_8),
            draft.preview.proposed.toByteArray(Charsets.UTF_8), File(context.filesDir, "game-patch-backups"))
    }

    // Portable single-file replacement ZIP, compatible with the existing import dialog.
    fun export(draft: Draft, out: OutputStream) {
        val name = draft.path.substringAfterLast('/')
        require(supports(name) && name.matches(Regex("[A-Za-z0-9_. -]{1,200}")) && name !in setOf(".", ".."))
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(draft.preview.proposed.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
    }
}
