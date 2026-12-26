package com.droiddeck.launcher.update

import com.droiddeck.launcher.files.AiGameGate
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

/**
 * Public, repository-owned metadata for builds already verified by the maintainer.
 * This is not a replacement for APK/ZIP validation: PreviewSource.prepare/sign
 * still checks exact ZIP size and hash, source, package, version, CI certificate
 * and device signer. No credentials go to the static catalog.
 */
internal object PreviewPublicCatalog {
    const val source = "https://raw.githubusercontent.com/jcy565/DroidDeck/dot-preview-public-catalog/preview.json"
    private const val maxBytes = 16384
    private const val maxArchive = 536870912L

    class NotPublished : IOException("DD-PREVIEW-CATALOG-NOT-PUBLISHED")
    class Unavailable(val label: String) : IOException("DD-PREVIEW-CATALOG-$label")

    data class Entry(val offer: PreviewSource.Offer, val expiresAt: Long, val identity: String)

    private fun integral(obj: JSONObject, key: String): Long = when (val value = obj.get(key)) {
        is Int -> value.toLong()
        is Long -> value
        else -> throw IllegalArgumentException("Invalid catalog integer")
    }

    internal fun parse(payload: String): Entry {
        require(payload.toByteArray(Charsets.UTF_8).size in 1..maxBytes)
        val root = JSONObject(payload)
        require(root.keys().asSequence().toSet() == setOf("schema", "repository", "branch", "commit",
            "versionCode", "run", "suite", "artifact", "size", "sha256", "ciSignerSha256", "expiresAt", "checks"))
        require(integral(root, "schema") == 1L && root.getString("repository") == PreviewSource.repo &&
            root.getString("branch") == PreviewSource.branch && root.getString("ciSignerSha256") == DeviceApk.CI)
        val commit = root.getString("commit")
        val digest = root.getString("sha256")
        val code = integral(root, "versionCode")
        val run = integral(root, "run")
        val suite = integral(root, "suite")
        val artifact = integral(root, "artifact")
        val size = integral(root, "size")
        val expires = integral(root, "expiresAt")
        require(commit.matches(Regex("[a-f0-9]{40}")) && digest.matches(Regex("[a-f0-9]{64}")))
        require(code in 23L..2100000000L && size in 1..maxArchive &&
            run > 0 && suite > 0 && artifact > 0 && expires in 1L..4102444800L)
        val tests = root.getJSONObject("checks")
        val names = listOf("unit", "native", "model", "apkVerify")
        require(tests.keys().asSequence().toSet() == names.toSet())
        val receipts = names.map { integral(tests, it).also { id -> require(id > 0) } }
        require((receipts + run).distinct().size == receipts.size + 1)
        val offer = PreviewSource.Offer(commit, run, suite, artifact, code.toInt(), size, digest)
        val identity = (listOf(commit, run.toString(), suite.toString(), artifact.toString(), code.toString(),
            size.toString(), digest, expires.toString(), DeviceApk.CI) + receipts.map { it.toString() }).joinToString("|")
        return Entry(offer, expires, identity)
    }

    internal fun select(entry: Entry, installed: Int, floor: Int, previous: String?, nowSeconds: Long): PreviewSource.Offer? {
        if (entry.offer.code < floor || floor < 0 || installed < 0) throw Unavailable("ROLLBACK")
        if (entry.offer.code == floor && entry.identity != previous) throw Unavailable("CHANGED")
        if (entry.offer.code <= installed) return null
        if (nowSeconds !in 1L until entry.expiresAt) throw Unavailable("EXPIRED")
        return entry.offer
    }

    internal fun <T> preferPublished(seen: Boolean, catalog: () -> T, legacy: () -> T): T =
        try { catalog() } catch (missing: NotPublished) {
            if (seen) throw missing
            legacy()
        }

    fun fetch(
        connect: (URL) -> HttpURLConnection = { AiGameGate.track(it.openConnection() as HttpURLConnection) },
        release: (HttpURLConnection) -> Unit = { AiGameGate.release(it) },
        checkActive: () -> Unit = { AiGameGate.check() },
    ): Entry {
        val connection = connect(URL(source))
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 5000
            connection.readTimeout = 8000
            connection.useCaches = false
            connection.setRequestProperty("User-Agent", "DroidDeck-AI")
            connection.setRequestProperty("Accept-Encoding", "identity")
            connection.setRequestProperty("Cache-Control", "no-cache")
            val status = connection.responseCode
            if (status == 404) throw NotPublished()
            if (status != 200) throw Unavailable("HTTP-$status")
            val raw = connection.inputStream.use { input ->
                val bytes = ByteArray(maxBytes + 1)
                var n = 0
                while (n < bytes.size) {
                    checkActive()
                    val count = input.read(bytes, n, bytes.size - n)
                    if (count < 0) break
                    require(count > 0)
                    n += count
                }
                if (n !in 1..maxBytes) throw Unavailable("METADATA")
                String(bytes, 0, n, Charsets.UTF_8)
            }
            return try { parse(raw) } catch (_: Exception) { throw Unavailable("METADATA") }
        } catch (failure: kotlinx.coroutines.CancellationException) {
            throw failure
        } catch (failure: NotPublished) {
            throw failure
        } catch (failure: Unavailable) {
            throw failure
        } catch (_: IOException) {
            throw Unavailable("NETWORK")
        } finally {
            connection.disconnect()
            release(connection)
        }
    }
}
