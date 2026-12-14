package com.droiddeck.launcher.files

import kotlinx.coroutines.CancellationException

/** Read-only routing. No tool invocation or file changes are authorized by model output. */
internal object HybridAi {
    const val FREE_MODEL = "openrouter/free"
    const val ESCALATE = "NEED_EXTERNAL_AI"

    data class Answer(val text: String, val source: String, val needsHelp: Boolean = false)

    internal fun needsExternal(question: String, excerpt: String): Boolean {
        val q = question.lowercase()
        return excerpt.length > 2200 || question.length > 1000 ||
            listOf("한글 패치", "한글패치", "번역", "역공학", "크래시", "crash", "root cause", "patch", "translate").any { it in q }
    }

    fun analyze(
        question: String,
        excerpt: String,
        externalAllowed: Boolean,
        local: () -> String,
        external: () -> String,
        chatGpt: (() -> String)? = null,
        freeAllowed: Boolean = externalAllowed
    ): Answer {
        val difficult = needsExternal(question, excerpt)
        var localAnswer: String? = null
        if (!difficult || !externalAllowed) {
            try {
                localAnswer = local().trim().takeIf { it.isNotBlank() && !it.contains(ESCALATE, ignoreCase = true) }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* A failed local inference can request approved help. */ }
            if (localAnswer != null && !difficult) return Answer(localAnswer, "내장 AI")
        }
        if (!externalAllowed) return Answer(
            localAnswer ?: "내장 AI가 충분한 답변을 생성하지 못했습니다.",
            "내장 AI", needsHelp = true
        )
        if (chatGpt != null) {
            try {
                val answer = chatGpt().trim()
                if (answer.isNotBlank()) return Answer(answer, "ChatGPT 구독")
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* The plan route never switches to a paid API. */ }
        }
        if (freeAllowed) {
            try {
                val answer = external().trim()
                if (answer.isNotBlank()) return Answer(answer, "외부 무료 AI")
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* No paid fallback and no retry loop. */ }
        }
        if (localAnswer == null && difficult) {
            try {
                localAnswer = local().trim().takeIf { it.isNotBlank() && !it.contains(ESCALATE, ignoreCase = true) }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { }
        }
        return Answer(localAnswer ?: "현재 작업을 해결하지 못했습니다.", "내장 AI", needsHelp = true)
    }
}
