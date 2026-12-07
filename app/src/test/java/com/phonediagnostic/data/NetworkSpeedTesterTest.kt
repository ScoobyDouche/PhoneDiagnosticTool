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

    @Test
    fun serverMustBeHttpsWithoutQuery() {
        assertEquals(NetworkSpeedTester.DEFAULT_SERVER, NetworkSpeedTester.normaliseServer("  "))
        assertEquals("https://speed.example.org", NetworkSpeedTester.normaliseServer("https://speed.example.org/"))
        assertEquals("https://10.0.0.2:8443/st", NetworkSpeedTester.normaliseServer("https://10.0.0.2:8443/st"))
        assertNull(NetworkSpeedTester.normaliseServer("http://speed.example.org"))
        assertNull(NetworkSpeedTester.normaliseServer("https://speed.example.org/?x=1"))
        assertNull(NetworkSpeedTester.normaliseServer("https://user@speed.example.org"))
        assertNull(NetworkSpeedTester.normaliseServer("not a url"))
    }

    @Test
    fun bufferbloatGrades() {
        assertEquals('A', NetworkSpeedTester.grade(2))
        assertEquals('B', NetworkSpeedTester.grade(20))
        assertEquals('C', NetworkSpeedTester.grade(45))
        assertEquals('D', NetworkSpeedTester.grade(150))
        assertEquals('F', NetworkSpeedTester.grade(400))
    }

    @Test
    fun bufferbloatIsLoadedMinusIdle() {
        val r = NetworkSpeedResult(100.0, 20.0, 50.0, false, "x", idleLatencyMs = 15, loadedLatencyMs = 75)
        assertEquals(60L, r.bufferbloatMs)
        assertEquals('D', r.bufferbloatGrade)
        assertEquals(3L, NetworkSpeedTester.median(listOf(9, 1, 3)))
        assertNull(NetworkSpeedTester.median(emptyList()))
    }
}
