package com.droiddeck.launcher.files

import org.junit.Assert.*
import org.junit.Test

class ModelQualityGateTest {
    private fun m(quality: Int = 3, rss: Long = 4_000_000_000L, time: Long = 100_000L) =
        ModelQualityGate.Measurement(quality, rss, time)

    @Test fun onlyMeasurableImprovementWins() {
        assertTrue(ModelQualityGate.compare(m(2), m()).accepted)
        assertTrue(ModelQualityGate.compare(m(), m(rss = 3_500_000_000L)).accepted)
        assertTrue(ModelQualityGate.compare(m(), m(time = 80_000L)).accepted)
        assertFalse(ModelQualityGate.compare(m(), m()).accepted)
    }

    @Test fun rejectsBadQualityOrResourceRegression() {
        assertFalse(ModelQualityGate.compare(m(), m(2, time = 10_000L)).accepted)
        assertFalse(ModelQualityGate.compare(m(2), m(rss = 5_000_000_000L)).accepted)
        assertFalse(ModelQualityGate.compare(m(2), m(time = 130_000L)).accepted)
        assertTrue(runCatching { m(rss = 6_000_000_000L) }.isFailure)
    }

    @Test fun exactToolSchemaAndIdRequired() {
        assertTrue(ModelQualityGate.toolMatches("""{"tool":"read_text","id":2}""", 2))
        assertFalse(ModelQualityGate.toolMatches("""{"tool":"read_text","id":1}""", 2))
        assertFalse(ModelQualityGate.toolMatches("""{"tool":"shell","id":2}""", 2))
        assertFalse(ModelQualityGate.toolMatches("""{"tool":"read_text","id":2,"path":"../x"}""", 2))
    }
}
