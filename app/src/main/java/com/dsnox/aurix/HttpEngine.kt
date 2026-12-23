package com.dsnox.aurix

import android.webkit.MimeTypeMap
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Downloads one web link (http or https) into a ".part" file, and can carry on from where it stopped.
 * It only uses what the server offers: it never works around a login, a paywall or a limit.
 */
class HttpJob(private val dl: Dl, private val dir: File, private val finish: (Dl, Throwable?) -> Unit) : Runnable {
    @Volatile var stop = false
    /** True when the person paused (the part file is kept) and false when they cancelled. */
    @Volatile var keep = true

    val partFile get() = File(dir, dl.id + ".part")

    override fun run() {
        try {
            download()
            finish(dl, null)
        } catch (e: StopException) {
            finish(dl, e)
        } catch (e: Throwable) {
            finish(dl, e)
        }
    }

    class StopException : IOException("stopped")

    private fun open(link: String): HttpURLConnection {
        var current = link
        repeat(8) {
            val uri = URL(current)
            if (uri.protocol != "http" && uri.protocol != "https") throw IOException("Only http and https links work")
            val c = uri.openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 20_000
            c.readTimeout = 30_000
            c.setRequestProperty("User-Agent", dl.agent.ifEmpty { DEFAULT_AGENT })
            c.setRequestProperty("Accept", "*/*")
            c.setRequestProperty("Accept-Encoding", "identity")
            if (dl.cookie.isNotEmpty()) c.setRequestProperty("Cookie", dl.cookie)
            if (dl.referer.isNotEmpty()) c.setRequestProperty("Referer", dl.referer)
            val have = partFile.takeIf { it.exists() }?.length() ?: 0L
            if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
            val code = c.responseCode
            if (code in 300..399 && code != 304) {
                val next = c.getHeaderField("Location") ?: throw IOException("Bad redirect")
                c.disconnect()
                current = URL(uri, next).toString()
                return@repeat
            }
            return c
        }
        throw IOException("Too many redirects")
    }

    private fun download() {
        dir.mkdirs()
        var c = open(dl.url)
        var code = c.responseCode
        var have = partFile.takeIf { it.exists() }?.length() ?: 0L
        if (code == 416) {
            // The server says our start point is past the end: the file may already be complete.
            val total = c.getHeaderField("Content-Range")?.substringAfter('/')?.toLongOrNull() ?: 0L
            c.disconnect()
            if (total > 0 && have == total) { dl.total = total; dl.done = total; return }
            partFile.delete()
            have = 0
            c = open(dl.url)
            code = c.responseCode
        }
        if (code !in 200..299) {
            c.disconnect()
            throw IOException(statusText(code))
        }
        val type = (c.contentType ?: "").substringBefore(';').trim().lowercase(Locale.ROOT)
        if (type == "text/html" || type == "application/xhtml+xml") {
            c.disconnect()
            throw IOException("This link opens a web page, not a file. Use the Browser button.")
        }
        val disposition = c.getHeaderField("Content-Disposition")
        if (dl.name.isEmpty() || dl.name == PLACEHOLDER || disposition?.contains("filename", true) == true) {
            dl.name = withExtension(DlLogic.fileName(disposition, c.url.toString()), type)
        }
        if (type.isNotEmpty() && type != "application/octet-stream") dl.mime = type
        val length = c.contentLengthLong
        if (code == 206) {
            val range = c.getHeaderField("Content-Range")
            val total = range?.substringAfter('/')?.toLongOrNull() ?: if (length > 0) have + length else 0L
            dl.total = total
        } else {
            // The server sent everything again, so start the part file over.
            have = 0
            partFile.delete()
            dl.total = if (length > 0) length else 0L
        }
        dl.done = have
        val usable = dir.usableSpace
        if (dl.total > 0 && dl.total - have > usable - 20L * 1024 * 1024) {
            c.disconnect()
            throw IOException("Not enough space on the phone")
        }
        c.inputStream.use { copy(it, have) }
        c.disconnect()
        if (dl.total > 0 && dl.done < dl.total) throw IOException("The connection closed early. Tap resume.")
        if (dl.total <= 0) dl.total = dl.done
    }

    private fun copy(input: InputStream, start: Long) {
        RandomAccessFile(partFile, "rw").use { out ->
            out.seek(start)
            val buffer = ByteArray(64 * 1024)
            while (true) {
                if (stop) throw StopException()
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                dl.done += n
            }
        }
    }

    companion object {
        const val DEFAULT_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36 NovaPlayer"
        const val PLACEHOLDER = "download"

        fun statusText(code: Int) = when (code) {
            401, 403 -> "The site did not allow this download (error $code). Sign in with the Browser button first."
            404 -> "The file was not found (error 404)."
            410 -> "The link has expired (error 410)."
            429 -> "Too many requests. Try again later (error 429)."
            in 500..599 -> "The site has a problem (error $code). Try again later."
            else -> "The site said no (error $code)."
        }

        /** Adds an extension from the type when the name has none. */
        fun withExtension(name: String, type: String): String {
            if (name.contains('.') && DlLogic.extension(name).length in 1..5) return name
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(type) ?: return name
            return "$name.$ext"
        }
    }
}
