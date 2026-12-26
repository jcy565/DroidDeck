package com.droiddeck.launcher.files

import com.droiddeck.launcher.session.AppEventLog
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class UnityOnlineEventsTest {
    @Test fun everyOnlineFailurePersistsDistinctSupportCodeWithoutRawData() {
        val app = RuntimeEnvironment.getApplication()
        for (stage in OnlineStage.entries) {
            UnityOnlineEvents.record(app, AppEventLog.Step.ONLINE_CHANGE, AppEventLog.Result.FAILED, OnlineFailure(stage))
        }
        UnityOnlineEvents.record(app, AppEventLog.Step.ONLINE_REVIEW, AppEventLog.Result.FAILED, java.io.IOException("private/path token and game sentence"))
        UnityOnlineEvents.record(app, AppEventLog.Step.ONLINE_RECOVERY, AppEventLog.Result.DONE)
        UnityOnlineEvents.record(app, AppEventLog.Step.ONLINE_CHANGE, AppEventLog.Result.STOPPED)
        val log = requireNotNull(AppEventLog.read(app))
        for (stage in OnlineStage.entries) assertTrue(log.contains("DD-XUNITY-ONLINE_CHANGE-ON_${stage.name}"))
        assertTrue(log.contains("DD-XUNITY-ONLINE_REVIEW-TRANSFER"))
        assertTrue(log.contains("온라인 변경 복구 · 완료"))
        assertTrue(log.contains("온라인 설정 변경 · 중단"))
        assertFalse(log.contains("private/path"))
        assertFalse(log.contains("token and game sentence"))
        assertEquals(AppEventLog.Hint.ON_DOWNLOAD, UnityOnlineEvents.hint(UnityRelease.Failure("NETWORK")))
    }
}
