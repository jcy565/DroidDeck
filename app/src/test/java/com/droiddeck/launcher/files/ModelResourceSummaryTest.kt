package com.droiddeck.launcher.files

import org.junit.Assert.assertEquals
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
}
