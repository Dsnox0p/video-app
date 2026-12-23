package com.dsnox.aurix

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files

/** Runs the web-link engine against a tiny web server on this computer (plain sockets). */
class HttpEngineTest {
    private lateinit var server: ServerSocket
    private lateinit var dir: File
    private val data = ByteArray(300_000) { (it * 31 % 251).toByte() }
    private var port = 0
    @Volatile private var lastRange: String? = null
    @Volatile private var lastCookie: String? = null

    private fun reply(out: OutputStream, status: String, headers: List<String>, body: ByteArray) {
        val head = StringBuilder("HTTP/1.1 $status\r\n")
        headers.forEach { head.append(it).append("\r\n") }
        head.append("Content-Length: ").append(body.size).append("\r\nConnection: close\r\n\r\n")
        out.write(head.toString().toByteArray())
        out.write(body)
        out.flush()
    }

    private fun serveFile(out: OutputStream, honourRange: Boolean) {
        val start = if (honourRange) lastRange?.removePrefix("bytes=")?.substringBefore('-')?.toIntOrNull() ?: 0 else 0
        val type = "Content-Type: application/octet-stream"
        if (start > 0) {
            reply(out, "206 Partial Content", listOf(type, "Content-Range: bytes $start-${data.size - 1}/${data.size}"),
                data.copyOfRange(start, data.size))
        } else {
            reply(out, "200 OK", listOf(type), data)
        }
    }

    private fun handle(socket: Socket) {
        socket.use {
            val input = it.getInputStream().bufferedReader(Charsets.ISO_8859_1)
            val request = input.readLine() ?: return
            val path = request.split(' ').getOrElse(1) { "/" }
            val headers = HashMap<String, String>()
            while (true) {
                val line = input.readLine() ?: break
                if (line.isEmpty()) break
                headers[line.substringBefore(':').lowercase()] = line.substringAfter(':').trim()
            }
            lastRange = headers["range"]
            lastCookie = headers["cookie"]
            val out = it.getOutputStream()
            when (path) {
                "/file.bin" -> serveFile(out, true)
                "/norange.bin" -> serveFile(out, false)
                "/redirect" -> reply(out, "302 Found", listOf("Location: /file.bin"), ByteArray(0))
                "/missing.bin" -> reply(out, "404 Not Found", emptyList(), ByteArray(0))
                "/page.bin" -> reply(out, "200 OK", listOf("Content-Type: text/html; charset=utf-8"), "<html>hello</html>".toByteArray())
                "/named" -> reply(out, "200 OK", listOf("Content-Type: application/octet-stream",
                    "Content-Disposition: attachment; filename=\"My Movie.mp4\""), ByteArray(10))
                else -> reply(out, "404 Not Found", emptyList(), ByteArray(0))
            }
        }
    }

    @Before fun start() {
        dir = Files.createTempDirectory("dl-test").toFile()
        server = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"))
        port = server.localPort
        Thread {
            while (!server.isClosed) {
                val socket = try { server.accept() } catch (e: Exception) { break }
                Thread { runCatching { handle(socket) } }.apply { isDaemon = true }.start()
            }
        }.apply { isDaemon = true }.start()
    }

    @After fun stop() {
        server.close()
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
