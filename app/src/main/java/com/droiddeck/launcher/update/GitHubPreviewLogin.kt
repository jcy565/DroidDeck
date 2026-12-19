package com.droiddeck.launcher.update

import android.content.Context
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.droiddeck.launcher.BuildConfig
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.delay
import org.json.JSONObject

internal object GitHubPreviewLogin {
    const val authorizeUrl = "https://github.com/login/device"
    const val reviewUrl = "https://github.com/settings/connections/applications/"
    private const val alias = "droiddeck_preview_github_v1"
    private val clientId = BuildConfig.PREVIEW_GITHUB_CLIENT_ID
    val available get() = clientId.isNotEmpty()
    class Credential(val token: String, val expiresAt: Long)
    class Code(val user: String, val device: String, val expiresAt: Long, val intervalMs: Long)

    internal fun readCode(body: JSONObject, now: Long): Code {
        require(body.getString("verification_uri") == authorizeUrl)
        val user = body.getString("user_code")
        val device = body.getString("device_code")
        val seconds = body.getLong("expires_in")
        val interval = body.getLong("interval")
        require(user.matches(Regex("[A-Z0-9]{4}-[A-Z0-9]{4}")) &&
            device.matches(Regex("[A-Za-z0-9_-]{20,128}")) && seconds in 1..900L && interval in 1..60L)
        return Code(user, device, now + seconds * 1000, interval * 1000)
    }

    internal fun readToken(body: JSONObject, nowSeconds: Long): Credential {
        require(body.has("scope") && body.getString("scope").isBlank() &&
            body.getString("token_type").equals("bearer", ignoreCase = true))
        val token = body.getString("access_token")
        require(token.matches(Regex("gho_[A-Za-z0-9]{20,255}")))
        val expires = if (body.has("expires_in")) {
            val seconds = body.getLong("expires_in")
            require(seconds in 1..31_536_000L)
            nowSeconds + seconds
        } else Long.MAX_VALUE
        return Credential(token, expires)
    }

    fun begin(): Code {
        check(available)
        return readCode(post("/login/device/code", mapOf("client_id" to clientId)), SystemClock.elapsedRealtime())
    }

    suspend fun finish(code: Code): Credential = poll(code, SystemClock::elapsedRealtime, ::delay) {
        post("/login/oauth/access_token", mapOf("client_id" to clientId, "device_code" to code.device,
            "grant_type" to "urn:ietf:params:oauth:grant-type:device_code"))
    }

    internal suspend fun poll(code: Code, now: () -> Long, sleep: suspend (Long) -> Unit,
                              reply: () -> JSONObject): Credential {
        var interval = code.intervalMs
        while (now() + interval < code.expiresAt) {
            sleep(interval)
            check(now() < code.expiresAt)
            val body = reply()
            when (body.optString("error")) {
                "" -> { check(now() < code.expiresAt); return readToken(body, System.currentTimeMillis() / 1000L) }
                "authorization_pending" -> Unit
                "slow_down" -> interval = maxOf(interval + 5_000L, body.optLong("interval", 0).coerceIn(0, 900) * 1000L)
                else -> error("GitHub authorization declined or unavailable")
            }
        }
        error("GitHub authorization expired")
    }

    private fun post(path: String, values: Map<String, String>): JSONObject {
        require(path == "/login/device/code" || path == "/login/oauth/access_token")
        val connection = URL("https://github.com" + path).openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 5_000
            connection.readTimeout = 8_000
            connection.requestMethod = "POST"
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            connection.doOutput = true
            val form = values.entries.joinToString("&") { (name, value) ->
                name + "=" + URLEncoder.encode(value, "UTF-8")
            }.toByteArray(Charsets.UTF_8)
            connection.setFixedLengthStreamingMode(form.size)
            connection.outputStream.use { it.write(form) }
            check(connection.responseCode == 200)
            val payload = connection.inputStream.use { input ->
                val bytes = ByteArray(8193)
                var count = 0
                while (count < bytes.size) {
                    val read = input.read(bytes, count, bytes.size - count)
                    if (read < 0) break
                    count += read
                }
                require(count in 1..8192)
                String(bytes, 0, count, Charsets.UTF_8)
            }
            return JSONObject(payload)
        } finally { connection.disconnect() }
    }

    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, alias))
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun key(create: Boolean): SecretKey {
        (store().getKey(alias, null) as? SecretKey)?.let { return it }
        check(create)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    @Synchronized fun token(context: Context): String? {
        if (!available) return null
        return runCatching {
            val data = file(context).readFully()
            require(data.size in 29..384)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, data.copyOfRange(0, 12)))
            cipher.updateAAD(clientId.toByteArray(Charsets.UTF_8))
            val plain = cipher.doFinal(data, 12, data.size - 12)
            try { decoded(String(plain, Charsets.UTF_8), System.currentTimeMillis() / 1000L) }
            finally { plain.fill(0) }
        }.getOrNull()
    }

    internal fun decoded(value: String, nowSeconds: Long): String? {
        val token = value.substringAfter("\n", "")
        val expires = value.substringBefore("\n").toLongOrNull() ?: return null
        return token.takeIf { expires > nowSeconds && it.matches(Regex("gho_[A-Za-z0-9]{20,255}")) }
    }

    @Synchronized fun save(context: Context, credential: Credential) {
        check(available)
        val token = credential.token
        require(token.matches(Regex("gho_[A-Za-z0-9]{20,255}")))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(true))
        require(cipher.iv.size == 12)
        cipher.updateAAD(clientId.toByteArray(Charsets.UTF_8))
        val plain = "${credential.expiresAt}\n$token".toByteArray(Charsets.UTF_8)
        val data = try { cipher.iv + cipher.doFinal(plain) } finally { plain.fill(0) }
        val file = file(context)
        val stream = file.startWrite()
        try {
            stream.write(data)
            file.finishWrite(stream)
        } catch (failure: Exception) {
            file.failWrite(stream)
            throw failure
        }
    }

    @Synchronized fun disconnect(context: Context) {
        file(context).delete()
        store().deleteEntry(alias)
    }

    @Synchronized fun forgetRejected(context: Context, rejected: String) {
        if (token(context) == rejected) disconnect(context)
    }

    fun reviewAuthorization() = reviewUrl + clientId
}
