package com.droiddeck.launcher.files

import java.util.Locale

internal data class ModelResourceSummary(
    val storageBytes: Long?,
    val availableRamBytes: Long?,
    val lowMemory: Boolean,
    val totalRamBytes: Long? = null,
) {
    fun storageLabel(): String = "모델 저장공간 여유: ${format(storageBytes)}"
    fun ramLabel(): String = "현재 사용 가능 RAM: ${format(availableRamBytes)}" +
        if (lowMemory) " · Android 저메모리 상태" else ""

    fun totalRamLabel(): String? = totalRamBytes?.takeIf { it > 0 }
        ?.let { "Android가 인식한 전체 RAM: ${format(it)}" }

    fun lowMemoryAdvice(): String? = if (lowMemory)
        "다른 무거운 앱을 닫고 RAM을 새로 확인해 보세요. 계속 부족하면 경량 모델로 기기 검증을 시도해 보세요."
        else null

    companion object {
        fun format(bytes: Long?): String = if (bytes == null || bytes < 0) "확인 불가"
            else String.format(Locale.ROOT, "%.2f GB", bytes / 1_000_000_000.0)
    }
}
