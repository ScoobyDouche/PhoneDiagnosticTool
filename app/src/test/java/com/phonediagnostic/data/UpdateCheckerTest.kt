package com.phonediagnostic.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    @Test
    fun comparesVersionsNumerically() {
        assertTrue(UpdateChecker.isNewer("v1.10.0", "1.9.2"))
        assertTrue(UpdateChecker.isNewer("v1.7.0", "1.6.1-offline"))
        assertTrue(UpdateChecker.isNewer("2", "1.99.99"))
        assertFalse(UpdateChecker.isNewer("v1.6.1", "1.6.1"))
        assertFalse(UpdateChecker.isNewer("v1.6.1", "1.6.1-offline"))
        assertFalse(UpdateChecker.isNewer("v1.6.0", "1.6.1"))
        assertFalse(UpdateChecker.isNewer("garbage", "1.0.0"))
    }

    @Test
    fun parsesTagName() {
        assertEquals("v1.7.0", UpdateChecker.parseTag("""{"tag_name":"v1.7.0","name":"x"}"""))
        assertNull(UpdateChecker.parseTag("""{"message":"Not Found"}"""))
        assertNull(UpdateChecker.parseTag("<html>"))
    }
}
