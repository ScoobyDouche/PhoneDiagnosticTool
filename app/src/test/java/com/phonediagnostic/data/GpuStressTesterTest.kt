package com.phonediagnostic.data

import org.junit.Assert.assertEquals
import org.junit.Test

class GpuStressTesterTest {
    @Test
    fun summarisesPeakEndAndSustained() {
        val fps = listOf(60f, 60f, 60f, 60f, 60f, 50f, 40f, 30f, 30f, 30f, 30f, 30f)
        val (peak, end, pct) = GpuStressTester.summarise(fps)
        assertEquals(60f, peak, 0.01f)
        assertEquals(30f, end, 0.01f)
        assertEquals(50, pct)
        assertEquals(Triple(0f, 0f, 0), GpuStressTester.summarise(emptyList()))
    }
}
