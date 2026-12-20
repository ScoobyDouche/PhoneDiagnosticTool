package com.phonediagnostic.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CheckupStoreTest {
    @Test
    fun roundTrips() {
        val r = CheckupResults().with(CheckupTest.TOUCH, CheckStatus.PASS).with(CheckupTest.SPEAKER, CheckStatus.FAIL)
        val back = CheckupStore.fromJson(CheckupStore.toJson(r, 7.4f))!!
        assertEquals(r, back.results)
        assertEquals(7.4f, back.drainPerHour!!, 0.001f)
    }

    @Test
    fun skipsUnknownNamesAndGarbage() {
        val back = CheckupStore.fromJson("""{"statuses":{"TOUCH":"PASS","LASER":"PASS","WIFI":"MAYBE"}}""")!!
        assertEquals(mapOf(CheckupTest.TOUCH to CheckStatus.PASS), back.results.statuses)
        assertNull(back.drainPerHour)
        assertNull(CheckupStore.fromJson("nope"))
        assertNull(CheckupStore.fromJson(null))
    }
}
