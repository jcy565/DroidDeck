package com.droiddeck.launcher.files

/** Deterministic routing to existing reviewed tools; no model output can invent a file path. */
internal object GameCommandRouter {
    enum class Task { TRANSLATE, MOD, OPTIMIZE, DIAGNOSE, RESTORE, ANALYZE }
    data class Route(val task: Task, val candidates: List<String>)

    fun route(command: String, files: List<String>, overrideTask: Task? = null): Route {
        val q = command.trim().lowercase()
        require(q.isNotBlank() && q.length <= 1000)
        fun has(vararg words: String) = words.any { it in q }
        val task = overrideTask ?: when {
            has("오류", "크래시", "튕", "검은 화면", "실행 안", "crash", "error") -> Task.DIAGNOSE
            has("복원", "되돌", "원상복구", "롤백", "패치 제거", "restore", "rollback") -> Task.RESTORE
            has("한글", "한국어", "번역", "translation", "localization") -> Task.TRANSLATE
            has("모드", "밸런스", "능력치", "아이템 가격", "mod ") -> Task.MOD
            has("최적화", "프레임", "fps", "해상도", "렉", "배터리", "720p", "900p") -> Task.OPTIMIZE
            else -> Task.ANALYZE
        }
        val compatible = files.distinct().filter { path ->
            val ext = path.substringAfterLast('.').lowercase()
            when (task) {
                Task.RESTORE -> ext in setOf("properties", "ini", "cfg", "json")
                Task.TRANSLATE -> ext == "properties"
                Task.MOD -> ext in setOf("ini", "cfg", "json")
                Task.OPTIMIZE -> ext in setOf("ini", "cfg")
                Task.DIAGNOSE -> ext == "log"
                Task.ANALYZE -> ext in setOf("log", "ini", "cfg", "json", "txt", "toml", "conf")
            }
        }
        val normalized = q.replace('\\', '/')
        fun mentions(name: String): Boolean {
            val escaped = Regex.escape(name.lowercase())
            return Regex("(?<![a-z0-9_./-])$escaped(?![a-z0-9_./-])").containsMatchIn(normalized)
        }
        val paths = files.filter { '/' in it && mentions(it) }
        val mentioned = paths.ifEmpty { files.filter { mentions(it.substringAfterLast('/')) } }
        val explicitFile = Regex("[a-z0-9_-]+(?:\\.[a-z0-9_-]+)*\\.(?:properties|ini|cfg|json|log|txt|toml|conf|bak|exe|dll|zip)(?![a-z0-9_./-])")
            .containsMatchIn(normalized)
        // A missing explicit target must not fall back to another compatible file.
        val exact = compatible.filter { it in mentioned }
        return Route(task, (if (mentioned.isEmpty() && !explicitFile) compatible else exact).sorted())
    }

    fun label(task: Task) = when (task) {
        Task.RESTORE -> "변경 기록 · 복원"
        Task.TRANSLATE -> "한글 패치 제작"
        Task.MOD -> "모드 제작"
        Task.OPTIMIZE -> "게임 최적화"
        Task.DIAGNOSE -> "오류 분석"
        Task.ANALYZE -> "AI 파일 분석"
    }
}
