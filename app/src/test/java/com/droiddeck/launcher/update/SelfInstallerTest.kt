package com.droiddeck.launcher.update

import androidx.test.core.app.ApplicationProvider
import com.droiddeck.launcher.BuildConfig
import com.droiddeck.launcher.core.Hashes
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SelfInstallerTest {
    @Test
    fun cachedValidApkIsReusedAndOldFilesArePruned() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val payload = "verified-apk-bytes".toByteArray()
        val sha = "a".repeat(40)
        val name = "DroidDeck-AI-$sha.apk"
        val cached = File(dir, name).apply { writeBytes(payload) }
        val resumeMarker = File(dir, "$name.resume.properties").apply { writeText("etag=abc\n") }
        val stale = File(dir, "DroidDeck-AI-${"b".repeat(40)}.apk").apply { writeText("old") }
        val apk = AppUpdates.Apk(
            name = cached.name,
            url = "https://github.com/jcy565/DroidDeck/releases/download/ai-$sha/$name",
            size = payload.size.toLong(),
            sha256 = Hashes.sha256(cached),
            packageName = context.packageName,
            versionCode = BuildConfig.VERSION_CODE + 1,
            signerSha256 = BuildConfig.RELEASE_SIGNER,
        )
        val unrelated = File(dir, "unrelated-cache.dat").apply { writeText("preserve") }
        val reported = ArrayList<Int>()
        var validated = false

        val result = SelfInstaller.download(context, apk, reported::add) { _, file, _ ->
            validated = (file == cached)
        }

        assertEquals(cached, result)
        assertTrue(validated)
        assertEquals(listOf(100), reported)
        assertFalse(stale.exists())
        assertTrue(resumeMarker.exists())
        assertTrue(unrelated.exists())
        assertThrows(java.io.IOException::class.java) {
            SelfInstaller.download(context, AppUpdates.Apk(
                apk.name, apk.url, apk.size, apk.sha256, apk.packageName, apk.versionCode, "0".repeat(64),
            ), {}) { _, _, _ ->
                error("invalid metadata must not reach cached APK validation")
            }
        }
        assertTrue(cached.exists())
    }
}
