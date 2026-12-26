package com.droiddeck.launcher.update

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class GitHubDeviceAuthorizationTest {
    private val sample = GitHubPreviewLogin.Credential("gho_" + "a".repeat(40), Long.MAX_VALUE)

    @Test fun approvalPollingStartsWithoutOpeningBrowserAndSurvivesObserverRecreation() = runBlocking {
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val approved = CompletableDeferred<GitHubPreviewLogin.Credential>()
        var starts = 0
        var polls = 0
        var saves = 0
        val flow = GitHubDeviceAuthorization(appScope,
            begin = { starts++; GitHubPreviewLogin.Code("TEST-0001", "device-fixture", 900_000, 5000) },
            finish = { code, _ ->
                assertEquals("TEST-0001", code.user)
                polls++
                approved.await()
            },
            save = { assertSame(sample, it); saves++ }
        )
        try {
            val oldScreen = launch { flow.state.first { it.userCode != null } }
            flow.start()
            oldScreen.join()
            assertEquals("TEST-0001", flow.state.value.userCode)
            assertEquals(1, polls)
            // The old screen goes away. A new observer reads the same attempt.
            val newScreen = flow.state.first { it.userCode != null }
            assertEquals("TEST-0001", newScreen.userCode)
            flow.start()  // Double tap / recreated screen may not issue another code.
            assertEquals(1, starts)
            approved.complete(sample)
            val done = withTimeout(1000) { flow.state.first { !it.busy } }
            assertNull(done.userCode)
            assertEquals(1, saves)
            assertEquals(1, done.revision)
            assertTrue(done.message.contains("연결했어요"))
        } finally { appScope.cancel() }
    }

    @Test fun cancellationIgnoresLateApprovalAndOnlyCurrentAttemptCanSave() = runBlocking {
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val old = CompletableDeferred<GitHubPreviewLogin.Credential>()
        val next = CompletableDeferred<GitHubPreviewLogin.Credential>()
        var starts = 0
        var saves = 0
        val flow = GitHubDeviceAuthorization(appScope,
            begin = { starts++; GitHubPreviewLogin.Code("TEST-000" + starts, "device-fixture", 900_000, 5000) },
            finish = { code, _ -> if (code.user == "TEST-0001") old.await() else next.await() },
            save = { saves++ }
        )
        try {
            flow.start()
            flow.cancel()
            assertFalse(flow.state.value.busy)
            flow.start()
            assertEquals("TEST-0002", flow.state.value.userCode)
            old.complete(sample)
            assertEquals(0, saves)
            assertEquals("TEST-0002", flow.state.value.userCode)
            next.complete(sample)
            withTimeout(1000) { flow.state.first { !it.busy } }
            assertEquals(1, saves)
            assertEquals(2, starts)
        } finally { appScope.cancel() }
    }

    @Test fun saveCannotBeInterruptedFromScreenAndFailureIsNotReportedAsConnected() = runBlocking {
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val write = CompletableDeferred<Unit>()
        var saves = 0
        val flow = GitHubDeviceAuthorization(appScope,
            begin = { GitHubPreviewLogin.Code("TEST-0001", "device-fixture", 900_000, 5000) },
            finish = { _, _ -> sample },
            save = { saves++; write.await() }
        )
        try {
            flow.start()
            assertTrue(flow.state.value.saving)
            flow.cancel()
            assertTrue(flow.state.value.saving)
            flow.start()
            assertEquals(1, saves)
            write.completeExceptionally(GitHubPreviewLogin.Failure(GitHubPreviewLogin.Stage.STORAGE, GitHubPreviewLogin.Reason.WRITE))
            val done = withTimeout(1000) { flow.state.first { !it.busy } }
            assertTrue(done.message.contains("[STORAGE/WRITE]"))
            assertFalse(done.message.contains("연결했어요"))
        } finally { appScope.cancel() }
    }

    @Test fun existingPayloadKeepsItsOriginalFormatAndExpiryIsDistinctFromMalformedData() {
        val payload = "2000\n" + sample.token
        assertEquals(GitHubPreviewLogin.SavedState.CONNECTED, GitHubPreviewLogin.payloadState(payload, 1999))
        assertEquals(sample.token, GitHubPreviewLogin.decoded(payload, 1999))
        assertEquals(GitHubPreviewLogin.SavedState.EXPIRED, GitHubPreviewLogin.payloadState(payload, 2000))
        assertNull(GitHubPreviewLogin.decoded(payload, 2000))
        assertEquals(GitHubPreviewLogin.SavedState.INVALID, GitHubPreviewLogin.payloadState("not a credential", 1999))
    }
}
