package com.droiddeck.launcher.update

import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PreviewPublicCatalogTest {
    private fun manifest() = JSONObject().apply {
        put("schema", 1)
        put("repository", PreviewSource.repo)
        put("branch", PreviewSource.branch)
        put("commit", "a".repeat(40))
        put("versionCode", 72)
        put("run", 100L)
        put("suite", 101L)
        put("artifact", 102L)
        put("size", 123456L)
        put("sha256", "b".repeat(64))
        put("ciSignerSha256", DeviceApk.CI)
        put("expiresAt", 2000L)
        put("checks", JSONObject().put("unit", 103L).put("native", 104L).put("model", 105L).put("apkVerify", 106L))
    }

    @Test fun exactMetadataIsAcceptedWithoutInventingDownloadUrls() {
        val entry = PreviewPublicCatalog.parse(manifest().toString())
        assertEquals(PreviewSource.Offer("a".repeat(40), 100, 101, 102, 72, 123456, "b".repeat(64)), entry.offer)
        assertEquals(entry.offer, PreviewPublicCatalog.select(entry, 69, 0, null, 1000))
        assertEquals(entry.offer, PreviewPublicCatalog.select(entry, 69, 72, entry.identity, 1000))
        assertNull(PreviewPublicCatalog.select(entry, 72, 72, entry.identity, 2000))
        assertThrows(PreviewPublicCatalog.Unavailable::class.java) {
            PreviewPublicCatalog.select(entry, 69, 73, null, 1000)
        }
        assertThrows(PreviewPublicCatalog.Unavailable::class.java) {
            PreviewPublicCatalog.select(entry, 69, 72, "different provenance", 1000)
        }
        assertThrows(PreviewPublicCatalog.Unavailable::class.java) {
            PreviewPublicCatalog.select(entry, 69, 0, null, 2000)
        }
    }

    @Test fun rejectsAlternateRepositorySignerBranchMissingChecksAndNonIntegralFields() {
        val invalid = listOf(
            manifest().put("repository", "other/DroidDeck"),
            manifest().put("branch", "main"),
            manifest().put("ciSignerSha256", "f".repeat(64)),
            manifest().put("commit", "not-a-commit"),
            manifest().put("versionCode", 72.5),
            manifest().put("versionCode", "72"),
            manifest().put("artifact", 0),
            manifest().put("size", 536870913L),
            manifest().put("url", "https://example.org/archive.zip"),
            manifest().apply { getJSONObject("checks").remove("apkVerify") },
            manifest().apply { getJSONObject("checks").put("unit", 100) }
        )
        for (bad in invalid) assertThrows(IllegalArgumentException::class.java) {
            PreviewPublicCatalog.parse(bad.toString())
        }
    }

    private class Response(val status: Int, val body: String) : HttpURLConnection(URL(PreviewPublicCatalog.source)) {
        var closed = false
        override fun connect() = error("No live HTTP in this test")
        override fun usingProxy() = false
        override fun disconnect() { closed = true }
        override fun getResponseCode(): Int = status
        override fun getInputStream() = body.byteInputStream()
    }

    @Test fun oneFixedPublicRequestCarriesNoAccountTokenAndRejectsRedirects() {
        val response = Response(200, manifest().toString())
        var requests = 0
        var releases = 0
        val result = PreviewPublicCatalog.fetch(
            connect = { url ->
                requests++
                assertEquals(PreviewPublicCatalog.source, url.toExternalForm())
                response
            }, release = { assertSame(response, it); releases++ }, checkActive = {}
        )
        assertEquals(72, result.offer.code)
        assertEquals(1, requests)
        assertEquals(1, releases)
        assertNull(response.getRequestProperty("Authorization"))
        assertFalse(response.instanceFollowRedirects)
        assertTrue(response.closed)
        for (code in listOf(301, 302, 401, 403, 429, 503)) {
            val fail = Response(code, "")
            val error = assertThrows(PreviewPublicCatalog.Unavailable::class.java) {
                PreviewPublicCatalog.fetch({ fail }, {}, {})
            }
            assertEquals("HTTP-$code", error.label)
            assertTrue(fail.closed)
        }
        assertThrows(PreviewPublicCatalog.NotPublished::class.java) {
            PreviewPublicCatalog.fetch({ Response(404, "") }, {}, {})
        }
        assertThrows(PreviewPublicCatalog.Unavailable::class.java) {
            PreviewPublicCatalog.fetch({ Response(200, "x".repeat(16385)) }, {}, {})
        }
    }

    @Test fun successfulOrFailedPublishedCatalogDoesNotCallAccountLookup() {
        var legacyCalls = 0
        val legacy = { legacyCalls++; "legacy" }
        assertEquals("offer", PreviewPublicCatalog.preferPublished(false, { "offer" }, legacy))
        assertNull(PreviewPublicCatalog.preferPublished<String?>(true, { null }, legacy))
        assertEquals(0, legacyCalls)
        assertThrows(PreviewPublicCatalog.Unavailable::class.java) {
            PreviewPublicCatalog.preferPublished(false, { throw PreviewPublicCatalog.Unavailable("METADATA") }, legacy)
        }
        assertThrows(PreviewPublicCatalog.NotPublished::class.java) {
            PreviewPublicCatalog.preferPublished(true, { throw PreviewPublicCatalog.NotPublished() }, legacy)
        }
        assertEquals(0, legacyCalls)
        assertEquals("legacy", PreviewPublicCatalog.preferPublished(false,
            { throw PreviewPublicCatalog.NotPublished() }, legacy))
        assertEquals(1, legacyCalls)
    }
}
