package com.droiddeck.launcher.files

import android.app.Application
import com.droiddeck.launcher.session.AppEventLog
import com.droiddeck.launcher.session.AppEventLog.Hint
import com.droiddeck.launcher.session.AppEventLog.Step
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class GraphicsDiagnosticsTest {
    @Test fun knownModelFailureRetainsCauseAndNoPrivateText() {
        val context = RuntimeEnvironment.getApplication()
        val error = IllegalStateException("PRIVATE_GAME_PATH", AppEventLog.ModelFailure(Hint.WORKER_LOW_MEMORY))
        val message = GraphicsDiagnostics.fail(context,Step.GRAPHICS_RECOMMEND,error)
        assertTrue(message.contains("DD-GRAPHICS-GRAPHICS_RECOMMEND-WORKER_LOW_MEMORY"))
        assertFalse(message.contains("PRIVATE_GAME_PATH"))
        val log = requireNotNull(AppEventLog.read(context))
        assertTrue(log.contains("DD-GRAPHICS-GRAPHICS_RECOMMEND-WORKER_LOW_MEMORY"))
        assertFalse(log.contains("PRIVATE_GAME_PATH"))
    }

    @Test fun staleAndRejectedProposalHaveDistinctSupportIds() {
        val stale=GraphicsDiagnostics.describe(Step.GRAPHICS_RECOMMEND,AppEventLog.ModelFailure(Hint.GRAPHICS_STALE))
        val invalid=GraphicsDiagnostics.describe(Step.GRAPHICS_RECOMMEND,AppEventLog.ModelFailure(Hint.GRAPHICS_PLAN))
        assertEquals(Hint.GRAPHICS_STALE,stale.first)
        assertEquals(Hint.GRAPHICS_PLAN,invalid.first)
        assertNotEquals(stale.second,invalid.second)
        val restore=GraphicsDiagnostics.describe(Step.GRAPHICS_RESTORE,java.io.IOException("PRIVATE_GAME_PATH"))
        assertEquals(Hint.TRANSFER,restore.first)
        assertTrue(restore.second.contains("DD-GRAPHICS-GRAPHICS_RESTORE-TRANSFER"))
        assertFalse(restore.second.contains("PRIVATE_GAME_PATH"))
    }
}
