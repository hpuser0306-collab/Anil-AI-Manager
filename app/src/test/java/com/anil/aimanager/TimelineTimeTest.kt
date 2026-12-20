package com.anil.aimanager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimelineTimeTest {
    @Test
    fun parsesFractionalSecondsToMilliseconds() {
        assertEquals(12_345L, TimelineTime.parseMillis("12.345"))
        assertEquals(83_450L, TimelineTime.parseMillis("01:23.450"))
        assertEquals(3_723_125L, TimelineTime.parseMillis("1:02:03.125"))
    }

    @Test
    fun rejectsInvalidOrNegativeTimelineTimes() {
        assertNull(TimelineTime.parseMillis("-1"))
        assertNull(TimelineTime.parseMillis("01:75"))
        assertNull(TimelineTime.parseMillis("abc"))
        assertNull(TimelineTime.parseMillis("1:2:3:4"))
    }

    @Test
    fun formatsMillisecondsWithoutLosingPrecision() {
        assertEquals("12.345", TimelineTime.formatMillis(12_345L))
    }
}
