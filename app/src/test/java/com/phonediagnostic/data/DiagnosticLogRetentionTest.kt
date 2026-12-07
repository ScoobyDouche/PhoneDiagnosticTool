package com.phonediagnostic.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

class DiagnosticLogRetentionTest {

    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    @Test
    fun dropsLinesOlderThanRetention() {
        val now = fmt.parse("2026-12-07 12:00:00")!!.time
        val lines = listOf(
            "11-20 10:00:00  old",
            "12-05 10:00:00  recent",
            "12-07 11:59:00  now",
            "garbage line"
        )
        assertEquals(
            listOf("12-05 10:00:00  recent", "12-07 11:59:00  now", "garbage line"),
            DiagnosticLog.keepRecent(lines, 7, now)
        )
    }

    @Test
    fun decemberLinesInJanuaryCountAsLastYear() {
        val now = fmt.parse("2027-01-02 12:00:00")!!.time
        val lines = listOf("12-30 10:00:00  a", "06-01 10:00:00  b")
        assertEquals(listOf("12-30 10:00:00  a"), DiagnosticLog.keepRecent(lines, 7, now))
    }
}
