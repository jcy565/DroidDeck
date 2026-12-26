package com.droiddeck.launcher.files

import java.util.Locale

internal data class ModelResourceSummary(
    val storageBytes: Long?,
    val availableRamBytes: Long?,
    val lowMemory: Boolean,
    val totalRamBytes: Long? = null,
    val lowMemoryThresholdBytes: Long? = null,
) {
    fun storageLabel(): String = "모델 저장공간 여유: ${format(storageBytes)}"
    fun ramLabel(): String = "현재 사용 가능 RAM: ${format(availableRamBytes)}" +
        if (lowMemory) " · Android 저메모리 상태" else ""

    fun totalRamLabel(): String? = totalRamBytes?.takeIf { it > 0 }
        ?.let { "Android가 인식한 전체 RAM: ${format(it)}" }

    fun lowMemoryThresholdLabel(): String? = lowMemoryThresholdBytes?.takeIf { it > 0 }
        ?.let { "Android 저메모리 판단 기준: ${format(it)} · 예약 RAM은 아니에요." }

    // Compare two actual measurements, but do not claim an exact required allocation or readiness.
    fun measuredRamComparison(peakRssBytes: Long): String? {
        val available = availableRamBytes?.takeIf { it >= 0 } ?: return null
        if (peakRssBytes <= 0 || available >= peakRssBytes) return null
        return "현재 여유 RAM이 이전 AI 최대 관측치보다 ${format(peakRssBytes - available)} 적어요. " +
            "다른 무거운 앱을 닫고 다시 확인하거나 경량 모델을 선택하세요. 실제 필요 RAM은 작업에 따라 달라요."
    }

    fun lowMemoryAdvice(): String? = if (lowMemory)
        "다른 무거운 앱을 닫고 RAM을 새로 확인해 보세요. 계속 부족하면 경량 모델로 기기 검증을 시도해 보세요."
        else null

    companion object {
        fun format(bytes: Long?): String = if (bytes == null || bytes < 0) "확인 불가"
            else String.format(Locale.ROOT, "%.2f GB", bytes / 1_000_000_000.0)
    }
}
