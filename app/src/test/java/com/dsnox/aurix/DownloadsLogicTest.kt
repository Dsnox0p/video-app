package com.dsnox.aurix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadsLogicTest {
    @Test fun fileNamesAreSafe() {
        assertEquals("a_b.mp4", DlLogic.safeName("a/b.mp4"))
        assertEquals("download", DlLogic.safeName(".."))
        assertEquals("download", DlLogic.safeName("   "))
        assertFalse(DlLogic.safeName("..\\..\\evil.sh").contains('\\'))
        assertFalse(DlLogic.safeName("x\u0000y").contains('\u0000'))
        val long = DlLogic.safeName("a".repeat(300) + ".mkv")
        assertTrue(long.length <= 120)
        assertTrue(long.endsWith(".mkv"))
    }

    @Test fun nameComesFromHeaderOrLink() {
        assertEquals("My Movie.mp4", DlLogic.fileName("attachment; filename=\"My Movie.mp4\"", "https://x.com/dl?id=3"))
        assertEquals("r\u00e9sum\u00e9.pdf", DlLogic.fileName("attachment; filename*=UTF-8''r%C3%A9sum%C3%A9.pdf", "https://x.com/a"))
        assertEquals("song.mp3", DlLogic.fileName(null, "https://x.com/music/song.mp3?token=1#top"))
        assertEquals("my file.zip", DlLogic.fileName(null, "https://x.com/my%20file.zip"))
        assertEquals("download", DlLogic.fileName(null, "https://x.com/"))
        assertEquals("_a_b.txt", DlLogic.fileName("attachment; filename=\"../a/b.txt\"", "https://x.com"))
    }

    @Test fun linksAndMagnets() {
        assertTrue(DlLogic.isLink("https://example.com/a.zip"))
        assertTrue(DlLogic.isLink("  http://example.com/a.zip \n"))
        assertFalse(DlLogic.isLink("ftp://example.com/a.zip"))
        assertFalse(DlLogic.isLink("file:///sdcard/a.zip"))
        assertFalse(DlLogic.isLink("javascript:alert(1)"))
        assertFalse(DlLogic.isLink("https://a b.com"))
        val hex = "0102030405060708090a0b0c0d0e0f1011121314"
        assertEquals(hex, DlLogic.magnetHash("magnet:?xt=urn:btih:$hex&dn=Test"))
        assertEquals(hex, DlLogic.magnetHash("magnet:?dn=x&xt=urn:btih:" + hex.uppercase()))
        assertEquals(hex, DlLogic.magnetHash("magnet:?xt=urn:btih:AEBAGBAFAYDQQCIKBMGA2DQPCAIREEYU"))
        assertNull(DlLogic.magnetHash("magnet:?xt=urn:btih:123"))
        assertNull(DlLogic.magnetHash("https://x.com"))
        assertTrue(DlLogic.isMagnet("magnet:?xt=urn:btih:$hex"))
        assertFalse(DlLogic.isMagnet("magnet:?dn=only-a-name"))
        assertEquals("Big Movie (2020)", DlLogic.magnetName("magnet:?xt=urn:btih:$hex&dn=Big+Movie+%282020%29".replace("+", "%20")))
    }

    @Test fun numbersAreReadable() {
        assertEquals("0 B", DlLogic.bytes(0))
        assertEquals("1.0 KB", DlLogic.bytes(1024))
        assertEquals("1.5 MB", DlLogic.bytes(1536 * 1024))
        assertEquals("2.0 GB", DlLogic.bytes(2L * 1024 * 1024 * 1024))
        assertEquals("1.0 MB/s", DlLogic.rate(1024 * 1024))
        assertEquals("--", DlLogic.eta(1000, 0))
        assertEquals("--", DlLogic.eta(0, 100))
        assertEquals("0:10", DlLogic.eta(1000, 100))
        assertEquals("1:05", DlLogic.eta(6500, 100))
        assertEquals("1:01:05", DlLogic.eta(366_500, 100))
    }

    @Test fun kindsOfFile() {
        assertEquals("video", DlLogic.group("a.MKV"))
        assertEquals("audio", DlLogic.group("a.flac"))
        assertEquals("image", DlLogic.group("a.jpg"))
        assertEquals("doc", DlLogic.group("a.pdf"))
        assertEquals("file", DlLogic.group("a.xyz"))
        assertEquals("video", DlLogic.group("noext", "video/mp4"))
    }

    @Test fun tabsHoldTheRightStates() {
        fun item(state: String) = Dl("1", Dl.HTTP, "https://x.com/a").apply { this.state = state }
        assertTrue(DlTab.ACTIVE.holds(item(Dl.RUNNING)))
        assertTrue(DlTab.ACTIVE.holds(item(Dl.QUEUED)))
        assertTrue(DlTab.ACTIVE.holds(item(Dl.PAUSED)))
        assertTrue(DlTab.ACTIVE.holds(item(Dl.FAILED)))
        assertFalse(DlTab.ACTIVE.holds(item(Dl.DONE)))
        assertFalse(DlTab.ACTIVE.holds(item(Dl.CANCELED)))
        assertEquals(listOf("Active", "Completed", "History"), DlTab.values().map { it.title })
        assertTrue(DlTab.COMPLETED.holds(item(Dl.DONE)))
        assertTrue(DlTab.HISTORY.holds(item(Dl.DONE)))
        assertTrue(DlTab.HISTORY.holds(item(Dl.FAILED)))
        assertTrue(DlTab.HISTORY.holds(item(Dl.CANCELED)))
        assertFalse(DlTab.HISTORY.holds(item(Dl.RUNNING)))
        assertFalse(DlTab.COMPLETED.holds(item(Dl.CANCELED)))
    }

    @Test fun recordsSurviveSaving() {
        val d = Dl("abc", Dl.TORRENT, "magnet:?xt=urn:btih:00").apply {
            name = "Movie"; state = Dl.PAUSED; total = 123; done = 45; infoHash = "ff"; out = "content://x/1"
            cookie = "a=b"; referer = "https://r"
        }
        val back = Dl.fromJson(d.toJson())
        assertEquals("abc", back.id)
        assertEquals(Dl.TORRENT, back.kind)
        assertEquals("Movie", back.name)
        assertEquals(Dl.PAUSED, back.state)
        assertEquals(123L, back.total)
        assertEquals(45L, back.done)
        assertEquals("ff", back.infoHash)
        assertEquals("content://x/1", back.out)
        assertEquals("a=b", back.cookie)
        assertEquals(0.365f, back.progress, 0.001f)
    }
}
