package com.droiddeck.launcher.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class ModelResourceSummaryTest {
    @Test fun storageAndRamAreSeparateEvenWhenBothAreMeasuredInGigabytes() {
        val info = ModelResourceSummary(6_000_000_000, 1_200_000_000, true)
        assertEquals("모델 저장공간 여유: 6.00 GB", info.storageLabel())
        assertEquals("현재 사용 가능 RAM: 1.20 GB · Android 저메모리 상태", info.ramLabel())
    }

    @Test fun missingMeasurementsAreNotReportedAsZero() {
        val info = ModelResourceSummary(null, null, false)
        assertEquals("모델 저장공간 여유: 확인 불가", info.storageLabel())
        assertEquals("현재 사용 가능 RAM: 확인 불가", info.ramLabel())
        assertEquals("0.00 GB", ModelResourceSummary.format(0))
        assertEquals("확인 불가", ModelResourceSummary.format(-1))
    }

    @Test fun deviceTotalAndSystemPressureAreReportedWithoutGuessingReadiness() {
        val low = ModelResourceSummary(6_000_000_000, 700_000_000, true, 7_500_000_000)
        assertEquals("Android가 인식한 전체 RAM: 7.50 GB", low.totalRamLabel())
        assertEquals(true, low.lowMemoryAdvice()?.contains("경량 모델"))
        val ordinary = low.copy(lowMemory = false)
        assertEquals(null, ordinary.lowMemoryAdvice())
        assertEquals(null, ordinary.copy(totalRamBytes = 0).totalRamLabel())
        assertEquals(null, ordinary.copy(totalRamBytes = null).totalRamLabel())
    }
    @Test fun actualRamComparisonDoesNotInventReadinessOrReservedSpace() {
        val info = ModelResourceSummary(null, 2_200_000_000, false, 7_000_000_000, 800_000_000)
        assertEquals("Android 저메모리 판단 기준: 0.80 GB · 예약 RAM은 아니에요.", info.lowMemoryThresholdLabel())
        val comparison = requireNotNull(info.measuredRamComparison(3_000_000_000))
        assertTrue(comparison.contains("0.80 GB"))
        assertTrue(comparison.contains("실제 필요 RAM은 작업에 따라 달라요"))
        assertNull(info.measuredRamComparison(2_000_000_000))
        assertNull(info.measuredRamComparison(0))
        assertNull(info.copy(availableRamBytes = null).measuredRamComparison(3_000_000_000))
        assertNull(info.copy(availableRamBytes = -1).measuredRamComparison(3_000_000_000))
        assertNull(info.copy(lowMemoryThresholdBytes = null).lowMemoryThresholdLabel())
        assertNull(info.copy(lowMemoryThresholdBytes = 0).lowMemoryThresholdLabel())
    }
}
