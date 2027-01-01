package com.revanss.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoTranslationRateTest {
    @Test
    fun passRateIsApprovedOverAttempted() {
        assertEquals(31.0 / 34.0, passRate(31, 34), 1e-9)
    }

    @Test
    fun passRateIsZeroWhenNothingWasAttempted() {
        assertEquals(0.0, passRate(0, 0), 0.0)
    }

    @Test
    fun thresholdComparisonUsesTheRate() {
        assertFalse(passRate(8, 10) < AutoTranslation.PASS_THRESHOLD)
        assertTrue(passRate(7, 10) < AutoTranslation.PASS_THRESHOLD)
    }
}
