package com.droiddeck.launcher.files

import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

internal enum class UnityRelease(val filename: String, val size: Int, private val digest: String) {
    LOADER("BepInEx_win_x64_5.4.23.6.zip", 642076,
        "6c57a714a892efb4e9e1fef63d608a3391f30ec984031c465404e4ee381a0755"),
    MONO("XUnity.AutoTranslator-BepInEx-5.6.4.zip", 760364,
        "95e242dc842f09ef1fda87c2d3092fcae5e79141c030f32b7a1fb570065865d7"),
    IL2CPP("XUnity.AutoTranslator-BepInEx-IL2CPP-5.6.4.zip", 764228,
        "0f3419c7c68bb0aa664bb594efeae15ad7c557e912f9d079f59d184282e7af6d");

    val url get() = if (this == LOADER)
        "https://github.com/BepInEx/BepInEx/releases/download/v5.4.23.6/$filename"
    else "${UnityToolGuide.RELEASES}/download/v5.6.4/$filename"

    fun verify(bytes: ByteArray) {
        require(bytes.size == size && sha(bytes) == digest) { "공식 ZIP 검증 실패" }
    }

    class Failure(code: String) : java.io.IOException("공식 ZIP을 받지 못했어요. 연결을 확인하고 다시 시도하세요. [DD-XUNITY-$code]")

    fun fetch(check: () -> Unit, progress: (Int) -> Unit): ByteArray = try {
        request(check, progress)
    } catch (failure: Failure) { throw failure }
      catch (_: java.net.SocketTimeoutException) { throw Failure("TIMEOUT") }
      catch (_: java.io.IOException) { throw Failure("NETWORK") }
      catch (_: IllegalArgumentException) { throw Failure("VERIFY") }

    private fun request(check: () -> Unit, progress: (Int) -> Unit): ByteArray {
        var next = URL(url)
        repeat(4) { hop ->
            check()
            require(if (hop == 0) next.toExternalForm() == url else trustedRedirect(next))
            val connection = AiGameGate.track(next.openConnection() as HttpURLConnection)
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 15000
                connection.readTimeout = 30000
                connection.useCaches = false
                connection.setRequestProperty("Accept-Encoding", "identity")
                when (val status = connection.responseCode) {
                    301, 302, 303, 307, 308 -> next = URL(next, requireNotNull(connection.getHeaderField("Location")))
                    200 -> return connection.inputStream.use { read(it, check, progress) }
                    else -> throw Failure("HTTP-$status")
                }
            } finally { AiGameGate.release(connection); connection.disconnect() }
        }
        throw Failure("REDIRECT")
    }

    private fun read(input: InputStream, check: () -> Unit, progress: (Int) -> Unit): ByteArray {
        val bytes = ByteArray(size)
        var offset = 0
        while (offset < size) {
            check()
            val n = input.read(bytes, offset, minOf(size - offset, 32768))
            require(n > 0)
            offset += n
            progress(offset * 100 / size)
        }
        require(input.read() == -1)
        verify(bytes)
        return bytes
    }

    companion object {
        fun sha(data: ByteArray) = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
        fun trustedRedirect(url: URL) = url.protocol == "https" && url.port in listOf(-1, 443) &&
            url.userInfo == null && url.host in setOf("release-assets.githubusercontent.com", "objects.githubusercontent.com")
    }
}
