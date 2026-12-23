package com.dsnox.aurix

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files

/** Runs the web-link engine against a small server on this computer. */
class HttpEngineTest {
    private lateinit var server: HttpServer
    private lateinit var dir: File
    private val data = ByteArray(300_000) { (it * 31 % 251).toByte() }
    private var port = 0
    @Volatile private var lastRange: String? = null
    @Volatile private var lastCookie: String? = null

    private fun serve(ex: HttpExchange, honourRange: Boolean) {
        lastRange = ex.requestHeaders.getFirst("Range")
        lastCookie = ex.requestHeaders.getFirst("Cookie")
        val start = if (honourRange) lastRange?.removePrefix("bytes=")?.substringBefore('-')?.toIntOrNull() ?: 0 else 0
        ex.responseHeaders.add("Content-Type", "application/octet-stream")
        if (start > 0) {
            ex.responseHeaders.add("Content-Range", "bytes $start-${data.size - 1}/${data.size}")
            ex.sendResponseHeaders(206, (data.size - start).toLong())
        } else {
            ex.sendResponseHeaders(200, data.size.toLong())
        }
        ex.responseBody.use { it.write(data, start, data.size - start) }
    }

    @Before fun start() {
        dir = Files.createTempDirectory("dl-test").toFile()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        port = server.address.port
        server.createContext("/file.bin") { serve(it, true) }
        server.createContext("/norange.bin") { serve(it, false) }
        server.createContext("/redirect") {
            it.responseHeaders.add("Location", "/file.bin")
            it.sendResponseHeaders(302, -1)
            it.close()
        }
        server.createContext("/missing.bin") { it.sendResponseHeaders(404, -1); it.close() }
        server.createContext("/page.bin") {
            val body = "<html>hello</html>".toByteArray()
            it.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            it.sendResponseHeaders(200, body.size.toLong())
            it.responseBody.use { out -> out.write(body) }
        }
        server.createContext("/named") {
            it.responseHeaders.add("Content-Type", "application/octet-stream")
            it.responseHeaders.add("Content-Disposition", "attachment; filename=\"My Movie.mp4\"")
            it.sendResponseHeaders(200, 10)
            it.responseBody.use { out -> out.write(ByteArray(10)) }
        }
        server.start()
    }

    @After fun stop() {
        server.stop(0)
        dir.deleteRecursively()
    }

    private fun run(path: String, prepare: (Dl) -> Unit = {}): Pair<Dl, Throwable?> {
        val d = Dl("t1", Dl.HTTP, "http://127.0.0.1:$port$path")
        d.name = DlLogic.fileName(null, d.url)
        prepare(d)
        var failure: Throwable? = null
        HttpJob(d, dir) { _, e -> failure = e }.run()
        return d to failure
    }

    private val part get() = File(dir, "t1.part")

    @Test fun downloadsAWholeFile() {
        val (d, err) = run("/file.bin")
        assertNull(err)
        assertEquals(data.size.toLong(), d.total)
        assertEquals(data.size.toLong(), d.done)
        assertArrayEquals(data, part.readBytes())
    }

    @Test fun carriesOnFromAPartFile() {
        part.writeBytes(data.copyOf(100_000))
        val (d, err) = run("/file.bin")
        assertNull(err)
        assertEquals("bytes=100000-", lastRange)
        assertEquals(data.size.toLong(), d.done)
        assertArrayEquals(data, part.readBytes())
    }

    @Test fun startsOverWhenTheServerIgnoresTheRange() {
        part.writeBytes(ByteArray(100_000) { 7 })
        val (d, err) = run("/norange.bin")
        assertNull(err)
        assertEquals(data.size.toLong(), d.done)
        assertArrayEquals(data, part.readBytes())
    }

    @Test fun followsRedirects() {
        val (_, err) = run("/redirect")
        assertNull(err)
        assertArrayEquals(data, part.readBytes())
    }

    @Test fun reportsAMissingFile() {
        val (_, err) = run("/missing.bin")
        assertNotNull(err)
        assertTrue(err!!.message!!.contains("404"))
    }

    @Test fun refusesAWebPage() {
        val (_, err) = run("/page.bin")
        assertNotNull(err)
        assertTrue(err!!.message!!.contains("web page"))
    }

    @Test fun takesTheNameFromTheHeader() {
        val (d, err) = run("/named") { it.name = HttpJob.PLACEHOLDER }
        assertNull(err)
        assertEquals("My Movie.mp4", d.name)
    }

    @Test fun sendsTheSignedInCookie() {
        run("/file.bin") { it.cookie = "session=abc" }
        assertEquals("session=abc", lastCookie)
    }

    @Test fun stopsWhenAsked() {
        val d = Dl("t1", Dl.HTTP, "http://127.0.0.1:$port/file.bin").apply { name = "file.bin" }
        var failure: Throwable? = null
        val job = HttpJob(d, dir) { _, e -> failure = e }
        job.stop = true
        job.run()
        assertTrue(failure is HttpJob.StopException)
    }

    @Test fun refusesOtherKindsOfLink() {
        val d = Dl("t1", Dl.HTTP, "file:///etc/passwd")
        var failure: Throwable? = null
        HttpJob(d, dir) { _, e -> failure = e }.run()
        assertNotNull(failure)
    }
}
