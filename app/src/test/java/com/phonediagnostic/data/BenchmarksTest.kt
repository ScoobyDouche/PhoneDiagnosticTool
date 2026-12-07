package com.phonediagnostic.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BenchmarksTest {

    @Test
    fun cpuUnitIsDeterministic() {
        val a = CpuBenchmark.unit(42, IntArray(4096))
        val b = CpuBenchmark.unit(42, IntArray(4096))
        assertEquals(a, b)
    }

    @Test
    fun chargingSummary() {
        val samples = listOf(
            ChargingTester.Sample(2000, 5000), // 10 W
            ChargingTester.Sample(-3000, 5000), // sign ignored: 15 W
            ChargingTester.Sample(0, 5000)      // ignored
        )
        val r = ChargingTester.summarise(samples, stoppedCharging = false)!!
        assertEquals(12.5, r.avgWatts, 1e-9)
        assertEquals(10.0, r.minWatts, 1e-9)
        assertEquals(15.0, r.maxWatts, 1e-9)
        assertEquals(0.4, r.variation, 1e-9)
        assertNull(ChargingTester.summarise(emptyList(), false))
    }
}
