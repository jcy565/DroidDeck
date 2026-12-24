package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.AppEventLog

/** Fixed, local-only prompt. Never use account data, game files or stored conversations. */
internal object LocalAiConversationProbe {
    const val QUESTION = "안녕하세요. 한국어로 짧게 한 문장 인사해 주세요."
    fun answer(infer:(String,String)->String):String {
        val reply=GeneralAiChat.reply(QUESTION,"",infer)
        AppEventLog.modelCheck(AppEventLog.Hint.MODEL_OUTPUT) {
            require(reply.length in 1..400 && reply.any { it in '가'..'힣' })
        }
        return reply
    }
}
