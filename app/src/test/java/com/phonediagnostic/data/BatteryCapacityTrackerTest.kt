package com.phonediagnostic.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BatteryCapacityTrackerTest {

    @Test
    fun estimatesFromChargeDelta() {
        // 30% -> 80% took 2000 mAh, so 100% is 4000 mAh.
        assertEquals(4000, BatteryCapacityTracker.estimateFullMah(30, 1_000_000L, 80, 3_000_000L))
    }

    @Test
    fun counterOffsetCancels() {
        assertEquals(
            BatteryCapacityTracker.estimateFullMah(30, 0L, 80, 2_000_000L),
            BatteryCapacityTracker.estimateFullMah(30, 9_000_000L, 80, 11_000_000L)
        )
    }

    @Test
    fun rejectsNarrowSpansAndNonsense() {
        assertNull(BatteryCapacityTracker.estimateFullMah(50, 0L, 60, 400_000L))
        assertNull(BatteryCapacityTracker.estimateFullMah(30, 3_000_000L, 80, 1_000_000L))
        // mAh-scaled counter (vendor quirk) gives an implausible 4 mAh battery.
        assertNull(BatteryCapacityTracker.estimateFullMah(30, 1000L, 80, 3000L))
    }

    @Test
    fun historyKeepsWidestMeasurementPerCharge() {
        var h = emptyList<MeasuredCapacity>()
        h = BatteryCapacityTracker.upsert(h, MeasuredCapacity(4000, 20, 100L))
        h = BatteryCapacityTracker.upsert(h, MeasuredCapacity(3950, 45, 100L)) // same charge, wider
        h = BatteryCapacityTracker.upsert(h, MeasuredCapacity(3900, 25, 100L)) // same charge, narrower
        h = BatteryCapacityTracker.upsert(h, MeasuredCapacity(3800, 30, 50L))  // earlier charge
        assertEquals(listOf(3800, 3950), h.map { it.fullMah })
    }

    @Test
    fun historyIsCappedAndRoundTrips() {
        var h = emptyList<MeasuredCapacity>()
        for (i in 0 until BatteryCapacityTracker.MAX_HISTORY + 5) {
            h = BatteryCapacityTracker.upsert(h, MeasuredCapacity(4000 - i, 30, i.toLong()))
        }
        assertEquals(BatteryCapacityTracker.MAX_HISTORY, h.size)
        assertEquals(5L, h.first().measuredAtMs)
        assertEquals(h, BatteryCapacityTracker.decode(BatteryCapacityTracker.encode(h)))
        assertEquals(emptyList<MeasuredCapacity>(), BatteryCapacityTracker.decode("garbage"))
    }
}
