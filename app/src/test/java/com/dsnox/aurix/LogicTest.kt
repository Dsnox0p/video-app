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

    @Test fun adFreeExpiresAndIgnoresClockRollback() {
        assertEquals(600, Logic.adFreeLeft(1000, 500, 1600, 500, 600))
        assertEquals(0, Logic.adFreeLeft(2000, 1500, 1600, 500, 600))
        assertEquals(100, Logic.adFreeLeft(0, 1000, 1600, 500, 600))
        assertEquals(600, Logic.adFreeLeft(0, 10, 1600, 500, 600))
    }

    @Test fun slidesAndMergesOnce() {
        val board = IntArray(16)
        intArrayOf(2, 2, 2, 2).copyInto(board)
        val (left, points) = Logic.slide(board, 0)
        assertEquals(listOf(4, 4, 0, 0), left.take(4))
        assertEquals(8, points)
        assertEquals(listOf(0, 0, 4, 4), Logic.slide(board, 1).first.take(4))
    }

    @Test fun labelsResolutionAndFolder() {
        assertEquals("1080p", Logic.resolution(1920, 1080))
        assertEquals("720p", Logic.resolution(720, 1280))
        assertEquals("", Logic.resolution(0, 0))
        assertEquals("Movies", Logic.folderName("/storage/emulated/0/Movies/a.mp4"))
    }

    @Test fun appOpenAdRespectsLimits() {
        assertEquals(true, Logic.appOpenAllowed(40_000, 2_000_000, 1000, 30_000, 1_800_000))
        assertEquals(false, Logic.appOpenAllowed(5_000, 2_000_000, 1000, 30_000, 1_800_000))
        assertEquals(false, Logic.appOpenAllowed(40_000, 60_000, 1000, 30_000, 1_800_000))
        assertEquals(false, Logic.appOpenAllowed(40_000, 2_000_000, 15_000_000, 30_000, 1_800_000))
    }
}

class InviteTest {
    @org.junit.Test fun oneDayPerFriendUpToAYear() {
        org.junit.Assert.assertEquals(0, Invite.days(0))
        org.junit.Assert.assertEquals(1, Invite.days(1))
        org.junit.Assert.assertEquals(120, Invite.days(120))
        org.junit.Assert.assertEquals(365, Invite.days(365))
        org.junit.Assert.assertEquals(365, Invite.days(1000))
        org.junit.Assert.assertEquals(0, Invite.days(-4))
    }

    @org.junit.Test fun codesLookRightAndAreChecked() {
        val code = Invite.newCode()
        org.junit.Assert.assertEquals(8, code.length)
        org.junit.Assert.assertTrue(Invite.isCode(code))
        org.junit.Assert.assertFalse(Invite.isCode("ABC"))
        org.junit.Assert.assertFalse(Invite.isCode("ABCDEFG0")) // 0 is not used: it looks like O
        org.junit.Assert.assertEquals(100, (1..100).map { Invite.newCode() }.toSet().size)
    }

    @org.junit.Test fun speedRulerKeepsToStepsOfFiveHundredths() {
        org.junit.Assert.assertEquals(20, SpeedRuler.toStep(1f))
        org.junit.Assert.assertEquals(5, SpeedRuler.toStep(0.1f))   // below the 0.25x minimum
        org.junit.Assert.assertEquals(80, SpeedRuler.toStep(9f))    // above the 4x maximum
        org.junit.Assert.assertEquals(1.25f, SpeedRuler.toSpeed(SpeedRuler.toStep(1.25f)), 0.0001f)
    }
}
