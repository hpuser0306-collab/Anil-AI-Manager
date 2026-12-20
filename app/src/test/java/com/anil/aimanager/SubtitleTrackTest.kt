package com.anil.aimanager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleTrackTest {
    @Test
    fun parsesOrderedSrtCuesWithCommaAndDotMilliseconds() {
        val source = """
            2
            00:00:02,500 --> 00:00:04,000
            Second caption

            1
            00:00:00.000 --> 00:00:01.250
            First caption
            second line
        """.trimIndent()

        val cues = SrtSubtitleParser.parse(source)
        assertEquals(2, cues.size)
        assertEquals(0L, cues[0].startMs)
        assertEquals(1_250L, cues[0].endMs)
        assertEquals("First caption\nsecond line", cues[0].text)
        assertEquals(2_500L, cues[1].startMs)
    }

    @Test
    fun ignoresMalformedAndEmptySubtitleBlocks() {
        val source = """
            not a subtitle

            1
            00:00:05,000 --> 00:00:03,000
            Invalid duration

            2
            00:00:06,000 --> 00:00:07,000
            Valid
        """.trimIndent()
        val cues = SrtSubtitleParser.parse(source)
        assertEquals(1, cues.size)
        assertEquals("Valid", cues.single().text)
    }

    @Test
    fun rejectsOversizedFilesAndCueLists() {
        assertTrue(runCatching { SrtSubtitleParser.parse("x".repeat(1_000_001)) }.isFailure)
        val many = (1..3).joinToString("\n\n") {
            "$it\n00:00:00,000 --> 00:00:01,000\nText"
        }
        assertTrue(runCatching { SrtSubtitleParser.parse(many, maxCues = 2) }.isFailure)
    }
}
