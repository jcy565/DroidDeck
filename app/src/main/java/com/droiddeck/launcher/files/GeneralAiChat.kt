package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.AppEventLog

/** Read-only local chat is separate from the game agent and its file tools. */
internal object GeneralAiChat {
    enum class Availability(val message: String) {
        GAME_RUNNING("게임 실행 중에는 AI가 중지돼요. 게임을 종료하면 질문을 보낼 수 있어요."),
        REPLYING("기기에서 답변을 만들고 있어요."),
        PREPARING("모델을 준비 중이에요. 입력한 질문은 그대로 남아요."),
        MODEL_NEEDED("내장 모델 설치와 기기 검증이 끝나면 질문을 보낼 수 있어요."),
        READY("기기에서만 처리 · 인터넷으로 질문을 보내지 않아요.")
    }

    fun availability(ready: Boolean, preparing: Boolean, gameRunning: Boolean, replying: Boolean): Availability = when {
        gameRunning -> Availability.GAME_RUNNING
        replying -> Availability.REPLYING
        preparing -> Availability.PREPARING
        !ready -> Availability.MODEL_NEEDED
        else -> Availability.READY
    }

    fun canSend(input: String, ready: Boolean, preparing: Boolean, gameRunning: Boolean, replying: Boolean): Boolean =
        input.isNotBlank() && availability(ready, preparing, gameRunning, replying) == Availability.READY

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
        AppEventLog.modelCheck(AppEventLog.Hint.MODEL_OUTPUT) {
            check(answer.isNotBlank() && !answer.startsWith("{") && !answer.startsWith("```") &&
                !answer.contains("\"tool\"", ignoreCase = true) && !answer.contains(HybridAi.ESCALATE, ignoreCase = true))
        }
        return answer
    }
}
