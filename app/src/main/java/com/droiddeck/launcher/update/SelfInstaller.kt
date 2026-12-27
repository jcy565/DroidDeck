package com.droiddeck.launcher.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.droiddeck.launcher.BuildConfig
import com.droiddeck.launcher.R
import com.droiddeck.launcher.files.AiGameGate
import com.droiddeck.launcher.session.SessionState
import com.droiddeck.launcher.core.FileUtils
import com.droiddeck.launcher.core.Hashes
import java.io.File
import java.io.IOException
import java.security.MessageDigest

object SelfInstaller {
    const val ACTION_STATUS = "com.droiddeck.launcher.update.INSTALL_STATUS"

    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    fun permissionIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))

    fun download(context: Context, apk: AppUpdates.Apk, progress: (Int) -> Unit): File =
        download(context, apk, progress, ::validateDownloaded)

    @Synchronized
    internal fun download(
        context: Context,
        apk: AppUpdates.Apk,
        progress: (Int) -> Unit,
        validate: (Context, File, AppUpdates.Apk) -> Unit,
    ): File = AiGameGate.work { fetch(context, apk, progress, validate) }

    private fun fetch(context: Context, apk: AppUpdates.Apk, progress: (Int) -> Unit,
                      validate: (Context, File, AppUpdates.Apk) -> Unit): File {
        if (!AppUpdates.validAsset(apk.name, apk.url) ||
            !AppUpdates.validSigner(BuildConfig.RELEASE_SIGNER, listOf(apk.signerSha256)) ||
            apk.packageName != context.packageName || apk.size <= 0 ||
            !Regex("^[0-9a-fA-F]{64}$").matches(apk.sha256) ||
            apk.versionCode <= BuildConfig.VERSION_CODE || apk.size > 536870912L) {
            throw IOException(context.getString(R.string.selfinst_metadata_signer))
        }
        val dir = File(context.cacheDir, "updates")
        dir.listFiles()?.filter { it.name.startsWith("transfer-") && it.name.endsWith(".part.apk") }
            ?.forEach { it.delete() }
        dir.mkdirs()
        val ready = File(dir, apk.name)
        if (cachedDownloadValid(context, ready, apk, validate)) {
            AiGameGate.check()
            pruneOldReleaseCache(dir, apk.name)
            progress(100)
            return ready
        }
        check(dir.usableSpace > apk.size + 16777216L) { "저장 공간 부족" }
        val target = File.createTempFile("transfer-", ".part.apk", dir)
        try {
            val connection = AiRelease.open(apk.url)
            try {
                if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
                connection.inputStream.use { input ->
                    target.outputStream().use { output ->
                        var size = 0L
                        val buf = ByteArray(65536)
                        while (true) {
                            AiGameGate.check()
                            val n = input.read(buf)
                            if (n < 0) break
                            size += n
                            require(size <= apk.size) { "APK 크기 초과" }
                            output.write(buf, 0, n)
                            progress((100 * size / apk.size).toInt())
                        }
                        output.fd.sync()
                    }
                }
            } finally {
                connection.disconnect()
                AiGameGate.release(connection)
            }
            if (apk.size > 0 && target.length() != apk.size) {
                throw IOException(context.getString(R.string.selfinst_size_mismatch))
            }
            if (!apk.sha256.equals(Hashes.sha256(target), ignoreCase = true)) {
                throw IOException(context.getString(R.string.selfinst_checksum_mismatch))
            }
            validate(context, target, apk)
            AiGameGate.check()
            // Only replace this exact validated, pinned release cache entry, after the new bytes pass all checks.
            java.nio.file.Files.move(target.toPath(), ready.toPath(),
                java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            pruneOldReleaseCache(dir, apk.name)
            return ready
        } catch (e: Exception) {
            FileUtils.delete(target)
            throw e
        }
    }

    private fun pruneOldReleaseCache(dir: File, current: String) {
        val releaseCache = Regex("^DroidDeck-AI-[0-9a-f]{40}\\.apk(?:\\.resume\\.properties)?$")
        dir.listFiles()?.filter { it.isFile && releaseCache.matches(it.name) &&
            it.name != current && it.name != "$current.resume.properties" }?.forEach { it.delete() }
    }

    private fun cachedDownloadValid(
        context: Context,
        target: File,
        apk: AppUpdates.Apk,
        validate: (Context, File, AppUpdates.Apk) -> Unit,
    ): Boolean {
        if (!target.isFile || apk.sha256.isBlank()) return false
        if (apk.size > 0 && target.length() != apk.size) return false
        val actual = runCatching { Hashes.sha256(target) }
            .onFailure { FileUtils.delete(target) }
            .getOrNull() ?: return false
        if (!apk.sha256.equals(actual, ignoreCase = true)) return false
        return runCatching { validate(context, target, apk) }
            .onFailure { FileUtils.delete(target) }
            .isSuccess
    }

    private fun validateDownloaded(context: Context, file: File, apk: AppUpdates.Apk) {
        if (apk.packageName != context.packageName) {
            throw IOException(context.getString(R.string.selfinst_wrong_package, apk.packageName, context.packageName))
        }
        if (!apk.signerSha256.equals(BuildConfig.RELEASE_SIGNER, ignoreCase = true)) {
            throw IOException(context.getString(R.string.selfinst_metadata_signer))
        }
        validateLocal(context,file,apk.versionCode,BuildConfig.RELEASE_SIGNER)
    }

    internal fun validateLocal(context: Context, file: File, version: Int, pin: String) {
        @Suppress("DEPRECATION")
        val flags = if (Build.VERSION.SDK_INT >= 28) {
            PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val info = context.packageManager.getPackageArchiveInfo(file.absolutePath, flags)
            ?: throw IOException(context.getString(R.string.selfinst_unreadable))
        if (info.packageName != context.packageName) {
            throw IOException(context.getString(R.string.selfinst_apk_wrong_package, info.packageName, context.packageName))
        }
        @Suppress("DEPRECATION")
        val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        if (code != version.toLong()) {
            throw IOException(context.getString(R.string.selfinst_version_mismatch, code, version))
        }
        if (code <= BuildConfig.VERSION_CODE.toLong()) {
            throw IOException(context.getString(R.string.selfinst_downgrade, code, BuildConfig.VERSION_CODE))
        }

        val digests = archiveSignerDigests(info)
        if (digests.isEmpty()) throw IOException(context.getString(R.string.selfinst_no_signing))
        if (!AppUpdates.validSigner(pin, digests)) {
            throw IOException(context.getString(R.string.selfinst_wrong_signer))
        }
    }

    @Suppress("DEPRECATION")
    internal fun archiveSignerDigests(info: android.content.pm.PackageInfo): List<String> {
        val certs = (if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else null) ?: info.signatures
        return certs.orEmpty().map { cert ->
            MessageDigest.getInstance("SHA-256").digest(cert.toByteArray()).joinToString("") { "%02x".format(it) }
        }
    }

    fun install(context: Context, apk: File, packageName: String = context.packageName, action: String = ACTION_STATUS,
                onSession: (Int) -> Unit = {}) =
        installChecked(context,apk,packageName,action,null,onSession)

    internal fun installSigned(context: Context, signed: PreviewSource.Signed, onSession: (Int) -> Unit) =
        installChecked(context,signed.file,context.packageName,ACTION_STATUS,signed,onSession)

    private fun installChecked(context: Context, apk: File, packageName: String, action: String,
                               signed: PreviewSource.Signed?, onSession: (Int) -> Unit) {
        val self = packageName == context.packageName
        val expected = if (signed != null) {
            require(self && signed.file == apk)
            DeviceKey.requireOwner(context)
            validateLocal(context,apk,signed.code,BuildConfig.RELEASE_SIGNER)
            DeviceApk.verify(apk,BuildConfig.RELEASE_SIGNER)
            signed.digest
        } else if (self) {
            val catalog = requireNotNull(AppUpdates.cached(context))
            val metadata = requireNotNull((catalog.stable ?: catalog.preview)?.apk)
            require(metadata.name == apk.name && metadata.size == apk.length())
            validateDownloaded(context, apk, metadata)
            metadata.sha256
        } else null
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(if (self) PackageInstaller.SessionParams.USER_ACTION_REQUIRED else PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            // A session that fails before commit is abandoned, so a retry doesn't leave a staged install behind.
            try {
                apk.inputStream().use { input ->
                    session.openWrite("base.apk", 0, apk.length()).use { out ->
                        val digest = MessageDigest.getInstance("SHA-256")
                        java.security.DigestInputStream(input, digest).copyTo(out, 1 shl 16)
                        if (self) require(expected == digest.digest().joinToString("") { "%02x".format(it) })
                        session.fsync(out)
                    }
                }
            } catch (e: Exception) {
                runCatching { session.abandon() }
                throw e
            }
            val status = Intent(action).setPackage(context.packageName)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            try {
                synchronized(SessionState.startLock) {
                    if (self) check(!SessionState.running && !SessionState.savingSnapshot) { "게임을 먼저 종료하세요." }
                    onSession(id)
                    session.commit(PendingIntent.getBroadcast(context, id, status, flags).intentSender)
                }
            } catch (e: Exception) {
                runCatching { session.abandon() }
                throw e
            }
        }
    }

    fun safeConfirmIntent(context: Context, confirm: Intent): Intent? {
        val target = confirm.resolveActivity(context.packageManager) ?: return null
        val info = runCatching { context.packageManager.getApplicationInfo(target.packageName, 0) }.getOrNull() ?: return null
        if (info.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM == 0) return null
        return Intent(confirm).setComponent(target).apply {
            flags = flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION).inv()
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun describeFailure(context: Context, status: Int, message: String?): String = when {
        message?.contains("VERSION_DOWNGRADE") == true -> context.getString(R.string.upd_fail_downgrade)
        status == PackageInstaller.STATUS_FAILURE_CONFLICT || message?.contains("UPDATE_INCOMPATIBLE") == true ->
            context.getString(R.string.upd_fail_signature)
        status == PackageInstaller.STATUS_FAILURE_STORAGE -> context.getString(R.string.upd_fail_storage)
        status == PackageInstaller.STATUS_FAILURE_ABORTED -> context.getString(R.string.upd_fail_aborted)
        else -> message?.let { context.getString(R.string.upd_fail_with_message, it) } ?: context.getString(R.string.upd_fail_generic)
    }
}
