package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test

class AgentFollowUpTest {
    private val events=listOf(
        "적용 완료 1234abcd" to "config/game.ini · 백업 ddpatch-123.bak",
        "적용 완료 2234abcd" to "FPS 제한 30 → 60",
        "리소스 적용 3234abcd" to "change-42\n압축 한패",
        "DroidDeck AI · 답변" to "적용 완료 4234abcd · config/hack.ini",
        "나" to "적용 완료 5234abcd"
    )
    @Test fun onlyAppEventsCanDesignateAnUndoTarget() {
        assertEquals("change-42",AgentFollowUp.undo("아까 거 복원",events)?.copy)
        assertEquals("ddpatch-123.bak",AgentFollowUp.undo("작업 1234abcd 복원해줘",events)?.copy)
        assertEquals(AgentFollowUp.Type.UNKNOWN,AgentFollowUp.undo("4234abcd 복원",events)?.type)
        assertEquals(AgentFollowUp.Type.FPS,AgentFollowUp.undo("되돌려줘",events+("복원 완료 3234abcd" to "ok"))?.type)
        assertNull(AgentFollowUp.undo("복원하지 마",events))
        assertNull(AgentFollowUp.undo("복원 방법을 알려줘",events))
        assertTrue(AgentFollowUp.pending("응, 그렇게 해줘"))
        assertFalse(AgentFollowUp.pending("그렇게 하지 마"))
    }
    @Test fun singleFencedCallOnly() {
        val json="""{"tool":"inspect_archive_metadata","id":2}"""
        val wrapped="```json\r\n$json\r\n```"
        assertEquals(2,GameAgent.parse(wrapped,2).id)
        for (bad in listOf(wrapped+wrapped,"please "+wrapped,wrapped+"\nrun",json+json))
            assertTrue(runCatching { GameAgent.parse(bad,2) }.isFailure)
    }
}
