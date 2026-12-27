package com.droiddeck.launcher.session

import android.graphics.Bitmap
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import coil.memory.MemoryCache
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SessionMemoryGuardTest {
    private fun reading(mib: Long) = requireNotNull(MemoryReadout.parseMeminfo(
        "MemTotal: 8388608 kB\nMemAvailable: ${mib * 1024} kB\nSwapTotal: 12581888 kB\nSwapFree: 5786624 kB\n"
    ))

    @Test fun currentPressureClearsExistingArtworkOnceWithoutRecyclingVisibleBitmaps() {
        val cache = MemoryCache.Builder(RuntimeEnvironment.getApplication()).maxSizeBytes(1024 * 1024).build()
        val image = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        val key = MemoryCache.Key("synthetic")
        cache[key] = MemoryCache.Value(image)
        val bytes = cache.size
        assertTrue(bytes > 0)
        SessionArtwork.observe(cache)
        val warnings = mutableListOf<Pair<Long, Int?>>()
        val guard = SessionMemoryGuard({ true }) { available, cached -> warnings.add(available to cached) }
        guard.sample(null)
        guard.sample(reading(9000))
        guard.sample(reading(1024))
        assertEquals(bytes, cache.size)
        assertTrue(warnings.isEmpty())
        guard.sample(reading(661))
        assertEquals(0, cache.size)
        assertNull(cache[key])
        assertFalse(image.isRecycled)
        cache[key] = MemoryCache.Value(image)
        guard.sample(reading(512))
        assertEquals(bytes, cache.size)
        assertEquals(listOf(661L to bytes), warnings)
    }

    @Test fun monitorReportsPressureAfterHealthyLaunch() {
        val warnings = ArrayBlockingQueue<Long>(1)
        val guard = SessionMemoryGuard({ true }, { 0 }) { available, _ -> warnings.offer(available) }
        guard.sample(reading(2048))
        assertTrue(warnings.isEmpty())
        try {
            MemoryLog.start(guard::sample, read = { reading(661) })
            assertEquals(661L, warnings.poll(5, TimeUnit.SECONDS))
        } finally {
            MemoryLog.stop()
        }
    }

    @Test fun inactiveSessionAndLateCallbackCannotWarnNextSession() {
        var active = false
        var calls = 0
        val guard = SessionMemoryGuard({ active }, { calls++; active = false; 0 }) { _, _ -> fail() }
        guard.sample(reading(500))
        assertEquals(0, calls)
        active = true
        guard.sample(reading(500))
        assertEquals(1, calls)
    }

    @Test fun cacheFailureDoesNotBlockLaunchOrClaimReleasedMemory() {
        var warning = false
        SessionMemoryGuard({ true }, { error("cache unavailable") }) { available, cached ->
            assertNull(cached)
            assertEquals(661L, available)
            warning = true
        }.sample(reading(661))
        assertTrue(warning)
    }
}
