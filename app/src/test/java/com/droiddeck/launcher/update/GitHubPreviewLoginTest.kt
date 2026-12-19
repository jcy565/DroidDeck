package com.droiddeck.launcher.update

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
}
