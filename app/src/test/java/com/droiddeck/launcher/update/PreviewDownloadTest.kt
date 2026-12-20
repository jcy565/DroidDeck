package com.droiddeck.launcher.update

import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.junit.Assert.*
import org.junit.Test

class PreviewDownloadTest {
    private data class Reply(val status: Int, val location: String? = null)

    private class Fake(url: URL, private val reply: Reply) : HttpURLConnection(url) {
        var disconnected = false
        override fun connect() = Unit
        override fun disconnect() { disconnected = true }
        override fun usingProxy() = false
        override fun getResponseCode() = reply.status
        override fun getHeaderField(name: String?) = if (name == "Location") reply.location else null
        override fun getInputStream() = ByteArrayInputStream(byteArrayOf(42))
    }

    private class Route(vararg replies: Reply) {
        private val queued = ArrayDeque(replies.toList())
        val requests = mutableListOf<Fake>()
        val released = mutableListOf<HttpURLConnection>()
        fun read(token: String? = "test-token", consume: (java.io.InputStream) -> Int = { it.read() }) =
            PreviewDownload.read(45, 10, token, { Fake(it, queued.removeFirst()).also(requests::add) },
                { released.add(it) }, {}, consume)
    }

    @Test fun directGitHubDownloadNeverForwardsCredentialsToStorage() {
        val route = Route(Reply(302, "https://example.blob.core.windows.net/artifact"), Reply(200))
        assertEquals(42, route.read())
        assertEquals("/repos/jcy565/DroidDeck/actions/artifacts/45/zip", route.requests[0].url.path)
        assertEquals("Bearer test-token", route.requests[0].getRequestProperty("Authorization"))
        assertNull(route.requests[1].getRequestProperty("Authorization"))
        assertEquals(route.requests, route.released)
        assertTrue(route.requests.all { !it.instanceFollowRedirects && it.disconnected })
    }

    @Test fun refusedGitHubRequestFallsBackWithoutCredentials() {
        val route = Route(Reply(403), Reply(302, "/actions/artifacts/45.zip"), Reply(200))
        assertEquals(42, route.read())
        assertEquals(listOf("api.github.com", "nightly.link", "nightly.link"), route.requests.map { it.url.host })
        assertTrue(route.requests.drop(1).all { it.getRequestProperty("Authorization") == null })
    }

    @Test fun missingLoginUsesOnlyPublicRouteAndReportsOutage() {
        val route = Route(Reply(500))
        val failure = runCatching { route.read(null) }.exceptionOrNull() as PreviewDownload.Unavailable
        assertEquals("DD-PREVIEW-MIRROR-HTTP-500", failure.message)
        assertNull(route.requests.single().getRequestProperty("Authorization"))
    }

    @Test fun bothSourcesReportTheirOwnStatus() {
        val failure = runCatching { Route(Reply(401), Reply(500)).read() }.exceptionOrNull()
        assertEquals("DD-PREVIEW-GITHUB-HTTP-401 / DD-PREVIEW-MIRROR-HTTP-500", failure?.message)
    }

    @Test fun unexpectedDirectRedirectIsRejectedBeforeOpeningOrFallingBack() {
        for (next in listOf("https://evil.example/x", "https://nightly.link/x", "http://objects.githubusercontent.com/x",
            "https://api.github.com/repos/jcy565/DroidDeck/actions/artifacts/45/zip", "https://objects.githubusercontent.com:444/x")) {
            val route = Route(Reply(302, next))
            assertTrue(runCatching { route.read() }.exceptionOrNull() is IllegalArgumentException)
            assertEquals(1, route.requests.size)
        }
    }

    @Test fun localWriteErrorDoesNotImpersonateSourceOutageOrRetry() {
        val route = Route(Reply(302, "https://example.blob.core.windows.net/artifact"), Reply(200))
        val failure = runCatching { route.read { throw IOException("disk") } }.exceptionOrNull()
        assertEquals("disk", failure?.message)
        assertEquals(2, route.requests.size)
    }
}
