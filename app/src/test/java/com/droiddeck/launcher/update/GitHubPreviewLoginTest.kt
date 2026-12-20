package com.droiddeck.launcher.update

import com.droiddeck.launcher.update.GitHubPreviewLogin.Stage
import com.droiddeck.launcher.update.GitHubPreviewLogin.Reason
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.URL

@RunWith(RobolectricTestRunner::class)
class GitHubPreviewLoginTest {
    private val fixture = JSONObject().put("verification_uri", GitHubPreviewLogin.authorizeUrl)
        .put("user_code", "TEST-0001").put("device_code", "a".repeat(40))
        .put("interval", 5).put("expires_in", 30)
    private val allowed = JSONObject().put("token_type", "bearer").put("scope", "")
        .put("access_token", "gho_" + "a".repeat(40))

    @Test fun rejectsUnapprovedOriginsAndPermissionScopes() {
        assertEquals("TEST-0001", GitHubPreviewLogin.readCode(fixture, 1000).user)
        val invalid = JSONObject(fixture.toString()).put("verification_uri", "https://github.com.example.org/login/device")
        assertTrue(runCatching { GitHubPreviewLogin.readCode(invalid, 1000) }.isFailure)
        assertTrue(runCatching { GitHubPreviewLogin.readToken(JSONObject(allowed.toString()).put("scope", "repo"), 100) }.isFailure)
        assertTrue(PreviewSource.apiAuthenticationAllowed(URL("https://api.github.com/repos/jcy565/DroidDeck/actions/runs")))
        for (url in listOf("https://nightly.link/x", "https://api.github.com/repos/other/DroidDeck/actions/runs",
                "https://user@api.github.com/repos/jcy565/DroidDeck/actions/runs",
                "https://api.github.com.example.org/repos/jcy565/DroidDeck/actions/runs")) {
            assertFalse(PreviewSource.apiAuthenticationAllowed(URL(url)))
        }
    }

    @Test fun expiresAccessWithoutPersistingRefreshCredentials() {
        val body = JSONObject(allowed.toString()).put("expires_in", 3600).put("refresh_token", "ignored")
        val issued = GitHubPreviewLogin.readToken(body, 1000)
        assertEquals(4600L, issued.expiresAt)
        val encryptedPayload = "${issued.expiresAt}\n${issued.token}"
        assertEquals(issued.token, GitHubPreviewLogin.decoded(encryptedPayload, 4599))
        assertNull(GitHubPreviewLogin.decoded(encryptedPayload, 4600))
    }

    @Test fun respectsPollIntervalsAndExpiry() = runBlocking {
        var now = 0L
        val code = GitHubPreviewLogin.readCode(fixture, now)
        val calls = mutableListOf<Long>()
        val response = GitHubPreviewLogin.poll(code, { now }, { now += it }) {
            calls.add(now)
            when (calls.size) {
                1 -> JSONObject().put("error", "authorization_pending")
                2 -> JSONObject().put("error", "slow_down")
                else -> allowed
            }
        }
        assertEquals(listOf(5000L, 10000L, 20000L), calls)
        assertEquals(allowed.getString("access_token"), response.token)
        now = 28000L
        assertTrue(runCatching {
            GitHubPreviewLogin.poll(code, { now }, { now += it }) { error("should not poll") }
        }.isFailure)
    }

    private fun failure(stage: Stage, reason: Reason, action: () -> Unit) {
        val result = runCatching(action).exceptionOrNull() as GitHubPreviewLogin.Failure
        assertEquals(stage, result.stage)
        assertEquals(reason, result.reason)
        assertNull(result.cause)
        assertFalse(result.notice.contains("PRIVATE_FIXTURE"))
    }

    @Test fun providerErrorsAreTypedAndNeverEchoed() {
        for ((error, reason) in mapOf("access_denied" to Reason.DENIED, "expired_token" to Reason.EXPIRED,
            "incorrect_device_code" to Reason.INVALID_CODE, "device_flow_disabled" to Reason.CONFIG,
            "incorrect_client_credentials" to Reason.CONFIG, "unsupported_grant_type" to Reason.CONFIG,
            "PRIVATE_FIXTURE" to Reason.RESPONSE)) {
            for (status in listOf(200, 400)) failure(Stage.POLL, reason) {
                runBlocking {
                    GitHubPreviewLogin.poll(GitHubPreviewLogin.readCode(fixture, 0), { 0L }, {}) {
                        GitHubPreviewLogin.response(Stage.POLL, status,
                            """{"error":"$error","error_description":"PRIVATE_FIXTURE"}""")
                    }
                }
            }
        }
        failure(Stage.POLL, Reason.RESPONSE) { GitHubPreviewLogin.response(Stage.POLL, 400, allowed.toString()) }
        failure(Stage.POLL, Reason.RESPONSE) { GitHubPreviewLogin.response(Stage.POLL, 200, "PRIVATE_FIXTURE") }
        failure(Stage.POLL, Reason.LIMIT) { GitHubPreviewLogin.response(Stage.POLL, 429, "") }
        failure(Stage.POLL, Reason.SERVICE) { GitHubPreviewLogin.response(Stage.POLL, 302, allowed.toString()) }
        failure(Stage.START, Reason.CONFIG) {
            GitHubPreviewLogin.response(Stage.START, 400, """{"error":"device_flow_disabled"}""")
        }
    }

    @Test fun transientTimeoutBacksOffAndPendingRemainsPollable() = runBlocking {
        var now = 0L
        val calls = mutableListOf<Long>()
        val result = GitHubPreviewLogin.poll(GitHubPreviewLogin.readCode(fixture, now), { now }, { now += it }) {
            calls.add(now)
            when (calls.size) {
                1 -> throw java.net.SocketTimeoutException("PRIVATE_FIXTURE")
                2 -> GitHubPreviewLogin.response(Stage.POLL, 400, """{"error":"authorization_pending"}""")
                else -> GitHubPreviewLogin.response(Stage.POLL, 200, allowed.toString())
            }
        }
        assertEquals(listOf(5000L, 15000L, 25000L), calls)
        assertEquals(allowed.getString("access_token"), result.token)
    }

    @Test fun missingScopeIsNotProofOfPublicOnlyAccess() {
        fun body() = JSONObject(allowed.toString())
        failure(Stage.TOKEN, Reason.SCOPE_UNKNOWN) { GitHubPreviewLogin.readToken(body().apply { remove("scope") }, 0) }
        failure(Stage.TOKEN, Reason.SCOPE_UNKNOWN) { GitHubPreviewLogin.readToken(body().put("scope", JSONObject.NULL), 0) }
        failure(Stage.TOKEN, Reason.SCOPE_EXTRA) { GitHubPreviewLogin.readToken(body().put("scope", "repo"), 0) }
        failure(Stage.TOKEN, Reason.FORMAT) { GitHubPreviewLogin.readToken(body().put("access_token", "PRIVATE_FIXTURE"), 0) }
        failure(Stage.TOKEN, Reason.EXPIRY) { GitHubPreviewLogin.readToken(body().put("expires_in", 1.5), 0) }
        val expiring = body().put("refresh_token", "PRIVATE_FIXTURE").put("refresh_token_expires_in", 15897600)
        failure(Stage.TOKEN, Reason.EXPIRY) { GitHubPreviewLogin.readToken(expiring, 0) }
        assertEquals(28810L, GitHubPreviewLogin.readToken(expiring.put("expires_in", 28800), 10).expiresAt)
        assertEquals(Long.MAX_VALUE, GitHubPreviewLogin.readToken(body(), 0).expiresAt)
    }

    @Test fun storageTransportAndCancellationAreDistinct() {
        failure(Stage.KEYSTORE, Reason.KEY) {
            GitHubPreviewLogin.guarded(Stage.KEYSTORE, Reason.KEY) { throw java.security.KeyStoreException("PRIVATE_FIXTURE") }
        }
        failure(Stage.STORAGE, Reason.WRITE) {
            GitHubPreviewLogin.guarded(Stage.STORAGE, Reason.WRITE) { throw java.io.IOException("PRIVATE_FIXTURE") }
        }
        failure(Stage.POLL, Reason.TLS) {
            GitHubPreviewLogin.guarded(Stage.POLL, Reason.RESPONSE) { throw javax.net.ssl.SSLException("PRIVATE_FIXTURE") }
        }
        val cancel = kotlinx.coroutines.CancellationException("cancel")
        assertSame(cancel, runCatching {
            GitHubPreviewLogin.guarded(Stage.POLL, Reason.RESPONSE) { throw cancel }
        }.exceptionOrNull())
    }

    @Test fun droppedReplyRecoversWithSameChallengeAndHonorsProviderMinimum() = runBlocking {
        var now = 0L
        val calls = mutableListOf<Long>()
        val reasons = mutableListOf<Reason?>()
        val code = GitHubPreviewLogin.readCode(fixture.put("expires_in", 180), 0)
        val result = GitHubPreviewLogin.poll(code, { now }, { now += it }, { reasons.add(it) }) {
            calls.add(now)
            when (calls.size) {
                1 -> JSONObject().put("error", "slow_down").put("interval", 12)
                2 -> throw java.io.EOFException("PRIVATE_FIXTURE")
                3 -> JSONObject().put("error", "authorization_pending")
                else -> allowed
            }
        }
        assertEquals(listOf(5000L, 17000L, 41000L, 65000L), calls)
        assertEquals(listOf(Reason.INTERRUPTED, null), reasons)
        assertEquals(allowed.getString("access_token"), result.token)
    }

    @Test fun transientRetriesAreBoundedAndPermanentFailuresStopImmediately() {
        for ((exception, reason) in listOf(
            java.net.UnknownHostException() to Reason.DNS,
            java.net.ConnectException() to Reason.CONNECT,
            java.net.SocketException() to Reason.INTERRUPTED,
            java.io.IOException() to Reason.NETWORK,
            java.net.ProtocolException() to Reason.SERVICE,
            javax.net.ssl.SSLHandshakeException("PRIVATE_FIXTURE") to Reason.TLS
        )) {
            var calls = 0
            var now = 0L
            failure(Stage.POLL, reason) {
                runBlocking {
                    GitHubPreviewLogin.poll(GitHubPreviewLogin.readCode(fixture.put("expires_in", 900), 0),
                        { now }, { now += it }) { calls++; throw exception }
                }
            }
            assertEquals(if (reason == Reason.TLS || reason == Reason.SERVICE) 1 else 4, calls)
        }
    }
}
