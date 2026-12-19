package com.droiddeck.launcher.update

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.net.URL

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
class PreviewSourceTest {
    private val sha = "a".repeat(40)
    @Test fun rejectsUntrustedWorkflowRuns() {
        val run = JSONObject("""{"head_branch":"ai-quality-apk-check","path":".github/workflows/build.yml",
           "event":"push","head_repository":{"full_name":"jcy565/DroidDeck"},
           "head_sha":"$sha","conclusion":"success","status":"completed"}""")
        PreviewSource.checkRun(run,"build.yml",sha)
        for ((field,value) in mapOf("event" to "pull_request","head_branch" to "main","path" to "evil",
            "head_sha" to "b".repeat(40),"conclusion" to "failure","status" to "queued",
            "head_repository" to JSONObject().put("full_name","other/DroidDeck"))) {
            assertTrue(runCatching { PreviewSource.checkRun(JSONObject(run.toString()).put(field,value),"build.yml",sha) }.isFailure)
        }
    }

    @Test fun checksEveryBindingAndRejectsRollback() {
        val offer = PreviewSource.Offer(sha,12,10,45,26,99,"1".repeat(64))
        val info = JSONObject("""{"versionCode":26,"commit":"$sha","run":"12","signer":"pin",
            "package":"com.droiddeck.launcher.ai","status":"awaiting-local-signature","sha256":"hash"}""")
        PreviewSource.validate(info,offer,"hash","pin",25)
        for (key in info.keys()) {
            assertTrue(key,runCatching {
                PreviewSource.validate(JSONObject(info.toString()).put(key,"wrong"),offer,"hash","pin",25)
            }.isFailure)
        }
        for (code in 26..27) assertTrue(runCatching { PreviewSource.validate(info,offer,"hash","pin",code) }.isFailure)
    }

    @Test fun honorsGithubRateLimitHeadersWithoutTreatingEvery403AsThrottling() {
        assertEquals(240L, PreviewSource.backoff(403, "0", "1240", null, 1000L))
        assertEquals(300L, PreviewSource.backoff(429, "0", "1240", "300", 1000L))
        assertEquals(60L, PreviewSource.backoff(429, null, null, null, 1000L))
        assertEquals(60L, PreviewSource.backoff(403, "0", "900", null, 1000L))
        assertNull(PreviewSource.backoff(403, "12", "1240", null, 1000L))
        assertNull(PreviewSource.backoff(500, "0", "1240", "300", 1000L))
    }

    @Test fun restrictsRedirects() {
        assertTrue(PreviewSource.allowed(URL("https://nightly.link/x")))
        assertTrue(PreviewSource.allowed(URL("https://example.blob.core.windows.net/x")))
        for (source in listOf("http://nightly.link","https://nightly.link.evil.org",
            "https://nightly.link:444","https://evil@nightly.link","https://127.0.0.1"))
            assertFalse(PreviewSource.allowed(URL(source)))
    }
}
