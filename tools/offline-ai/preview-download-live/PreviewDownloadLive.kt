package com.droiddeck.launcher.update
import java.net.HttpURLConnection
import java.security.MessageDigest
fun main() {
    val token = requireNotNull(System.getenv("GH_TOKEN"))
    val hosts = mutableListOf<String>()
    val digest = PreviewDownload.read(
        17349465940L, 136685994762L, token,
        connect = { url -> hosts.add(url.host); url.openConnection() as HttpURLConnection },
        release = {}, checkActive = {},
    ) { source ->
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(65536)
        var size = 0L
        while (true) {
            val count = source.read(buf)
            if (count < 0) break
            size += count
            check(size <= 125295762L)
            md.update(buf, 0, count)
        }
        check(size == 125295762L)
        md.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }
    check(hosts.first() == "api.github.com" && hosts.size >= 2 && "nightly.link" !in hosts)
    check(digest == "8e794c325c3edbbcdc520b4aa4da1ae07ce92967c2130f6b114a164d5c3747a9")
    println("PreviewDownload used GitHub directly and verified the canonical ZIP; redirect hosts: " + hosts.joinToString())
}
