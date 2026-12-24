package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.AppEventLog
import org.junit.Assert.*
import org.junit.Test

class LocalAiConversationProbeTest {
    @Test fun actualEntryPointUsesOnlyFixedQuestionAndEmptyContext() {
        val response=LocalAiConversationProbe.answer { q,excerpt ->
            assertEquals(LocalAiConversationProbe.QUESTION,q)
            assertEquals("",excerpt)
            "안녕하세요! 반갑습니다."
        }
        assertEquals("안녕하세요! 반갑습니다.",response)
    }

    @Test fun invalidResponseAndWorkerFailureRemainDistinct() {
        for(bad in listOf("","Hello","{}", "NEED_EXTERNAL_AI")) {
            val err=runCatching { LocalAiConversationProbe.answer { _,_->bad } }.exceptionOrNull()
            assertEquals(AppEventLog.Hint.MODEL_OUTPUT,AppEventLog.hint(requireNotNull(err)))
        }
        val err=runCatching {
            LocalAiConversationProbe.answer { _,_->throw AppEventLog.ModelFailure(AppEventLog.Hint.WORKER_LOW_MEMORY) }
        }.exceptionOrNull()
        assertEquals(AppEventLog.Hint.WORKER_LOW_MEMORY,AppEventLog.hint(requireNotNull(err)))
    }
}
