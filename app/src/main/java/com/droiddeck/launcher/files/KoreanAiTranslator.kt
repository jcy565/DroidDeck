package com.droiddeck.launcher.files

import kotlinx.coroutines.CancellationException
import com.droiddeck.launcher.session.AppEventLog

/** Never applies AI output directly to the game. The caller saves a reviewable project. */
internal object KoreanAiTranslator {
    const val QUESTION = "Translate the supplied game text into Korean; return only one translated line."
    data class Draft(val text: String, val provider: String)
    private val boldMarker = Regex("\\*\\*")

    fun translate(source: String, local: () -> String, plan: (() -> String)? = null,
                  free: (() -> String)? = null): Draft {
        require(source.isNotBlank() && source.length <= 4096)
        val routes = listOfNotNull(
            if (source.length <= 2200) "내장 AI" to local else null,
            plan?.let { "ChatGPT 구독" to it },
            free?.let { "외부 무료 AI" to it }
        )
        var firstFailure: AppEventLog.Hint? = null
        for ((name, infer) in routes) {
            try {
                val text = AppEventLog.modelCheck(AppEventLog.Hint.INFERENCE) { infer().trim() }
                AppEventLog.modelCheck(AppEventLog.Hint.NO_DRAFT) {
                    require(!text.contains(HybridAi.ESCALATE, ignoreCase = true))
                    KoreanProperties.validate(source, text)
                    // Extra Markdown would show up literally in game dialogue.
                    require(boldMarker.findAll(source).count() == boldMarker.findAll(text).count())
                    // This is only a conservative language heuristic, not a quality guarantee.
                    require(text.any { it in '\uac00'..'\ud7a3' })
                }
                return Draft(text, name)
            } catch (e: CancellationException) { throw e }
            catch (e: AppEventLog.ModelFailure) {
                if (firstFailure == null) firstFailure = e.reason
            }
        }
        // Preserve a bounded diagnostic, never raw exception messages, game text or credentials.
        throw AppEventLog.ModelFailure(firstFailure ?: AppEventLog.Hint.ENGINE_INPUT)
    }
}
