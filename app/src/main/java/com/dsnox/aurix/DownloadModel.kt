package com.dsnox.aurix

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLDecoder
import java.util.Locale

/** One download. The same record is used by the web-link engine and the torrent engine. */
class Dl(val id: String, val kind: String, var url: String) {
    var name = ""
    var state = QUEUED
    var error = ""
    var total = 0L
    var done = 0L
    var created = System.currentTimeMillis()
    var finished = 0L
    var cookie = ""
    var agent = ""
    var referer = ""
    var mime = ""
    /** Where the finished file was saved (a content address, or a path inside this app). */
    var out = ""
    var infoHash = ""
    /** Path of the .torrent file kept inside this app, when the person added one. */
    var torrentFile = ""

    // Live numbers. They are not saved.
    @Volatile var speed = 0L
    @Volatile var seeds = 0
    @Volatile var leechers = 0
    @Volatile var pieces = 0
    @Volatile var totalPieces = 0
    @Volatile var phase = ""
    @Volatile var saving = false

    val torrent get() = kind == TORRENT
    val progress get() = if (total > 0) (done.toDouble() / total).coerceIn(0.0, 1.0).toFloat() else 0f

    fun toJson() = JSONObject().apply {
        put("id", id); put("kind", kind); put("url", url); put("name", name); put("state", state)
        put("error", error); put("total", total); put("done", done); put("created", created)
        put("finished", finished); put("cookie", cookie); put("agent", agent); put("referer", referer)
        put("mime", mime); put("out", out); put("hash", infoHash); put("tfile", torrentFile)
    }

    companion object {
        const val HTTP = "http"
        const val TORRENT = "torrent"
        const val QUEUED = "queued"
        const val RUNNING = "running"
        const val PAUSED = "paused"
        const val DONE = "done"
        const val FAILED = "failed"
        const val CANCELED = "canceled"

        fun fromJson(o: JSONObject) = Dl(o.getString("id"), o.optString("kind", HTTP), o.optString("url")).apply {
            name = o.optString("name"); state = o.optString("state", FAILED); error = o.optString("error")
            total = o.optLong("total"); done = o.optLong("done"); created = o.optLong("created")
            finished = o.optLong("finished"); cookie = o.optString("cookie"); agent = o.optString("agent")
            referer = o.optString("referer"); mime = o.optString("mime"); out = o.optString("out")
            infoHash = o.optString("hash"); torrentFile = o.optString("tfile")
        }
    }
}

/**
 * The three lists of the Downloads screen. Paused and failed items stay in Active, so nothing
 * is hidden: each one shows its own Resume or Retry button there.
 */
enum class DlTab(val title: String) {
    ACTIVE("Active"), COMPLETED("Completed"), HISTORY("History");

    fun holds(d: Dl) = when (this) {
        ACTIVE -> d.state == Dl.QUEUED || d.state == Dl.RUNNING || d.state == Dl.PAUSED || d.state == Dl.FAILED
        COMPLETED -> d.state == Dl.DONE
        HISTORY -> d.state == Dl.DONE || d.state == Dl.FAILED || d.state == Dl.CANCELED
    }
}

/** Plain helpers with no Android in them, so they can be tested quickly. */
object DlLogic {
    private val BAD = Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]")

    /** A name that is safe to use as a file name. It never contains a folder part. */
    fun safeName(raw: String, fallback: String = "download"): String {
        var n = raw.trim().replace(BAD, "_").replace(Regex("\\s+"), " ")
        n = n.trim('.', ' ')
        if (n.isEmpty()) n = fallback
        if (n.length > 120) {
            val dot = n.lastIndexOf('.')
            val ext = if (dot > 0 && n.length - dot <= 10) n.substring(dot) else ""
            n = n.take(120 - ext.length) + ext
        }
        return n
    }

    /** Takes the file name from Content-Disposition, or else from the last part of the link. */
    fun fileName(contentDisposition: String?, url: String): String {
        val cd = contentDisposition.orEmpty()
        val star = Regex("filename\\*\\s*=\\s*[^']*'[^']*'([^;]+)", RegexOption.IGNORE_CASE).find(cd)
        if (star != null) {
            val decoded = runCatching { URLDecoder.decode(star.groupValues[1].trim().trim('"'), "UTF-8") }.getOrNull()
            if (!decoded.isNullOrBlank()) return safeName(decoded)
        }
        val plain = Regex("filename\\s*=\\s*\"?([^\";]+)\"?", RegexOption.IGNORE_CASE).find(cd)
        if (plain != null && plain.groupValues[1].isNotBlank()) return safeName(plain.groupValues[1])
        val path = runCatching { java.net.URL(url).path }.getOrNull() ?: url.substringBefore('#').substringBefore('?')
        val last = path.trimEnd('/').substringAfterLast('/')
        val decoded = runCatching { URLDecoder.decode(last, "UTF-8") }.getOrDefault(last)
        return safeName(decoded)
    }

    fun isLink(text: String): Boolean {
        val t = text.trim()
        return (t.startsWith("http://", true) || t.startsWith("https://", true)) &&
            t.length > 10 && !t.contains(' ') && !t.contains('\n')
    }

    fun isMagnet(text: String) = text.trim().startsWith("magnet:?", true) && magnetHash(text) != null

    /** The info-hash of a magnet link as 40 lower-case hex digits, or null. */
    fun magnetHash(magnet: String): String? {
        val m = Regex("[?&]xt=urn:btih:([^&]+)", RegexOption.IGNORE_CASE).find(magnet.trim()) ?: return null
        val v = m.groupValues[1]
        if (Regex("[0-9a-fA-F]{40}").matches(v)) return v.lowercase(Locale.ROOT)
        if (Regex("[A-Za-z2-7]{32}").matches(v)) return base32ToHex(v)
        return null
    }

    private fun base32ToHex(s: String): String? {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        var bits = 0
        var value = 0
        val out = StringBuilder()
        for (c in s.uppercase(Locale.ROOT)) {
            val i = alphabet.indexOf(c)
            if (i < 0) return null
            value = (value shl 5) or i
            bits += 5
            if (bits >= 8) {
                bits -= 8
                out.append("%02x".format((value shr bits) and 0xff))
            }
        }
        return if (out.length == 40) out.toString() else null
    }

    /** The "dn=" name of a magnet link, if it has one. */
    fun magnetName(magnet: String): String {
        val m = Regex("[?&]dn=([^&]+)", RegexOption.IGNORE_CASE).find(magnet) ?: return ""
        return runCatching { URLDecoder.decode(m.groupValues[1], "UTF-8") }.getOrDefault("")
    }

    fun bytes(n: Long): String {
        if (n < 1024) return "$n B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var v = n.toDouble()
        var i = -1
        while (v >= 1024 && i < units.size - 1) { v /= 1024; i++ }
        return if (v >= 100) "%.0f %s".format(Locale.US, v, units[i]) else "%.1f %s".format(Locale.US, v, units[i])
    }

    fun rate(bytesPerSecond: Long) = bytes(bytesPerSecond) + "/s"

    /** "1:05" or "1:02:03". Returns "--" when the speed is not known yet. */
    fun eta(remaining: Long, speed: Long): String {
        if (speed <= 0 || remaining <= 0) return "--"
        val s = remaining / speed
        if (s >= 100 * 3600) return "--"
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }

    fun extension(name: String) = name.substringAfterLast('.', "").lowercase(Locale.ROOT)

    /** "video", "audio", "image", "doc" or "file". */
    fun group(name: String, mime: String = ""): String {
        val m = mime.lowercase(Locale.ROOT)
        val e = extension(name)
        return when {
            m.startsWith("video/") || e in setOf("mp4", "mkv", "avi", "mov", "webm", "3gp", "flv", "ts", "m4v", "wmv") -> "video"
            m.startsWith("audio/") || e in setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "wma") -> "audio"
            m.startsWith("image/") || e in setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic") -> "image"
            e in setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "epub", "csv", "zip", "rar", "7z") -> "doc"
            else -> "file"
        }
    }

    /** A fixed word for the state, shown under each item. */
    fun stateText(d: Dl): String = when (d.state) {
        Dl.QUEUED -> "Waiting"
        Dl.RUNNING -> d.phase.ifEmpty { "Downloading" }
        Dl.PAUSED -> "Paused"
        Dl.DONE -> "Completed"
        Dl.FAILED -> d.error.ifEmpty { "Failed" }
        else -> "Cancelled"
    }
}

/** Saves the list in one small file inside the app, so it is still there after a restart. */
class DlStore(context: Context) {
    private val file = File(context.filesDir, "downloads.json")

    fun load(): MutableList<Dl> {
        val list = mutableListOf<Dl>()
        runCatching {
            if (!file.exists()) return list
            val array = JSONArray(file.readText())
            for (i in 0 until array.length()) list += Dl.fromJson(array.getJSONObject(i))
        }
        return list
    }

    @Synchronized fun save(list: List<Dl>) {
        runCatching {
            val array = JSONArray()
            list.forEach { array.put(it.toJson()) }
            val tmp = File(file.parentFile, "downloads.json.tmp")
            tmp.writeText(array.toString())
            tmp.renameTo(file)
        }
    }
}
