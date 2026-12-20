package com.droiddeck.launcher.update

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** The connected account may read this public artifact, never authorize its storage redirect. */
internal object PreviewDownload {
    private val redirectStatuses = setOf(301, 302, 303, 307, 308)

    class Unavailable(val github: String?, val mirror: String) : IOException(
        if (github == null) "DD-PREVIEW-MIRROR-$mirror"
        else "DD-PREVIEW-GITHUB-$github / DD-PREVIEW-MIRROR-$mirror"
    )

    private class Status(val code: Int) : IOException()

    private fun reason(failure: IOException): String =
        if (failure is Status) "HTTP-${failure.code}" else "NETWORK"

    private fun trustedBlob(url: URL): Boolean =
        url.protocol == "https" && url.port in listOf(-1, 443) && url.userInfo == null &&
            (url.host in setOf("objects.githubusercontent.com", "release-assets.githubusercontent.com") ||
                url.host.endsWith(".actions.githubusercontent.com") ||
                url.host.endsWith(".blob.core.windows.net"))

    fun <T> read(
        artifact: Long,
        suite: Long,
        token: String?,
        connect: (URL) -> HttpURLConnection,
        release: (HttpURLConnection) -> Unit,
        checkActive: () -> Unit,
        consume: (InputStream) -> T,
    ): T {
        require(artifact > 0 && suite > 0)
        var started = false
        fun transfer(source: URL, github: Boolean): T {
            var url = source
            repeat(5) { hop ->
                checkActive()
                val apiRequest = github && hop == 0
                require(if (apiRequest) url == source else trustedBlob(url) ||
                    (!github && url.host == "nightly.link" && url.protocol == "https" &&
                        url.port in listOf(-1, 443) && url.userInfo == null))
                val connection = connect(url)
                try {
                    connection.instanceFollowRedirects = false
                    connection.connectTimeout = 15_000
                    connection.readTimeout = 45_000
                    connection.useCaches = false
                    connection.setRequestProperty("User-Agent", "DroidDeck-AI")
                    connection.setRequestProperty("Accept-Encoding", "identity")
                    if (apiRequest) {
                        connection.setRequestProperty("Accept", "application/vnd.github+json")
                        connection.setRequestProperty("Authorization", "Bearer ${requireNotNull(token)}")
                    }
                    val status = connection.responseCode
                    checkActive()
                    if (status in redirectStatuses) {
                        url = URL(url, requireNotNull(connection.getHeaderField("Location")))
                    } else {
                        if (status != 200) throw Status(status)
                        // The authenticated API must not return payload bytes or forward its credentials.
                        require(!apiRequest)
                        val stream = connection.inputStream
                        started = true
                        return stream.use(consume)
                    }
                } finally {
                    connection.disconnect()
                    release(connection)
                }
            }
            error("Too many Preview download redirects")
        }
        var githubReason: String? = null
        if (token != null) {
            try {
                return transfer(URL("https://api.github.com/repos/jcy565/DroidDeck/actions/artifacts/$artifact/zip"), true)
            } catch (failure: IOException) {
                checkActive()
                if (started) throw failure
                githubReason = reason(failure)
            }
        }
        try {
            return transfer(URL("https://nightly.link/jcy565/DroidDeck/suites/$suite/artifacts/$artifact"), false)
        } catch (failure: IOException) {
            checkActive()
            if (started) throw failure
            throw Unavailable(githubReason, reason(failure))
        }
    }
}
