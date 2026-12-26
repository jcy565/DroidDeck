package com.droiddeck.launcher.update

import android.content.Context
import android.net.Uri
import com.droiddeck.launcher.BuildConfig
import com.droiddeck.launcher.core.Hashes
import com.droiddeck.launcher.files.AiGameGate
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipFile
import org.json.JSONObject

internal object PreviewSource {
    const val repo = "jcy565/DroidDeck"
    const val branch = "ai-quality-apk-check"
    private const val api = "https://api.github.com/repos/$repo/"
    private const val limit = 536870912L
    private val retryAtElapsedMs = LongArray(2)
    private val checks = listOf(CheckCache<Offer>(), CheckCache<Offer>())
    private val publicCatalog = CheckCache<Offer>()

    // Regular checks are coalesced; transfers may reuse exact recently verified provenance.
    internal class CheckCache<T>(
        private val elapsed: () -> Long = android.os.SystemClock::elapsedRealtime,
    ) {
        private data class Snapshot<T>(val value: T?, val checkedAt: Long)
        private var snapshot: Snapshot<T>? = null

        @Synchronized fun clear() { snapshot = null }

        @Synchronized
        fun get(fresh: Boolean, load: () -> T?): T? {
            val cached = snapshot
            if (!fresh && cached != null && elapsed() - cached.checkedAt < 120_000L) return cached.value
            snapshot = null
            return load().also { snapshot = Snapshot(it, elapsed()) }
        }
    }

    class AuthorizationExpired : java.io.IOException("GitHub Preview authorization expired")

    class RateLimited(val waitSeconds: Long) : java.io.IOException("GitHub Preview rate limit")

    internal fun backoff(status: Int, remaining: String?, reset: String?, retryAfter: String?, nowSeconds: Long): Long? {
        if (status != 403 && status != 429) return null
        val after = retryAfter?.trim()?.toLongOrNull()?.takeIf { it > 0 }
        val exhausted = remaining?.trim() == "0"
        if (status == 403 && !exhausted && after == null) return null
        val resetIn = if (exhausted) reset?.trim()?.toLongOrNull()?.takeIf { it > nowSeconds }
            ?.let { (it - nowSeconds).coerceAtMost(86_400L) } else null
        return maxOf(after?.coerceAtMost(86_400L) ?: 0L, resetIn ?: 0L).takeIf { it > 0L } ?: 60L
    }
    data class Offer(val sha: String, val run: Long, val suite: Long, val artifact: Long,
                     val code: Int, val size: Long, val digest: String)
    private const val DISPLAY_TTL_MS = 120_000L
    private const val TRANSFER_TTL_MS = 15 * 60_000L
    private fun verifiedPrefs(context: Context) = context.getSharedPreferences("verified-preview-v1", Context.MODE_PRIVATE)

    internal fun persistedWait(now: Long, until: Long): Long? {
        if (now < 0 || until <= now) return null
        val remaining = until - now
        return remaining.takeIf { it in 1..86_400_000L }?.let { (it + 999L) / 1000L }
    }

    internal fun encodeVerified(offer: Offer, checkedAt: Long): String = JSONObject().apply {
        put("checkedAt", checkedAt)
        put("sha", offer.sha)
        put("run", offer.run)
        put("suite", offer.suite)
        put("artifact", offer.artifact)
        put("code", offer.code)
        put("size", offer.size)
        put("digest", offer.digest)
    }.toString()

    internal fun decodeVerified(raw: String?, now: Long, installed: Int, maxAge: Long): Offer? = runCatching {
        val obj = JSONObject(requireNotNull(raw))
        val checkedAt = obj.getLong("checkedAt")
        require(checkedAt > 0 && now >= checkedAt && now - checkedAt < maxAge && maxAge in 1..TRANSFER_TTL_MS)
        val offer = Offer(obj.getString("sha"), obj.getLong("run"), obj.getLong("suite"),
            obj.getLong("artifact"), obj.getInt("code"), obj.getLong("size"), obj.getString("digest"))
        require(offer.sha.matches(Regex("[a-f0-9]{40}")) && offer.digest.matches(Regex("[a-f0-9]{64}")) &&
            offer.code > installed && offer.code <= 2100000000 && offer.size in 1..limit &&
            offer.run > 0 && offer.suite > 0 && offer.artifact > 0)
        offer
    }.getOrNull()

    @Synchronized fun recentVerified(context: Context, maxAge: Long = TRANSFER_TTL_MS): Offer? =
        decodeVerified(verifiedPrefs(context).getString("offer", null), System.currentTimeMillis(),
            BuildConfig.VERSION_CODE, maxAge)

    internal fun selectTransfer(artifact: Long, recent: Offer?, refresh: () -> Offer?): Offer {
        require(artifact > 0)
        // A previously verified offer is installable only for this exact artifact. The ZIP digest,
        // APK pin, build metadata and installed-version checks still run during prepare/sign.
        return (recent?.takeIf { it.artifact == artifact } ?: requireNotNull(refresh())).also {
            require(it.artifact == artifact)
        }
    }

    // Choosing a file is independent from a successful UI lookup. It does not
    // authorize metadata from the file: only an exact trusted cache/catalog offer
    // can reach prepare(), which still checks all ZIP and APK bindings.
    internal fun selectLocalOffer(recent: Offer?, refresh: () -> Offer?): Offer? =
        recent ?: refresh()

    @Synchronized fun forLocalSelection(context: Context): Offer? =
        selectLocalOffer(recentVerified(context)) { latest(context, fresh = true) }

    @Synchronized fun forTransfer(context: Context, artifact: Long): Offer =
        selectTransfer(artifact, recentVerified(context)) { latest(context, fresh = true) }

    data class Ready(val input: File, val offer: Offer, val hash: String)
    data class Signed(val file: File, val code: Int, val digest: String)

    fun allowed(url: URL): Boolean {
        val host = url.host
        return url.protocol == "https" && url.port in listOf(-1,443) && url.userInfo == null &&
            (host in setOf("nightly.link","objects.githubusercontent.com","release-assets.githubusercontent.com") ||
             host.endsWith(".blob.core.windows.net") || host.endsWith(".actions.githubusercontent.com"))
    }

    internal fun apiAuthenticationAllowed(url: URL): Boolean =
        url.protocol == "https" && url.host == "api.github.com" &&
            url.port in listOf(-1, 443) && url.userInfo == null &&
            url.path.startsWith("/repos/$repo/")

    private fun <T> request(source: String, json: Boolean, token: String? = null, read: (InputStream) -> T): T {
        var url = URL(source)
        repeat(5) {
            check(if (json) apiAuthenticationAllowed(url) else allowed(url))
            val c = AiGameGate.track(url.openConnection() as HttpURLConnection)
            try {
                c.instanceFollowRedirects = false
                c.connectTimeout = if (json) 5_000 else 15_000
                c.readTimeout = if (json) 8_000 else 45_000
                c.useCaches = false
                c.setRequestProperty("User-Agent","DroidDeck-AI")
                c.setRequestProperty("Accept-Encoding","identity")
                if (json && token != null) c.setRequestProperty("Authorization", "Bearer $token")
                val status = c.responseCode
                if (json && token != null && status == 401) throw AuthorizationExpired()
                if (json) backoff(status, c.getHeaderField("X-RateLimit-Remaining"),
                    c.getHeaderField("X-RateLimit-Reset"), c.getHeaderField("Retry-After"),
                    System.currentTimeMillis() / 1000L)?.let { wait ->
                    retryAtElapsedMs[if (token == null) 0 else 1] = android.os.SystemClock.elapsedRealtime() + wait * 1000L
                    throw RateLimited(wait)
                }
                if (status in listOf(301,302,303,307,308) && !json) {
                    url = URL(url,requireNotNull(c.getHeaderField("Location")))
                } else {
                    check(status == 200) { "HTTP $status" }
                    return c.inputStream.use(read)
                }
            } finally {
                c.disconnect()
                AiGameGate.release(c)
            }
        }
        error("다운로드 경로 확인 실패")
    }

    private fun json(path: String, token: String?) = request(api + path,true,token) { input ->
        val bytes = ByteArray(524289)
        var n = 0
        while (n < bytes.size) {
            val count = input.read(bytes,n,bytes.size-n)
            if (count <= 0) break
            n += count
        }
        require(n in 1..524288)
        JSONObject(String(bytes,0,n,Charsets.UTF_8))
    }

    fun checkRun(r: JSONObject, workflow: String, sha: String?) {
        require(r.getString("head_branch") == branch && r.getString("event") == "push" &&
            r.getString("path") == ".github/workflows/$workflow" &&
            r.getJSONObject("head_repository").getString("full_name") == repo &&
            r.getString("head_sha").matches(Regex("[a-f0-9]{40}")) &&
            (sha == null || r.getString("head_sha") == sha))
        check(r.optString("conclusion") == "success" && r.getString("status") == "completed") {
            "$workflow 검사가 통과하지 않았습니다."
        }
    }

    @Synchronized
    fun latest(context: Context, fresh: Boolean = false): Offer? = AiGameGate.work {
        if (!fresh) recentVerified(context, DISPLAY_TTL_MS)?.let { return@work it }
        val prefs = verifiedPrefs(context)
        // A public catalog needs no account and no Actions REST lookup per check.
        // After a catalog has been seen, a stale, malformed or missing manifest
        // must not silently fall back to a different or unverified version.
        PreviewPublicCatalog.preferPublished(prefs.getInt("catalogFloor", 0) > 0, catalog = {
            publicCatalog.get(fresh) {
                val entry = PreviewPublicCatalog.fetch()
                val offer = PreviewPublicCatalog.select(entry, BuildConfig.VERSION_CODE,
                    prefs.getInt("catalogFloor", 0), prefs.getString("catalogIdentity", null),
                    System.currentTimeMillis() / 1000L)
                val edit = prefs.edit().putInt("catalogFloor", entry.offer.code)
                    .putString("catalogIdentity", entry.identity)
                if (offer == null) edit.remove("offer")
                else edit.putString("offer", encodeVerified(offer, System.currentTimeMillis()))
                check(edit.commit()) { "공개 업데이트 목록을 저장하지 못했어요." }
                offer
            }
        }, legacy = {
            // Legacy direct checks only before a catalog has ever been accepted.
            val token = GitHubPreviewLogin.token(context)
            val auth = if (token == null) 0 else 1
            // GitHub's public-IP backoff survives app restarts. Account login uses a separate limit.
            if (token == null) persistedWait(System.currentTimeMillis(),
                verifiedPrefs(context).getLong("anonymousRetryUntil", 0L))?.let { throw RateLimited(it) }
            try {
                checks[auth].get(fresh) {
                    lookup(token, auth).also { offer ->
                        // Only the complete trusted GitHub lookup writes this record, never an imported ZIP.
                        val editor = verifiedPrefs(context).edit()
                        if (offer == null) editor.remove("offer")
                        else editor.putString("offer", encodeVerified(offer, System.currentTimeMillis()))
                        editor.apply()
                    }
                }
            } catch (limited: RateLimited) {
                if (token == null) verifiedPrefs(context).edit()
                    .putLong("anonymousRetryUntil", System.currentTimeMillis() + limited.waitSeconds.coerceIn(1L, 86_400L) * 1000L)
                    .apply()
                throw limited
            } catch (expired: AuthorizationExpired) {
                if (token != null) GitHubPreviewLogin.forgetRejected(context, token)
                clearAuthorizationCache()
                throw expired
            }
        })
    }

    @Synchronized fun clearAuthorizationCache() {
        checks[1].clear()
        retryAtElapsedMs[1] = 0
    }

    private fun lookup(token: String?, auth: Int): Offer? {
        val remainingMs = retryAtElapsedMs[auth] - android.os.SystemClock.elapsedRealtime()
        if (remainingMs > 0L) throw RateLimited((remainingMs + 999L) / 1000L)
        fun run(name: String, sha: String? = null): JSONObject {
            val filter = if (sha == null) "" else "&head_sha=$sha"
            val rows = json("actions/workflows/$name/runs?branch=$branch&event=push&per_page=1$filter",token)
                .getJSONArray("workflow_runs")
            check(rows.length() == 1) { "$name 검사 결과 없음" }
            return rows.getJSONObject(0).also { checkRun(it,name,sha) }
        }
        val build = run("build.yml")
        val sha = build.getString("head_sha")
        val encoded = json("contents/tools/offline-ai/version-code?ref=$sha",token).getString("content")
        val code = String(java.util.Base64.getMimeDecoder().decode(encoded),Charsets.UTF_8).trim().toInt()
        require(code in 23..2100000000)
        if (code <= BuildConfig.VERSION_CODE) return null
        val comparison = json("compare/$sha...$branch?per_page=1",token)
        require(comparison.getString("status") in setOf("ahead","identical"))
        for (name in listOf("unit-tests.yml","ai-native-check.yml","ai-model-smoke.yml")) run(name,sha)
        val id = build.getLong("id")
        val items = json("actions/runs/$id/artifacts",token).getJSONArray("artifacts")
        val artifact = (0 until items.length()).map { items.getJSONObject(it) }.single {
            it.getString("name") == "droiddeck-apk" && !it.getBoolean("expired")
        }
        val digest = artifact.getString("digest")
        require(digest.matches(Regex("sha256:[a-f0-9]{64}")))
        return Offer(sha,id,build.getLong("check_suite_id"),artifact.getLong("id"),code,
            artifact.getLong("size_in_bytes"),digest.substringAfter(':')).also {
            require(it.size in 1..limit && it.run > 0 && it.suite > 0 && it.artifact > 0)
        }
    }

    fun validate(info: JSONObject, o: Offer, hash: String, pin: String, installed: Int) {
        require(o.code > installed && o.code <= 2100000000 &&
            info.getLong("versionCode") == o.code.toLong() && info.getString("commit") == o.sha &&
            info.getString("run") == o.run.toString() && info.getString("signer") == pin &&
            info.getString("package") == "com.droiddeck.launcher.ai" &&
            info.getString("status") == "awaiting-local-signature" && info.getString("sha256") == hash)
    }

    private fun copy(input: InputStream, file: File, length: Long, progress: (Int) -> Unit) {
        require(length in 1..limit)
        file.outputStream().use { out ->
            val buf = ByteArray(65536)
            var total = 0L
            var shown = -1
            while (true) {
                AiGameGate.check()
                val n = input.read(buf)
                if (n < 0) break
                total += n
                require(total <= length)
                out.write(buf,0,n)
                val pct = (total * 100 / length).toInt()
                if (pct != shown) { progress(pct); shown = pct }
            }
            require(total == length)
            out.fd.sync()
        }
    }

    fun prepare(context: Context, offer: Offer, uri: Uri?, progress: (Int) -> Unit): Ready = AiGameGate.work {
        DeviceKey.requireOwner(context)
        val dir = File(context.cacheDir,"ai-local-update").apply { mkdirs() }
        check(dir.usableSpace > offer.size * 4 + 33554432) { "저장 공간 부족" }
        // Only abandoned transfer scratch files, never a ready or signed APK.
        dir.listFiles()?.filter { it.name.startsWith("transfer-") && (it.name.endsWith(".part") || it.name.endsWith(".part.apk")) }
            ?.forEach { it.delete() }
        val archive = File.createTempFile("transfer-", ".part",dir)
        try {
            val (file, hash) = TransferFile.stage(dir) { input ->
                if (uri != null) {
                    require(uri.scheme == "content")
                    requireNotNull(context.contentResolver.openInputStream(uri)).use { copy(it,archive,offer.size,progress) }
                } else {
                    PreviewDownload.read(
                        offer.artifact, offer.suite, GitHubPreviewLogin.token(context),
                        connect = { AiGameGate.track(it.openConnection() as HttpURLConnection) },
                        release = { AiGameGate.release(it) },
                        checkActive = { AiGameGate.check() },
                    ) { copy(it, archive, offer.size, progress) }
                }
                require(Hashes.sha256(archive) == offer.digest) { "GitHub ZIP 해시 불일치" }
                ZipFile(archive).use { zip ->
                    require(zip.size() in 2..32)
                    val apk = requireNotNull(zip.getEntry("app-release.apk"))
                    val meta = requireNotNull(zip.getEntry("build-info.json"))
                    require(meta.size in 1..16384L && apk.size in 1..limit)
                    val info = JSONObject(zip.getInputStream(meta).bufferedReader().use { it.readText() })
                    zip.getInputStream(apk).use { copy(it,input,apk.size) {} }
                    val hash = Hashes.sha256(input)
                    validate(info,offer,hash,BuildConfig.RELEASE_SIGNER,BuildConfig.VERSION_CODE)
                    SelfInstaller.validateLocal(context,input,offer.code,DeviceApk.CI)
                    DeviceApk.verify(input,DeviceApk.CI)
                    AiGameGate.check()
                    hash
                }
            }
            Ready(file,offer,hash)
        } finally { archive.delete() }
    }

    fun sign(context: Context, ready: Ready): Signed = AiGameGate.work {
        DeviceKey.requireOwner(context)
        require(Hashes.sha256(ready.input) == ready.hash)
        SelfInstaller.validateLocal(context,ready.input,ready.offer.code,DeviceApk.CI)
        DeviceApk.verify(ready.input,DeviceApk.CI)
        val output = File.createTempFile("signed-", ".apk",ready.input.parentFile)
        try {
            DeviceApk.sign(ready.input,output,DeviceKey.entry(),BuildConfig.RELEASE_SIGNER)
            SelfInstaller.validateLocal(context,output,ready.offer.code,BuildConfig.RELEASE_SIGNER)
            Signed(output,ready.offer.code,Hashes.sha256(output))
        } catch (e: Throwable) {
            output.delete()
            throw e
        }
    }
}
