package com.droiddeck.launcher.files

import android.content.Context
import com.droiddeck.launcher.BuildConfig
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.Signature
import java.security.cert.CertificateFactory
import java.util.Base64

/** Only a catalog signed with the AI release certificate can authorize a new model. */
internal object AiModelCatalog {
    data class Model(val revision: Long, val name: String, val url: String, val sha: String,
                     val size: Long, val minRam: Long, val template: String)
    val initial = Model(1, "Qwen3.5 9B Q3_K_M",
        "https://huggingface.co/unsloth/Qwen3.5-9B-GGUF/resolve/12882f50993b7c39f492f9749ea30bd37d7d959b/Qwen3.5-9B-Q3_K_M.gguf",
        "186f5a8ea7a113615b9f7c2cffbe229239ee499caa3f28f2e874ab46cfd33c29",
        4673643680L, 6000000000L, "qwen35")
    val standard = Model(1, "Qwen3.5 4B Q4_K_M",
        "https://huggingface.co/ggml-org/Qwen3.5-4B-GGUF/resolve/8d43d974efc48399cb58957ad49c8b26bf5a109c/Qwen3.5-4B-Q4_K_M.gguf",
        "217002fa8008ef4fc6d548353a3aebef055a96e6ff8e0e2c0953ef8254a89c14",
        3032091584L, 4608L * 1024 * 1024, "qwen35")
    val balanced = Model(1, "Qwen3.5 2B Q4_K_M",
        "https://huggingface.co/lmstudio-community/Qwen3.5-2B-GGUF/resolve/56333c501c47bc68882166afadf207cb14b2275e/Qwen3.5-2B-Q4_K_M.gguf",
        "0bfe35afc9f05b7fac3fa04925e051ac7939a42a8a17ea11afc99701bea826cc",
        1270808032L, 3072L * 1024 * 1024, "qwen35")

    val nanbeige = Model(1, "Nanbeige4.3-3B Q6_K",
        "https://huggingface.co/Nanbeige/Nanbeige4.3-3B-GGUF/resolve/fe50591c889c2beeb957f0bc39a9bec23783846f/Nanbeige4.3-3B-Q6_K.gguf",
        "5d89fb9600b8ffa82a5291f13b5f1f7f6a3ff38d1c6158668621fbbff4bfca1c",
        3722832480L, 5500000000L, "nanbeige43")

    fun preferred(c: Context): List<Model> =
        (listOf(selected(c)).filter { it.revision > 1 } + listOf(nanbeige, initial, previous(c), standard, balanced))
            .distinctBy { it.sha }

    private const val ENDPOINT = "https://raw.githubusercontent.com/jcy565/DroidDeck/ai-model-catalog/catalog.json"
    private fun prefs(c: Context) = c.getSharedPreferences("ai_model_catalog_v1", Context.MODE_PRIVATE)

    internal fun parse(payload: JSONObject, appVersion: Int): Model {
        require(payload.getInt("schema") == 1 && payload.getInt("minVersionCode") <= appVersion)
        val m = Model(payload.getLong("revision"), payload.getString("name"), payload.getString("url"),
            payload.getString("sha256"), payload.getLong("size"), payload.getLong("minRam"), payload.getString("template"))
        require(m.revision > 0 && m.name.length in 1..100 && m.name.none { it.isISOControl() })
        require(m.sha.matches(Regex("[0-9a-f]{64}")) && m.size >= 100_000_000L)
        require(m.minRam in 1024L*1024*1024..7L*1024*1024*1024)
        require(m.template in setOf("qwen35", "chatml", "nanbeige43"))
        require(m.url.matches(Regex("https://huggingface\\.co/[A-Za-z0-9_-]+/[A-Za-z0-9_.-]+/resolve/[0-9a-f]{40}/[A-Za-z0-9_.-]+\\.gguf")))
        return m
    }
    internal fun verify(raw: String, expected: String = BuildConfig.RELEASE_SIGNER): Model {
        require(expected.matches(Regex("[0-9a-fA-F]{64}")) && raw.length <= 65536)
        val envelope = JSONObject(raw)
        val decoder = Base64.getDecoder()
        val cert = CertificateFactory.getInstance("X.509").generateCertificate(
            ByteArrayInputStream(decoder.decode(envelope.getString("certificate"))))
        val hash = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        require(hash.equals(expected, ignoreCase = true))
        val payload = decoder.decode(envelope.getString("payload"))
        require(payload.size <= 16384)
        val algorithm = when (cert.publicKey.algorithm) {
            "RSA" -> "SHA256withRSA"
            "EC" -> "SHA256withECDSA"
            else -> error("Unsupported catalog signing key")
        }
        require(Signature.getInstance(algorithm).run {
            initVerify(cert.publicKey); update(payload); verify(decoder.decode(envelope.getString("signature")))
        })
        return parse(JSONObject(String(payload, Charsets.UTF_8)), BuildConfig.VERSION_CODE)
    }

    fun selected(c: Context): Model = prefs(c).getString("active", null)?.let { raw ->
        runCatching { verify(raw) }.getOrDefault(initial)
    } ?: initial

    fun candidate(c: Context): Pair<Model, String?> {
        val current = selected(c)
        val connection = URL(ENDPOINT).openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10000; connection.readTimeout = 15000
            connection.setRequestProperty("Cache-Control", "no-cache")
            if (connection.responseCode == 404) return current to null
            check(connection.responseCode == 200)
            val raw = connection.inputStream.bufferedReader().use { reader ->
                val buf = CharArray(4096); val out = StringBuilder()
                while (true) { val n = reader.read(buf); if (n < 0) break
                    require(out.length + n <= 65536); out.append(buf, 0, n) }
                out.toString()
            }
            val candidate = verify(raw)
            return if (candidate.revision > current.revision) candidate to raw else current to null
        } finally { connection.disconnect() }
    }

    fun activate(c: Context, raw: String, downloaded: Model) {
        val m = verify(raw)
        require(m == downloaded && m.revision > selected(c).revision)
        check(prefs(c).edit().putString("previous", prefs(c).getString("active", null))
            .putString("active", raw).commit())
    }

    fun previous(c: Context): Model = prefs(c).getString("previous", null)?.let { raw ->
        runCatching { verify(raw) }.getOrDefault(initial)
    } ?: initial
}
