package com.droiddeck.launcher.files

/** Keep the original per-game limit across an uninterrupted series of approved changes. */
internal object FpsLimitHistory {
    private val selectable = setOf(0, 30, 40, 45, 60, 90, 120)
    fun label(limit: Int): String = if (limit == 0) "제한 없음" else "$limit FPS"
    fun canChoose(current: Int, next: Int): Boolean = next != current && next in selectable
    fun restoreTarget(current: Int, original: Int, lastApplied: Int): Int? =
        original.takeIf { lastApplied == current && it in 0..500 && it != current }

    fun nextOriginal(current: Int, next: Int, original: Int, lastApplied: Int, restoring: Boolean): Int? {
        if (restoring) return null
        val baseline = restoreTarget(current, original, lastApplied) ?: current
        return baseline.takeUnless { it == next }
    }
}
