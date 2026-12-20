package com.phonediagnostic.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import java.util.TimeZone

class ShopLogTest {

    private fun entry(label: String = "#1", failed: List<String> = emptyList()) = ShopLogEntry(
        createdAtMs = 0L, label = label, manufacturer = "Samsung", model = "SM-F721W", android = "16",
        healthScore = 90, batteryHealthPercent = 88, batteryCycles = null, storageTotalGb = 128.0,
        checkupPassed = 12, checkupFailed = failed.size, failedTests = failed, code = "AAAA-BBBB-CCCC"
    )

    @Test
    fun csvHasHeaderAndRows() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        val csv = ShopLog.toCsv(listOf(entry(failed = listOf("SPEAKER"))), Locale.US)
        val lines = csv.trimEnd().split("\r\n")
        assertEquals(2, lines.size)
        assertTrue(lines[0].startsWith("Date,Label,Manufacturer"))
        assertEquals("1970-01-01 00:00,#1,Samsung,SM-F721W,16,90,88,,128,12,1,SPEAKER,AAAA-BBBB-CCCC", lines[1])
    }

    @Test
    fun csvEscapesAndDefusesFormulas() {
        assertEquals("\"a,b\"", ShopLog.csvField("a,b"))
        assertEquals("\"say \"\"hi\"\"\"", ShopLog.csvField("say \"hi\""))
        assertEquals("'=HYPERLINK(1)", ShopLog.csvField("=HYPERLINK(1)"))
        assertEquals("'-5", ShopLog.csvField("-5"))
        assertEquals("plain", ShopLog.csvField("plain"))
        assertEquals("'  =1+1", ShopLog.csvField("  =1+1"))
        assertEquals("'\t=1", ShopLog.csvField("\t=1"))
        assertEquals("\"'\r=1\"", ShopLog.csvField("\r=1"))
    }

    @Test
    fun entryJsonRoundTrips() {
        val e = entry(failed = listOf("SPEAKER", "TOUCH"))
        assertEquals(e, ShopLogEntry.fromJson(e.toJson()))
    }
}
