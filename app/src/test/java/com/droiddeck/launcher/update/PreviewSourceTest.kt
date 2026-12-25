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

    @Test fun distinguishesPendingAndRejectedChecksWithoutRelaxingProvenance() {
        val run = JSONObject("""{"head_branch":"ai-quality-apk-check","path":".github/workflows/build.yml",
           "event":"push","head_repository":{"full_name":"jcy565/DroidDeck"},
           "head_sha":"$sha","conclusion":"success","status":"completed"}""")
        fun problem(r: JSONObject) = assertThrows(PreviewSource.LookupFailure::class.java) {
            PreviewSource.checkRun(r, "build.yml", sha)
        }.problem
        for (status in listOf("queued", "in_progress", "requested", "waiting", "pending")) {
            assertEquals(PreviewSource.LookupProblem.CHECK_PENDING, problem(JSONObject(run.toString()).put("status", status)))
        }
        assertEquals(PreviewSource.LookupProblem.CHECK_REJECTED, problem(JSONObject(run.toString()).put("conclusion", "failure")))
        assertEquals(PreviewSource.LookupProblem.METADATA, problem(JSONObject(run.toString()).put("status", "unexpected")))
        assertTrue(PreviewSource.LookupProblem.CHECK_PENDING.waiting)
        assertFalse(PreviewSource.LookupProblem.CHECK_REJECTED.waiting)
        assertThrows(IllegalArgumentException::class.java) {
            PreviewSource.checkRun(JSONObject(run.toString()).put("head_branch", "main").put("status", "queued"), "build.yml", sha)
        }
    }

    @Test fun distinguishesHttpProblemsWithNoRawServerText() {
        assertEquals(PreviewSource.LookupProblem.ACCESS, PreviewSource.httpProblem(403))
        assertEquals(PreviewSource.LookupProblem.NOT_FOUND, PreviewSource.httpProblem(404))
        assertEquals(PreviewSource.LookupProblem.SERVER, PreviewSource.httpProblem(503))
        assertEquals(PreviewSource.LookupProblem.HTTP, PreviewSource.httpProblem(301))
        val problem = PreviewSource.LookupProblem.SERVER
        assertTrue(problem.waiting)
        assertEquals("DD-UPDATE-LOOKUP-UPDATE_SERVER", com.droiddeck.launcher.session.AppEventLog.errorCode(
            com.droiddeck.launcher.session.AppEventLog.Work.UPDATE,
            com.droiddeck.launcher.session.AppEventLog.Step.LOOKUP,
            com.droiddeck.launcher.session.AppEventLog.Result.WAIT, problem.hint))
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

    @Test fun coalescesSuccessfulChecksAndFreshLookupDoesNotUseDisplayCache() {
        var now = 1000L
        var count = 0
        val cache = PreviewSource.CheckCache<String> { now }
        assertNull(cache.get(false) { count++; null })
        assertNull(cache.get(false) { count++; "unexpected" })
        assertEquals(1, count)
        now += 120_000
        assertEquals("verified", cache.get(false) { count++; "verified" })
        assertEquals("verified", cache.get(false) { count++; "unexpected" })
        assertEquals(2, count)
        assertTrue(runCatching { cache.get(true) { count++; error("unavailable") } }.isFailure)
        assertEquals("revalidated", cache.get(false) { count++; "revalidated" })
        assertEquals(4, count)
    }

    @Test fun persistedPublicRateLimitExpiresAndRejectsInvalidClockWindow() {
        assertEquals(60L, PreviewSource.persistedWait(1_000L, 61_000L))
        assertEquals(1L, PreviewSource.persistedWait(60_999L, 61_000L))
        assertNull(PreviewSource.persistedWait(61_000L, 61_000L))
        assertNull(PreviewSource.persistedWait(1_000L, 100_000_000L))
    }

    @Test fun recentVerifiedMetadataRequiresExactDigestAgeAndNonRollback() {
        val offer = PreviewSource.Offer(sha, 12, 10, 45, 26, 99, "1".repeat(64))
        val raw = PreviewSource.encodeVerified(offer, 1_000L)
        assertEquals(offer, PreviewSource.decodeVerified(raw, 2_000L, 25, 900_000L))
        assertNull(PreviewSource.decodeVerified(raw, 901_000L, 25, 900_000L))
        assertNull(PreviewSource.decodeVerified(raw, 999L, 25, 900_000L))
        assertNull(PreviewSource.decodeVerified(raw, 2_000L, 26, 900_000L))
        assertNull(PreviewSource.decodeVerified(JSONObject(raw).put("digest", "bad").toString(), 2_000L, 25, 900_000L))
        assertNull(PreviewSource.decodeVerified(JSONObject(raw).put("run", 0).toString(), 2_000L, 25, 900_000L))
    }

    @Test fun selectedArtifactReusesTrustedSnapshotWithoutExtraGithubRequests() {
        val offer = PreviewSource.Offer(sha, 12, 10, 45, 26, 99, "1".repeat(64))
        val restored = PreviewSource.decodeVerified(PreviewSource.encodeVerified(offer, 1_000L), 2_000L, 25, 900_000L)
        assertEquals(offer, PreviewSource.selectTransfer(45, restored) { throw AssertionError("unnecessary GitHub lookup") })
        var calls = 0
        assertEquals(offer, PreviewSource.selectTransfer(45, null) { calls++; offer })
        assertEquals(1, calls)
        assertThrows(IllegalArgumentException::class.java) {
            PreviewSource.selectTransfer(46, restored) { calls++; offer }
        }
        assertEquals(2, calls)
    }

    @Test fun appPrivateVerifiedOfferRestoresAndImportsWithoutSecondNetworkCheck() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("verified-preview-v1", android.content.Context.MODE_PRIVATE)
        val offer = PreviewSource.Offer(sha, 12, 10, 45, com.droiddeck.launcher.BuildConfig.VERSION_CODE + 1,
            99, "1".repeat(64))
        try {
            prefs.edit().putString("offer", PreviewSource.encodeVerified(offer, System.currentTimeMillis())).commit()
            assertEquals(offer, PreviewSource.recentVerified(context))
            // Same call as the transfer worker, including ZIP import. No HTTP mock or token needed.
            assertEquals(offer, PreviewSource.forTransfer(context, offer.artifact))
        } finally {
            prefs.edit().clear().commit()
        }
    }

    @Test fun restrictsRedirects() {
        assertTrue(PreviewSource.allowed(URL("https://nightly.link/x")))
        assertTrue(PreviewSource.allowed(URL("https://example.blob.core.windows.net/x")))
        for (source in listOf("http://nightly.link","https://nightly.link.evil.org",
            "https://nightly.link:444","https://evil@nightly.link","https://127.0.0.1"))
            assertFalse(PreviewSource.allowed(URL(source)))
    }
}
