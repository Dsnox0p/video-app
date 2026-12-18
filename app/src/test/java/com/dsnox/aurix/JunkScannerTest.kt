package com.dsnox.aurix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class JunkScannerTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun file(path: String, bytes: Int = 10): File = File(tmp.root, path).apply {
        parentFile!!.mkdirs()
        writeBytes(ByteArray(bytes))
    }

    private fun scan(): Map<String, List<Junk>> {
        val found = mutableMapOf<String, MutableList<Junk>>()
        JunkScanner(tmp.root).scan({ false }, { _, _ -> }) { id, junk -> found.getOrPut(id) { mutableListOf() } += junk }
        return found
    }

    @Test fun sortsFilesIntoCategories() {
        file("a.tmp", 100); file("Download/b.log", 200); file("Download/app.apk", 5000)
        file("Backup/old.zip", 3000); file("keep.txt"); file("Pictures/photo.jpg")
        val found = scan()
        assertEquals(listOf(100L, 200L), found["temp"]!!.map { it.size }.sorted())
        assertEquals(5000L, found["apk"]!!.single().size)
        assertEquals(3000L, found["zip"]!!.single().size)
        assertNull(found["bin"])
    }

    @Test fun reportsWholeRecycleAndThumbnailFolders() {
        file(".recycle/x.bin", 40); file(".recycle/sub/y.bin", 60); file("DCIM/.thumbnails/t1", 7); file("DCIM/.thumbdata3-1", 9)
        val found = scan()
        val bin = found["bin"]!!.single()
        assertEquals(100L, bin.size)
        assertEquals(Junk.Kind.DIR, bin.kind)
        assertEquals(setOf(7L, 9L), found["thumb"]!!.map { it.size }.toSet())
    }

    @Test fun reportsTopmostEmptyFolderOnly() {
        File(tmp.root, "Outer/Inner").mkdirs()
        File(tmp.root, "Lonely").mkdirs()
        File(tmp.root, "DCIM").mkdirs()          // a standard folder is never reported
        File(tmp.root, "Mixed/Empty").mkdirs(); file("Mixed/file.txt")
        val names = scan()["empty"]!!.map { File(it.path).relativeTo(tmp.root).path }.toSet()
        assertEquals(setOf("Outer", "Lonely", "Mixed/Empty"), names)
    }

    @Test fun skipsAndroidFolderAndNeverCountsFilesTwice() {
        file("Android/data/other.app/cache/x.tmp"); file("Android/obb/y.apk")
        File(tmp.root, "Android/data/empty").mkdirs()
        val found = scan()
        assertTrue(found.isEmpty())
    }

    @Test fun stopsWhenCancelled() {
        file("a.tmp"); file("b.tmp")
        var seen = 0
        JunkScanner(tmp.root).scan({ true }, { _, _ -> }) { _, _ -> seen++ }
        assertEquals(0, seen)
    }

    @Test fun classifiesByName() {
        assertEquals("temp", JunkScanner.classify("report.LOG"))
        assertEquals("temp", JunkScanner.classify("draft.txt~"))
        assertEquals("apk", JunkScanner.classify("Nova.APK"))
        assertEquals("zip", JunkScanner.classify("a.tar.gz"))
        assertEquals("thumb", JunkScanner.classify(".thumbdata4--1967290299"))
        assertNull(JunkScanner.classify("holiday.mp4"))
        assertFalse(JunkScanner.classify("notes") != null)
    }
}
