package com.droiddeck.launcher.files

import java.util.Locale

internal data class ModelResourceSummary(
    val storageBytes: Long?,
    val availableRamBytes: Long?,
    val lowMemory: Boolean,
) {
    fun storageLabel(): String = "모델 저장공간 여유: ${format(storageBytes)}"
    fun ramLabel(): String = "현재 사용 가능 RAM: ${format(availableRamBytes)}" +
        if (lowMemory) " · Android 저메모리 상태" else ""

    companion object {
        fun format(bytes: Long?): String = if (bytes == null || bytes < 0) "확인 불가"
            else String.format(Locale.ROOT, "%.2f GB", bytes / 1_000_000_000.0)
    }
}
