package com.dsnox.aurix

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Emulator checks for the Downloads section: the tab, the engines, saving files and the screens. */
@RunWith(AndroidJUnit4::class)
class DownloadsDeviceTest {
    @get:Rule val permissions: GrantPermissionRule = GrantPermissionRule.grant(
        Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO,
        Manifest.permission.POST_NOTIFICATIONS)

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val made = ArrayList<Dl>()

    @Before fun setUp() {
        Ads.enabled = false
        Downloads.init(context)
    }

    @After fun cleanUp() {
        made.forEach { runCatching { Downloads.remove(it, true) } }
        Downloads.items.removeAll(made.toSet())
    }

    private fun logScreen(name: String) {
        val picture = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val small = android.graphics.Bitmap.createScaledBitmap(picture, 300, picture.height * 300 / picture.width, true)
        val bytes = ByteArrayOutputStream().also { small.compress(android.graphics.Bitmap.CompressFormat.JPEG, 60, it) }
        val parts = android.util.Base64.encodeToString(bytes.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000)
        parts.forEachIndexed { i, part -> android.util.Log.i("NOVASHOT", "$name ${i + 1}/${parts.size} $part") }
    }

    private fun resumed(): List<Activity> {
        var list: List<Activity> = emptyList()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            list = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).toList()
        }
        return list
    }

    /** Views whose content description is exactly [name]. */
    private fun tabs(activity: Activity, name: String): List<View> {
        val found = ArrayList<View>()
        fun walk(v: View) {
            if (v.contentDescription?.toString() == name) found += v
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(activity.window.decorView)
        return found
    }

    private fun tapTab(scenario: ActivityScenario<out Activity>, name: String) {
        scenario.onActivity { activity ->
            val found = tabs(activity, name)
            assertEquals("tab $name", 1, found.size)
            found[0].performClick()
        }
    }

    /** Waits for [done], and asks the downloader for fresh numbers like the service would. */
    private fun waitFor(seconds: Int, done: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + seconds * 1000L
        while (System.currentTimeMillis() < end) {
            Downloads.tick()
            if (done()) return true
            Thread.sleep(400)
        }
        return done()
    }

    private fun read(uri: String): ByteArray =
        context.contentResolver.openInputStream(android.net.Uri.parse(uri))!!.use { it.readBytes() }

    // ---- navigation ----

    @Test(timeout = 120_000) fun bothGamesAndDownloadsAreInTheBar() {
        ActivityScenario.launch(GameActivity::class.java).use { scenario ->
            Thread.sleep(1500)
            scenario.onActivity { activity ->
                listOf("VIDEO", "MUSIC", "GAME", "DOWNLOAD", "ME").forEach { tab ->
                    assertEquals("tab $tab", 1, tabs(activity, tab).size)
                }
            }
            tapTab(scenario, "DOWNLOAD")
            Thread.sleep(2500)
            assertTrue("Downloads did not open", resumed().any { it is DownloadsActivity })
            logScreen("dl-open")
            resumed().filterIsInstance<DownloadsActivity>().forEach { it.finish() }
            Thread.sleep(800)
        }
        ActivityScenario.launch(DownloadsActivity::class.java).use { scenario ->
            Thread.sleep(1500)
            tapTab(scenario, "GAME")
            Thread.sleep(2500)
            assertTrue("Games did not open", resumed().any { it is GameActivity })
        }
    }

    // ---- web links ----

    @Test(timeout = 180_000) fun aWebLinkDownloadsAndIsSaved() {
        val data = ByteArray(1_000_000) { (it * 13 % 251).toByte() }
        val server = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        Thread {
            while (!server.isClosed) {
                val socket = try { server.accept() } catch (e: Exception) { break }
                Thread {
                    runCatching {
                        socket.use {
                            val input = it.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                            while (true) { val line = input.readLine() ?: break; if (line.isEmpty()) break }
                            val head = "HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\n" +
                                "Content-Length: ${data.size}\r\nConnection: close\r\n\r\n"
                            it.getOutputStream().apply { write(head.toByteArray()); write(data); flush() }
                        }
                    }
                }.apply { isDaemon = true }.start()
            }
        }.apply { isDaemon = true }.start()
        try {
            val name = "novatest-${System.currentTimeMillis()}.bin"
            val d = Downloads.addHttp("http://127.0.0.1:${server.localPort}/$name")
            made += d
            assertTrue("did not finish: ${d.state} ${d.error}", waitFor(90) { d.state == Dl.DONE || d.state == Dl.FAILED })
            assertEquals(d.error, Dl.DONE, d.state)
            assertEquals(data.size.toLong(), d.total)
            assertTrue(d.out.startsWith("content://"))
            assertArrayEquals(data, read(d.out))
            assertTrue(DlTab.COMPLETED.holds(d))
            assertTrue(DlTab.HISTORY.holds(d))
        } finally {
            server.close()
        }
    }

    @Test(timeout = 60_000) fun badLinksAreRefused() {
        listOf("ftp://x.com/a", "javascript:alert(1)", "file:///etc/passwd", "not a link", "").forEach {
            try {
                Downloads.addHttp(it)
                throw AssertionError("accepted $it")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message!!.isNotEmpty())
            }
        }
        try { Downloads.addMagnet("magnet:?dn=nothing"); throw AssertionError("accepted a bad magnet") }
        catch (e: IllegalArgumentException) { }
    }

    // ---- torrents ----

    private fun torrentFor(name: String, data: ByteArray, pieceLength: Int = 16384): ByteArray {
        val pieces = ByteArrayOutputStream()
        var i = 0
        while (i < data.size) {
            val end = minOf(i + pieceLength, data.size)
            pieces.write(MessageDigest.getInstance("SHA-1").digest(data.copyOfRange(i, end)))
            i = end
        }
        val hashes = pieces.toByteArray()
        val out = ByteArrayOutputStream()
        out.write("d4:infod6:lengthi${data.size}e4:name${name.length}:${name}12:piece lengthi${pieceLength}e6:pieces${hashes.size}:".toByteArray())
        out.write(hashes)
        out.write("ee".toByteArray())
        return out.toByteArray()
    }

    /** The file is already there, so the engine checks every piece's hash and finishes without any peers. */
    @Test(timeout = 240_000) fun aTorrentChecksItsPiecesAndFinishes() {
        val name = "novatorrent-${System.currentTimeMillis()}.bin"
        val data = ByteArray(50_000) { (it * 7 % 253).toByte() }
        File(TorrentEngine(context).saveDir, name).writeBytes(data)
        val latch = CountDownLatch(1)
        var item: Dl? = null
        var problem: String? = null
        Downloads.addTorrentFile(torrentFor(name, data)) { d, p -> item = d; problem = p; latch.countDown() }
        assertTrue("torrent was not read", latch.await(90, TimeUnit.SECONDS))
        assertNull(problem, problem)
        val d = item!!
        made += d
        assertEquals(name, d.name)
        assertEquals(50_000L, d.total)
        assertEquals(4, d.totalPieces)
        assertTrue("did not finish: ${d.state} ${d.error} ${d.phase}", waitFor(150) { d.state == Dl.DONE || d.state == Dl.FAILED })
        assertEquals(d.error, Dl.DONE, d.state)
        assertTrue(d.out.startsWith("content://"))
        assertArrayEquals(data, read(d.out))
    }

    @Test(timeout = 120_000) fun aBrokenTorrentFileIsRefused() {
        val latch = CountDownLatch(1)
        var problem: String? = null
        var item: Dl? = null
        Downloads.addTorrentFile(ByteArray(200) { 5 }) { d, p -> item = d; problem = p; latch.countDown() }
        assertTrue(latch.await(60, TimeUnit.SECONDS))
        assertNull(item)
        assertNotNull(problem)
    }

    @Test(timeout = 180_000) fun aMagnetStartsPausesResumesAndCancels() {
        val hash = (1..40).map { "0123456789abcdef"[(it * 7 + System.nanoTime().toInt().and(15)) % 16] }.joinToString("")
        val d = Downloads.addMagnet("magnet:?xt=urn:btih:$hash&dn=Nova%20Test")
        made += d
        assertEquals(hash, d.infoHash)
        assertTrue("engine did not start: ${d.state} ${d.error}",
            waitFor(60) { d.phase.startsWith("Getting file list") || d.state == Dl.FAILED })
        assertEquals(d.error, Dl.RUNNING, d.state)
        Downloads.pause(d)
        assertEquals(Dl.PAUSED, d.state)
        assertTrue(DlTab.ACTIVE.holds(d))
        Thread.sleep(800)
        Downloads.resume(d)
        assertEquals(Dl.RUNNING, d.state)
        Downloads.cancel(d)
        assertEquals(Dl.CANCELED, d.state)
        assertFalse(DlTab.ACTIVE.holds(d))
        assertTrue(DlTab.HISTORY.holds(d))
    }

    // ---- screens ----

    @Test(timeout = 180_000) fun theScreensShowEveryState() {
        fun fake(kind: String, state: String, name: String) = Dl("fake-" + name.hashCode(), kind, "https://example.com/$name").also {
            it.name = name; it.state = state; made += it; Downloads.items.add(0, it)
        }
        fake(Dl.HTTP, Dl.RUNNING, "Holiday video 2026.mp4").apply { total = 480_000_000; done = 190_000_000; speed = 3_400_000 }
        fake(Dl.TORRENT, Dl.RUNNING, "Open Movie Collection").apply {
            total = 2_100_000_000; done = 640_000_000; speed = 1_250_000; seeds = 12; leechers = 31; pieces = 1210; totalPieces = 4000
        }
        fake(Dl.HTTP, Dl.PAUSED, "Podcast episode 41.mp3").apply { total = 62_000_000; done = 21_000_000 }
        fake(Dl.HTTP, Dl.FAILED, "Report.pdf").apply { error = "The file was not found (error 404)."; finished = System.currentTimeMillis() }
        fake(Dl.HTTP, Dl.DONE, "Notes.pdf").apply { total = 2_300_000; finished = System.currentTimeMillis() }
        ActivityScenario.launch(DownloadsActivity::class.java).use { scenario ->
            Thread.sleep(1800)
            logScreen("dl-active")
            listOf("Completed", "History").forEach { tab ->
                scenario.onActivity { activity ->
                    val found = ArrayList<View>()
                    activity.window.decorView.findViewsWithText(found, tab, View.FIND_VIEWS_WITH_TEXT)
                    assertTrue("tab $tab", found.isNotEmpty())
                    found[0].performClick()
                }
                Thread.sleep(700)
                logScreen("dl-" + tab.lowercase())
            }
        }
    }

    @Test(timeout = 120_000) fun aFinishedVideoPlaysInsideNova() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.getExternalFilesDir(null), "novaplay-${System.currentTimeMillis()}.mp4")
        file.writeBytes(ByteArray(4096) { it.toByte() })
        val d = Dl("play-" + System.nanoTime(), Dl.HTTP, "https://example.com/clip.mp4").also {
            it.name = file.name; it.state = Dl.DONE; it.total = file.length(); it.out = file.absolutePath
            made += it; Downloads.items.add(0, it)
        }
        val monitor = InstrumentationRegistry.getInstrumentation()
            .addMonitor(PlayerActivity::class.java.name, null, false)
        try {
            ActivityScenario.launch(DownloadsActivity::class.java).use { scenario ->
                scenario.onActivity { Downloads.open(it, d) }
                val player = monitor.waitForActivityWithTimeout(30_000)
                assertNotNull("the video did not open in Nova Player", player)
                assertTrue(player.intent.dataString.orEmpty().contains(file.name))
                Thread.sleep(1500)
                logScreen("dl-play-in-app")
                player.finish()
            }
        } finally {
            InstrumentationRegistry.getInstrumentation().removeMonitor(monitor)
            file.delete()
        }
    }

    @Test(timeout = 120_000) fun theBrowserIsLockedDown() {
        ActivityScenario.launch(BrowserActivity::class.java).use { scenario ->
            Thread.sleep(2000)
            logScreen("dl-browser")
            scenario.onActivity { activity ->
                val found = ArrayList<View>()
                fun walk(v: View) { if (v is android.webkit.WebView) found += v; if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
                walk(activity.window.decorView)
                assertEquals(1, found.size)
                val settings = (found[0] as android.webkit.WebView).settings
                assertFalse(settings.allowFileAccess)
                assertFalse(settings.allowContentAccess)
                assertTrue(settings.javaScriptEnabled)
            }
        }
    }
}
