package com.droiddeck.launcher.update

import android.app.Activity
import android.content.Context
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.security.keystore.KeyProperties
import android.security.keystore.KeyProtection
import com.droiddeck.launcher.BuildConfig
import com.droiddeck.launcher.files.AiGameGate
import java.security.KeyStore
import java.security.cert.X509Certificate

internal object DeviceKey {
    private const val alias = "droiddeck-ai-update-v1"
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    fun present() = Build.VERSION.SDK_INT >= 30 && store().containsAlias(alias)
    @Synchronized fun forget() = store().deleteEntry(alias)

    fun requireOwner(context: Context) {
        check(Build.VERSION.SDK_INT >= 30 && context.packageName == "com.droiddeck.launcher.ai" &&
            AppUpdates.installed().updatable) { "기존 개인 서명 설치본에서만 사용할 수 있습니다." }
    }

    @Synchronized fun register(context: Context, uri: Uri, password: CharArray) {
        var data: ByteArray? = null
        try {
            requireOwner(context)
            AiGameGate.check()
            require(uri.scheme == "content" && !present())
            val bytes = ByteArray(262145)
            data = bytes
            var n = 0
            requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                while (n < bytes.size) {
                    val count = input.read(bytes, n, bytes.size - n)
                    if (count <= 0) break
                    n += count
                }
            }
            require(n in 1..262144)
            val entry = DeviceApk.read(bytes.inputStream(0, n), password, BuildConfig.RELEASE_SIGNER)
            val spec = KeyProtection.Builder(KeyProperties.PURPOSE_SIGN)
                .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
                .setUserAuthenticationRequired(true)
                .setUserAuthenticationParameters(60, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
            if (entry.privateKey.algorithm == "RSA") spec.setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
            AiGameGate.check()
            val ks = store()
            ks.setEntry(alias, entry, spec.build())
            try {
                check(DeviceApk.pin(ks.getCertificate(alias) as X509Certificate) == BuildConfig.RELEASE_SIGNER)
            } catch (e: Exception) {
                ks.deleteEntry(alias)
                throw e
            }
        } finally {
            data?.fill(0)
            password.fill('\u0000')
        }
    }

    fun entry(): KeyStore.PrivateKeyEntry = store().getEntry(alias, null) as KeyStore.PrivateKeyEntry

    fun authenticate(activity: Activity, signal: CancellationSignal, done: (Boolean) -> Unit) {
        requireOwner(activity)
        BiometricPrompt.Builder(activity)
            .setTitle("DroidDeck AI 업데이트 서명")
            .setSubtitle("검증한 Preview에 이 기기의 개인 서명을 적용합니다.")
            .setAllowedAuthenticators(Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL)
            .build().authenticate(signal, activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = done(true)
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = done(false)
            })
    }
}
