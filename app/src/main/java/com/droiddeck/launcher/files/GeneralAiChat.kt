package com.droiddeck.launcher.files

/** Read-only local chat is separate from the game agent and its file tools. */
internal object GeneralAiChat {
    fun canSend(input: String, ready: Boolean, preparing: Boolean, gameRunning: Boolean, replying: Boolean): Boolean =
        input.isNotBlank() && ready && !preparing && !gameRunning && !replying

    fun messages(history: List<Pair<String, String>>): List<Pair<String, String>> =
        history.filter { (role, _) ->
            role == "나" || role == "DroidDeck AI" || role == "AI" || role == "DroidDeck AI · 답변"
        }

    fun context(history: List<Pair<String, String>>): String =
        messages(history).takeLast(8).joinToString("\n") { (role, body) ->
            "${if (role == "나") "사용자" else "AI"}: ${body.take(350)}"
        }.takeLast(1000)

    fun reply(question: String, context: String, infer: (String, String) -> String): String {
        val answer = infer(question.trim(), context).trim()
        check(answer.isNotBlank() && !answer.startsWith("{") && !answer.startsWith("```") &&
            !answer.contains("\"tool\"", ignoreCase = true)) { "AI가 일반 대화 답변을 생성하지 못했습니다." }
        return answer
    }
}
