package com.droiddeck.launcher.files

import kotlinx.coroutines.CancellationException

/** Never applies AI output directly to the game. The caller saves a reviewable project. */
internal object KoreanAiTranslator {
    const val QUESTION = "Translate the supplied game text into Korean; return only one translated line."
    data class Draft(val text: String, val provider: String)

    fun translate(source: String, local: () -> String, plan: (() -> String)? = null,
                  free: (() -> String)? = null): Draft {
        require(source.isNotBlank() && source.length <= 4096)
        val routes = listOfNotNull(
            if (source.length <= 2200) "내장 AI" to local else null,
            plan?.let { "ChatGPT 구독" to it },
            free?.let { "외부 무료 AI" to it }
        )
        for ((name, infer) in routes) {
            try {
                val text = infer().trim()
                require(!text.contains(HybridAi.ESCALATE, ignoreCase = true))
                KoreanProperties.validate(source, text)
                // This is only a conservative language heuristic, not a quality guarantee.
                require(text.any { it in '\uac00'..'\ud7a3' })
                return Draft(text, name)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* Invalid draft or unavailable provider: try the next allowed route. */ }
        }
        error("유효한 한국어 번역 초안을 생성하지 못했습니다. 연결 상태를 확인하거나 직접 편집하세요.")
    }
}
