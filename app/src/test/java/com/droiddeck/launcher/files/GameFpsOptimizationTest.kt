package com.droiddeck.launcher.files

import android.app.Application
import android.content.Context
import com.droiddeck.launcher.session.SessionPrefs
import com.droiddeck.launcher.session.SessionService
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class GameFpsOptimizationTest {
    @Test fun approvedChangesRestoreOriginalAndLeaveOtherScopesUntouched() {
        val context = RuntimeEnvironment.getApplication()
        val own = requireNotNull(SessionPrefs.fpsLimitKey(SessionService.MODE_RUN, "10001"))
        val other = requireNotNull(SessionPrefs.fpsLimitKey(SessionService.MODE_RUN, "10002"))
        val desktop = requireNotNull(SessionPrefs.fpsLimitKey(SessionService.MODE_DESKTOP, null))
        val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
        assertTrue(prefs.edit().putInt(own, 60).putInt(other, 90).putInt(desktop, 120).commit())
        fun apply(target: Int?) = RuntimeReview.apply(context, "10001", RuntimeReview.preview(context, "10001", target))
        apply(30)
        apply(45)
        apply(0)
        assertFalse(prefs.contains(own))
        assertEquals(60, RuntimeReview.preview(context, "10001", null).after)
        apply(null)
        assertEquals(60, SessionPrefs.savedFpsLimit(context, own))
        assertEquals(90, SessionPrefs.savedFpsLimit(context, other))
        assertEquals(120, SessionPrefs.savedFpsLimit(context, desktop))
        assertFalse(prefs.contains("ai.before.$own"))
    }

    @Test fun staleApprovalCannotOverwriteExternalChange() {
        val context = RuntimeEnvironment.getApplication()
        val own = requireNotNull(SessionPrefs.fpsLimitKey(SessionService.MODE_RUN, "10003"))
        val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
        assertTrue(prefs.edit().putInt(own, 60).commit())
        val approval = RuntimeReview.preview(context, "10003", 30)
        assertTrue(prefs.edit().putInt(own, 90).commit())
        assertTrue(runCatching { RuntimeReview.apply(context, "10003", approval) }.isFailure)
        assertEquals(90, SessionPrefs.savedFpsLimit(context, own))
    }
}
