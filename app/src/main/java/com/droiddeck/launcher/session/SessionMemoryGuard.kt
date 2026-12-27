package com.droiddeck.launcher.session

import coil.memory.MemoryCache
import java.lang.ref.WeakReference

internal object SessionArtwork {
    @Volatile private var cache = WeakReference<MemoryCache>(null)

    // A shortcut launch must not initialize an image loader just to trim it.
    fun observe(value: MemoryCache?) {
        if (value != null && cache.get() !== value) cache = WeakReference(value)
    }

    fun trim(): Int {
        val current = cache.get() ?: return 0
        val bytes = current.size
        if (bytes > 0) current.clear()
        return bytes
    }
}

internal class SessionMemoryGuard(
    private val active: () -> Boolean,
    private val trim: () -> Int = SessionArtwork::trim,
    private val notify: (availableMiB: Long, cachedBytes: Int?) -> Unit,
) {
    private var handled = false

    // A caution threshold for MemAvailable, not an Android kill threshold.
    @Synchronized fun sample(device: MemoryReadout.Device?) {
        if (handled || device == null || device.totalKb <= 0 || device.availableKb !in 0..device.totalKb ||
            device.availableKb >= 1024L * 1024 || !active()) return
        handled = true
        val cached = runCatching(trim).getOrNull()
        if (active()) notify(device.availableKb / 1024, cached)
    }
}
