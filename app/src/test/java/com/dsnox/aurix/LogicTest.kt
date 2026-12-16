package com.dsnox.aurix

import org.junit.Assert.assertEquals
import org.junit.Test

class LogicTest {
    @Test fun formatsTime() {
        assertEquals("0:05", Logic.time(5_000))
        assertEquals("1:01:01", Logic.time(3_661_000))
    }

    @Test fun formatsSize() {
        assertEquals("1.0 MB", Logic.size(1L shl 20))
        assertEquals("1.50 GB", Logic.size(3L shl 29))
    }

    @Test fun finishedVideoRestarts() {
        assertEquals(0, Logic.resumePosition(98_000, 100_000))
        assertEquals(50_000, Logic.resumePosition(50_000, 100_000))
    }

    @Test fun shiftsSubtitlesBothWays() {
        val srt = "1\n00:00:01,500 --> 00:00:03,000\nHello 00:00:01,500"
        assertEquals("1\n00:00:02,000 --> 00:00:03,500\nHello 00:00:01,500", Logic.shiftSubtitles(srt, 500))
        assertEquals("1\n00:00:00,000 --> 00:00:01,000\nHello 00:00:01,500", Logic.shiftSubtitles(srt, -2000))
    }

    @Test fun recentListKeepsNewestFirst() {
        assertEquals(listOf("b", "a"), Logic.pushRecent(listOf("a", "b"), "b", 5))
        assertEquals(listOf("c", "a"), Logic.pushRecent(listOf("a", "b"), "c", 2))
    }
}
