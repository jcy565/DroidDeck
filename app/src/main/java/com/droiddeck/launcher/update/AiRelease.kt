package com.droiddeck.launcher.update

import com.droiddeck.launcher.BuildConfig
import com.droiddeck.launcher.files.AiGameGate
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.Signature
import java.security.cert.CertificateFactory
import java.util.Base64
import org.json.JSONObject

internal object AiRelease {
    fun verify(raw: String, pin: String = BuildConfig.RELEASE_SIGNER): JSONObject {
        require(raw.length in 1..524288)
        val envelope = JSONObject(raw)
        fun decode(key: String) = Base64.getDecoder().decode(envelope.getString(key))
        val cert = CertificateFactory.getInstance("X.509").generateCertificate(decode("certificate").inputStream())
        val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString("") { "%02x".format(it) }
        require(AppUpdates.validSigner(pin, listOf(digest))) { "업데이트 인증서 불일치" }
        val bytes = decode("payload")
        val algorithm = when (cert.publicKey.algorithm) {
            "RSA" -> "SHA256withRSA"
            "EC" -> "SHA256withECDSA"
            else -> error("Unsupported signing key")
        }
        require(Signature.getInstance(algorithm).run {
            initVerify(cert.publicKey)
            update(bytes)
            verify(decode("signature"))
        }) { "업데이트 서명 불일치" }
        return JSONObject(String(bytes, Charsets.UTF_8))
    }

    fun validate(root: JSONObject, floor: Long, previous: String?, installed: Int) {
        val seq = root.getLong("sequence")
        require(seq in 23L..2100000000L && seq >= floor && seq >= installed)
        if (seq == floor) require(previous == root.toString()) { "동일 버전 메타데이터 변경 거부" }
        require(root.getInt("minVersionCode") in 1..installed)
        val channel = root.getString("channel")
        require(channel == "stable" || channel == "preview")
        require(!root.has(if (channel == "stable") "preview" else "stable"))
        require(listOf("tests","previews","recentPreviews").none { root.has(it) })
        val r = root.getJSONObject(channel)
        require(r.getLong("versionCode") == seq && r.getString("version").isNotBlank())
        require(r.getString("upstream").matches(Regex("[a-f0-9]{40}")))
        require(r.getString("url") == "https://github.com/jcy565/DroidDeck/releases/tag/ai-" + r.getString("commit"))
        val apk = r.getJSONObject("apks").getJSONObject("com.droiddeck.launcher.ai")
        require(apk.getLong("size") in 1L..536870912L)
    }

    fun allowed(url: URL) = url.protocol == "https" && url.port in listOf(-1,443) &&
        url.userInfo == null && url.host in setOf("github.com","release-assets.githubusercontent.com","objects.githubusercontent.com")

    fun open(source: String): HttpURLConnection {
        var url = URL(source)
        repeat(5) {
            require(allowed(url)) { "허용되지 않은 업데이트 주소" }
            val c = AiGameGate.track(url.openConnection() as HttpURLConnection)
            c.instanceFollowRedirects = false
            c.connectTimeout = 15000
            c.readTimeout = 20000
            c.setRequestProperty("Accept-Encoding", "identity")
            c.setRequestProperty("User-Agent", "DroidDeck-app")
            c.setRequestProperty("Cache-Control", "no-cache")
            try {
                if (c.responseCode !in listOf(301,302,303,307,308)) return c
                url = URL(url, requireNotNull(c.getHeaderField("Location")))
            } catch (e: Exception) {
                c.disconnect()
                AiGameGate.release(c)
                throw e
            }
            c.disconnect()
            AiGameGate.release(c)
        }
        error("업데이트 리디렉션 제한 초과")
    }
}
