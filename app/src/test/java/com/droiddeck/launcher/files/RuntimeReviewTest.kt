package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import com.droiddeck.launcher.session.SessionPrefs

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
class RuntimeReviewTest {
    @Test fun chatIsolationAndDeletion() {
        val c = RuntimeEnvironment.getApplication()
        val a = ConversationStore(c,"epic:a")
        a.append("나","내 게임")
        assertEquals("내 게임",ConversationStore(c,"epic:a").load().single().second)
        assertTrue(ConversationStore(c,"steam:a").load().isEmpty())
        a.days = 0
        assertTrue(a.load().isEmpty())
    }

    @Test fun restoreGameCapAndRejectStaleProposal() {
        val c = RuntimeEnvironment.getApplication()
        val plan = RuntimeReview.preview(c,"123",30)
        RuntimeReview.apply(c,"123",plan)
        assertEquals(30,SessionPrefs.savedFpsLimit(c,plan.key))
        val restore = RuntimeReview.preview(c,"123",null)
        RuntimeReview.apply(c,"123",restore)
        assertEquals(plan.before,SessionPrefs.savedFpsLimit(c,plan.key))
        assertTrue(runCatching { RuntimeReview.apply(c,"123",restore) }.isFailure)
    }
}
