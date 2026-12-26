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
import kotlinx.coroutines.CancellationException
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

    enum class Stage { START, POLL, TOKEN, KEYSTORE, STORAGE }
    enum class Reason(val action: String) {
        TIMEOUT("응답 시간이 초과됐어요. 네트워크를 확인한 뒤 새 코드로 다시 시도하세요."),
        DNS("GitHub 주소를 찾지 못했어요. 인터넷과 DNS 설정을 확인한 뒤 새 코드로 다시 시도하세요."),
        CONNECT("GitHub 서버에 연결하지 못했어요. 네트워크를 확인한 뒤 새 코드로 다시 시도하세요."),
        INTERRUPTED("GitHub 응답이 도중에 끊겼어요. 네트워크를 확인한 뒤 새 코드로 다시 시도하세요."),
        NETWORK("GitHub와 통신하지 못했어요. 인터넷과 앱의 데이터 사용 설정을 확인한 뒤 새 코드로 다시 시도하세요."),
        TLS("보안 연결을 확인할 수 없어요. 기기 시간과 네트워크를 확인하세요."),
        SERVICE("GitHub가 요청을 처리하지 못했어요. 잠시 후 새 코드로 다시 시도하세요."),
        LIMIT("GitHub 요청 한도에 도달했어요. 잠시 후 다시 시도하세요."),
        EXPIRED("코드가 만료됐어요. 새 코드를 받으세요."),
        INVALID_CODE("유효하지 않은 코드예요. 새 코드를 받으세요."),
        DENIED("GitHub에서 승인이 거부됐어요. 연결하려면 새 코드를 받으세요."),
        CONFIG("앱의 GitHub 로그인 설정을 확인해야 해요. Preview 업데이트를 확인하세요."),
        RESPONSE("GitHub 응답을 확인할 수 없어요. Preview 업데이트를 확인하세요."),
        SCOPE_UNKNOWN("공개 정보 전용 권한인지 확인할 수 없어요. 연결 없이 Preview를 확인하세요."),
        SCOPE_EXTRA("추가 권한이 포함돼 연결을 중단했어요. GitHub에서 앱 권한을 확인하세요."),
        FORMAT("지원하는 로그인 형식이 아니에요. Preview 업데이트를 확인하세요."),
        EXPIRY("로그인 유효 기간을 확인할 수 없어요. Preview 업데이트를 확인하세요."),
        KEY("기기 보안 저장소를 사용할 수 없어요. 잠금을 해제한 뒤 다시 시도하세요."),
        WRITE("연결 정보를 저장하지 못했어요. 기기 저장 공간을 확인하세요."),
        VERIFY("저장한 연결 정보를 확인하지 못했어요. 연결 없이 Preview를 확인하세요.")
    }
    class Failure(val stage: Stage, val reason: Reason) : Exception("${stage.name}/${reason.name}") {
        val notice get() = "GitHub [${stage.name}/${reason.name}] ${reason.action}"
    }

    internal inline fun <T> guarded(stage: Stage, fallback: Reason, block: () -> T): T = try {
        block()
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (known: Failure) {
        throw known
    } catch (e: Exception) {
        val reason = if (stage != Stage.START && stage != Stage.POLL) fallback else when (e) {
            is javax.net.ssl.SSLException -> Reason.TLS
            is java.net.SocketTimeoutException -> Reason.TIMEOUT
            is java.net.UnknownHostException -> Reason.DNS
            is java.net.ConnectException, is java.net.NoRouteToHostException -> Reason.CONNECT
            is java.net.HttpRetryException, is java.net.ProtocolException -> Reason.SERVICE
            is java.io.EOFException, is java.net.SocketException -> Reason.INTERRUPTED
            is java.io.IOException -> Reason.NETWORK
            else -> fallback
        }
        throw Failure(stage, reason)
    }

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
        val scope = body.opt("scope") as? String ?: throw Failure(Stage.TOKEN, Reason.SCOPE_UNKNOWN)
        if (scope.isNotBlank()) throw Failure(Stage.TOKEN, Reason.SCOPE_EXTRA)
        val token = body.opt("access_token") as? String
        if (!(body.opt("token_type") as? String).equals("bearer", ignoreCase = true) ||
            token == null || !token.matches(Regex("gho_[A-Za-z0-9]{20,255}"))) {
            throw Failure(Stage.TOKEN, Reason.FORMAT)
        }
        val expires = if (body.has("expires_in")) {
            val seconds = body.opt("expires_in").toString().toLongOrNull()
            if (seconds == null || seconds !in 1..31_536_000L) throw Failure(Stage.TOKEN, Reason.EXPIRY)
            nowSeconds + seconds
        } else if (body.has("refresh_token") || body.has("refresh_token_expires_in")) {
            throw Failure(Stage.TOKEN, Reason.EXPIRY)
        } else Long.MAX_VALUE
        return Credential(token, expires)
    }

    fun begin(): Code = guarded(Stage.START, Reason.RESPONSE) {
        if (!available) throw Failure(Stage.START, Reason.CONFIG)
        readCode(post("/login/device/code", mapOf("client_id" to clientId)), SystemClock.elapsedRealtime())
    }

    suspend fun finish(code: Code, onRetry: suspend (Reason?) -> Unit = {}): Credential =
        poll(code, SystemClock::elapsedRealtime, ::delay, onRetry) {
        post("/login/oauth/access_token", mapOf("client_id" to clientId, "device_code" to code.device,
            "grant_type" to "urn:ietf:params:oauth:grant-type:device_code"))
    }

    internal suspend fun poll(code: Code, now: () -> Long, sleep: suspend (Long) -> Unit,
                              onRetry: suspend (Reason?) -> Unit = {}, reply: () -> JSONObject): Credential {
        var interval = code.intervalMs
        var lastFailure: Failure? = null
        var failures = 0
        while (now() + interval < code.expiresAt) {
            sleep(interval)
            if (now() >= code.expiresAt) break
            val body = try {
                guarded(Stage.POLL, Reason.RESPONSE) { reply() }
            } catch (failure: Failure) {
                if (failure.stage != Stage.POLL || failure.reason !in setOf(
                        Reason.DNS, Reason.CONNECT, Reason.INTERRUPTED, Reason.NETWORK, Reason.TIMEOUT
                    ) || ++failures > 3) throw failure
                lastFailure = failure
                interval = (interval * 2).coerceAtMost(900_000L)
                onRetry(failure.reason)
                continue
            }
            if (lastFailure != null) onRetry(null)
            lastFailure = null
            failures = 0
            if (now() >= code.expiresAt) break
            if (!body.has("error")) return readToken(body, System.currentTimeMillis() / 1000L)
            if (body.has("access_token")) throw Failure(Stage.POLL, Reason.RESPONSE)
            when (body.opt("error")) {
                "authorization_pending" -> Unit
                "slow_down" -> {
                    val seconds = if (body.has("interval")) body.opt("interval").toString().toLongOrNull() else 0L
                    if (seconds == null || seconds !in 0..900L) throw Failure(Stage.POLL, Reason.RESPONSE)
                    interval = maxOf(interval + 5_000L, seconds * 1000L)
                }
                "access_denied" -> throw Failure(Stage.POLL, Reason.DENIED)
                "expired_token" -> throw Failure(Stage.POLL, Reason.EXPIRED)
                "incorrect_device_code" -> throw Failure(Stage.POLL, Reason.INVALID_CODE)
                "incorrect_client_credentials", "device_flow_disabled", "unsupported_grant_type" ->
                    throw Failure(Stage.POLL, Reason.CONFIG)
                else -> throw Failure(Stage.POLL, Reason.RESPONSE)
            }
        }
        throw lastFailure ?: Failure(Stage.POLL, Reason.EXPIRED)
    }

    internal fun response(stage: Stage, status: Int, payload: String): JSONObject {
        if (status == 429) throw Failure(stage, Reason.LIMIT)
        if (status != 200 && status != 400) throw Failure(stage, Reason.SERVICE)
        val body = guarded(stage, Reason.RESPONSE) { JSONObject(payload) }
        if (status == 400 && (body.opt("error") !is String || body.has("access_token"))) {
            throw Failure(stage, Reason.RESPONSE)
        }
        if (stage == Stage.START && body.has("error")) {
            throw Failure(stage, when (body.opt("error")) {
                "incorrect_client_credentials", "device_flow_disabled" -> Reason.CONFIG
                else -> Reason.RESPONSE
            })
        }
        return body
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
            val stage = if (path == "/login/device/code") Stage.START else Stage.POLL
            val status = connection.responseCode
            val stream = when (status) {
                200 -> connection.inputStream
                400 -> connection.errorStream ?: throw Failure(stage, Reason.SERVICE)
                429 -> throw Failure(stage, Reason.LIMIT)
                else -> throw Failure(stage, Reason.SERVICE)
            }
            val payload = stream.use { input ->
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
            return response(stage, status, payload)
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

    enum class SavedState { CONNECTED, MISSING, UNAVAILABLE, EXPIRED, INVALID, REJECTED, DISABLED }
    private class Saved(val state: SavedState, val credential: String? = null)

    private fun rejectedPreference(context: Context) =
        context.getSharedPreferences("preview-github-credential-v1", Context.MODE_PRIVATE)

    private fun readSaved(context: Context): Saved {
        if (!available) return Saved(SavedState.DISABLED)
        val atomic = try { file(context) } catch (_: Exception) { return Saved(SavedState.UNAVAILABLE) }
        val data = try {
            atomic.readFully()
        } catch (_: java.io.FileNotFoundException) {
            // An interrupted AtomicFile write may have left a backup. Never
            // treat an unreadable existing file as an intentional logout.
            val base = atomic.baseFile
            return Saved(if (base.exists() || File(base.path + ".bak").exists() ||
                File(base.path + ".new").exists()) SavedState.UNAVAILABLE else SavedState.MISSING)
        } catch (_: Exception) {
            return Saved(SavedState.UNAVAILABLE)
        }
        if (data.size !in 29..384) return Saved(SavedState.INVALID)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, data.copyOfRange(0, 12)))
            cipher.updateAAD(clientId.toByteArray(Charsets.UTF_8))
            val plain = cipher.doFinal(data, 12, data.size - 12)
            try {
                val value = String(plain, Charsets.UTF_8)
                val now = System.currentTimeMillis() / 1000L
                val state = payloadState(value, now)
                Saved(state, if (state == SavedState.CONNECTED) decoded(value, now) else null)
            } finally { plain.fill(0) }
        } catch (_: Exception) {
            // A key may be temporarily inaccessible during an upgrade/unlock.
            // Do not delete or generate a new key merely because reading failed.
            Saved(SavedState.UNAVAILABLE)
        }
    }

    internal fun payloadState(value: String, nowSeconds: Long): SavedState {
        val token = value.substringAfter("\n", "")
        val expires = value.substringBefore("\n").toLongOrNull() ?: return SavedState.INVALID
        if (!token.matches(Regex("gho_[A-Za-z0-9]{20,255}"))) return SavedState.INVALID
        return if (expires <= nowSeconds) SavedState.EXPIRED else SavedState.CONNECTED
    }

    @Synchronized fun connectionStatus(context: Context): SavedState {
        val saved = readSaved(context)
        if (saved.state != SavedState.CONNECTED) return saved.state
        return try {
            if (rejectedPreference(context).getBoolean("rejected", false)) SavedState.REJECTED else SavedState.CONNECTED
        } catch (_: Exception) { SavedState.UNAVAILABLE }
    }

    @Synchronized fun token(context: Context): String? {
        if (!available) return null
        return try {
            if (rejectedPreference(context).getBoolean("rejected", false)) null else readSaved(context).credential
        } catch (_: Exception) { null }
    }

    internal fun decoded(value: String, nowSeconds: Long): String? =
        if (payloadState(value, nowSeconds) == SavedState.CONNECTED) value.substringAfter("\n") else null

    @Synchronized fun save(context: Context, credential: Credential) {
        check(available)
        val token = credential.token
        require(token.matches(Regex("gho_[A-Za-z0-9]{20,255}")))
        val data = guarded(Stage.KEYSTORE, Reason.KEY) {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key(true))
            require(cipher.iv.size == 12)
            cipher.updateAAD(clientId.toByteArray(Charsets.UTF_8))
            val plain = "${credential.expiresAt}\n$token".toByteArray(Charsets.UTF_8)
            try { cipher.iv + cipher.doFinal(plain) } finally { plain.fill(0) }
        }
        guarded(Stage.STORAGE, Reason.WRITE) {
            val file = file(context)
            val stream = file.startWrite()
            try {
                stream.write(data)
                file.finishWrite(stream)
            } catch (failure: Exception) {
                file.failWrite(stream)
                throw failure
            }
            if (!file.readFully().contentEquals(data)) throw Failure(Stage.STORAGE, Reason.VERIFY)
        }
        if (readSaved(context).credential != token) throw Failure(Stage.KEYSTORE, Reason.VERIFY)
        if (!rejectedPreference(context).edit().remove("rejected").commit()) throw Failure(Stage.STORAGE, Reason.WRITE)
    }

    @Synchronized fun disconnect(context: Context) {
        file(context).delete()
        store().deleteEntry(alias)
        rejectedPreference(context).edit().remove("rejected").commit()
    }

    @Synchronized fun forgetRejected(context: Context, rejected: String) {
        // A provider 401 disables use but must not erase the credential/key.
        // Reconnection, if needed, replaces it only after a validated approval.
        if (token(context) == rejected) rejectedPreference(context).edit().putBoolean("rejected", true).commit()
    }

    fun reviewAuthorization() = reviewUrl + clientId
}
