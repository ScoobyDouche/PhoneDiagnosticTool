package com.phonediagnostic.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkSpeedTesterTest {

    @Test
    fun mbpsConvertsBytesAndNanos() {
        // 12.5 MB in one second is 100 Mbit/s.
        assertEquals(100.0, NetworkSpeedTester.mbps(12_500_000, 1_000_000_000)!!, 1e-9)
    }

    @Test
    fun mbpsIsNullWithoutData() {
        assertNull(NetworkSpeedTester.mbps(0, 1_000_000_000))
        assertNull(NetworkSpeedTester.mbps(1000, 0))
    }

    @Test
    fun meteredBudgetIsSmaller() {
        val (md, mu) = NetworkSpeedTester.budgetsMb(metered = true)
        val (ud, uu) = NetworkSpeedTester.budgetsMb(metered = false)
        assertTrue(md < ud && mu < uu)
    }
}
