package com.phonediagnostic.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckupResultsTest {

    @Test
    fun countsAndStatus() {
        val r = CheckupResults()
            .with(CheckupTest.TOUCH, CheckStatus.PASS)
            .with(CheckupTest.LIGHT, CheckStatus.FAIL)
            .with(CheckupTest.HEADPHONES, CheckStatus.SKIPPED)
        assertEquals(1, r.passed)
        assertEquals(1, r.failed)
        assertEquals(2, r.run)
        assertEquals(CheckStatus.NOT_RUN, r.status(CheckupTest.BUTTONS))
        assertFalse(r.isEmpty)
        assertTrue(CheckupResults().isEmpty)
    }

    @Test
    fun lightNeedsARealChange() {
        assertFalse(CheckupResults.lightPasses(100f, 104f))
        assertFalse(CheckupResults.lightPasses(300f, 400f))
        assertTrue(CheckupResults.lightPasses(2f, 250f))
        assertTrue(CheckupResults.lightPasses(0f, 12f))
    }

    @Test
    fun motionNeedsTwoAxesTurned() {
        assertFalse(CheckupResults.motionPasses(floatArrayOf(1f, 2f, 0.5f)))
        assertFalse(CheckupResults.motionPasses(floatArrayOf(15f, 2f, 0.5f)))
        assertTrue(CheckupResults.motionPasses(floatArrayOf(15f, 13f, 0.5f)))
    }

    @Test
    fun drainUsesChargeCounterWhenAvailable() {
        // 4000 mAh battery at 80 %: counter 3,200,000 µAh. 40 mAh used in 10 min = 1 % in 10 min = 6 %/h.
        val rate = CheckupResults.drainPerHour(80, 79, 3_200_000L, 3_160_000L, 600_000L)!!
        org.junit.Assert.assertEquals(6f, rate, 0.01f)
    }

    @Test
    fun drainFallsBackToLevelAndRejectsNonsense() {
        org.junit.Assert.assertEquals(12f, CheckupResults.drainPerHour(80, 78, null, null, 600_000L)!!, 0.01f)
        org.junit.Assert.assertNull(CheckupResults.drainPerHour(80, 78, null, null, 30_000L))   // too short
        org.junit.Assert.assertNull(CheckupResults.drainPerHour(80, 82, null, null, 600_000L))  // charged meanwhile
        org.junit.Assert.assertNull(CheckupResults.drainPerHour(0, 0, null, null, 600_000L))
    }
}
