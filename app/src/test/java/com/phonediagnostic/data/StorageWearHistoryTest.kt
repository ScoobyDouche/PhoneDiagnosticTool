package com.phonediagnostic.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class StorageWearHistoryTest {
    @Test
    fun appendsOnlyOnChange() {
        val a = StorageWearHistory.Entry(1, "0–10% used", "Normal")
        val list = StorageWearHistory.withReading(emptyList(), a)
        assertEquals(1, list.size)
        assertSame(list, StorageWearHistory.withReading(list, a.copy(timestampMs = 2)))
        assertEquals(2, StorageWearHistory.withReading(list, a.copy(timestampMs = 3, lifeUsed = "10–20% used")).size)
    }

    @Test
    fun roundTrip() {
        val e = StorageWearHistory.Entry(5, "10–20% used", null)
        assertEquals(e, StorageWearHistory.decode(StorageWearHistory.encode(e)))
    }
}
