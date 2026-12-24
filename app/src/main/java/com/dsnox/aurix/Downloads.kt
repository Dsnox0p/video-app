package com.dsnox.aurix

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.net.ssl.SSLException

/** Saves finished downloads where the person can find them: Download/Nova Player. */
object DlExport {
    fun mimeOf(name: String) =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(DlLogic.extension(name)) ?: "application/octet-stream"

    /** Moves a finished file into the public Downloads folder and returns where it is now. */
    fun exportFile(context: Context, source: File, name: String, mime: String = "", subDir: String = ""): String {
        val type = mime.ifEmpty { mimeOf(name) }
        val clean = DlLogic.safeName(name)
        val sub = subDir.split('/').filter { it.isNotEmpty() }.joinToString("/") { DlLogic.safeName(it) }
        val relative = "Download/Nova Player" + if (sub.isNotEmpty()) "/$sub" else ""
        if (Build.VERSION.SDK_INT >= 29) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, clean)
                put(MediaStore.MediaColumns.MIME_TYPE, type)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relative)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("The phone would not create the file")
            try {
                resolver.openOutputStream(uri)!!.use { out -> source.inputStream().use { it.copyTo(out, 256 * 1024) } }
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
            source.delete()
            return uri.toString()
        }
        val base = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, "Nova Player" + if (sub.isNotEmpty()) "/$sub" else "")
        base.mkdirs()
        var target = File(base, clean)
        var n = 1
        while (target.exists()) {
            val dot = clean.lastIndexOf('.')
            target = File(base, if (dot > 0) clean.substring(0, dot) + " ($n)" + clean.substring(dot) else "$clean ($n)")
            n++
        }
        if (!source.renameTo(target)) {
            source.inputStream().use { input -> target.outputStream().use { input.copyTo(it, 256 * 1024) } }
            source.delete()
        }
        return target.absolutePath
    }

    /** A finished torrent is one file or a folder of files. */
    fun exportTorrent(context: Context, saveDir: File, name: String): String {
        val root = File(saveDir, name)
        if (root.isFile) return exportFile(context, root, root.name)
        if (!root.isDirectory) throw IOException("The downloaded files were not found")
        root.walkTopDown().filter { it.isFile }.toList().forEach { f ->
            val parent = f.parentFile?.relativeTo(root)?.path.orEmpty()
            exportFile(context, f, f.name, subDir = name + if (parent.isNotEmpty() && parent != ".") "/$parent" else "")
        }
        root.deleteRecursively()
        return FOLDER + "Download/Nova Player/" + DlLogic.safeName(name)
    }

    const val FOLDER = "folder:"
}

/**
 * Keeps every download: starts, pauses, resumes and cancels them, and tells the screen when something
 * changed. The service ticks once a second while something is running.
 */
object Downloads {
    private lateinit var app: Context
    private lateinit var store: DlStore
    private var ready = false
    val items = CopyOnWriteArrayList<Dl>()
    private val pool = Executors.newFixedThreadPool(3)
    private val torrentPool = Executors.newSingleThreadExecutor()
    private val jobs = ConcurrentHashMap<String, HttpJob>()
    private val last = ConcurrentHashMap<String, Pair<Long, Long>>()
    @Volatile private var torrents: TorrentEngine? = null
    @Volatile private var torrentUsed = 0L
    private val listeners = CopyOnWriteArrayList<Runnable>()
    private val main = Handler(Looper.getMainLooper())
    private var saved = 0L

    @Synchronized
    fun init(context: Context) {
        if (ready) return
        ready = true
        app = context.applicationContext
        store = DlStore(app)
        val loaded = store.load()
        // A download cannot still be running after the app was closed.
        loaded.forEach { if (it.state == Dl.QUEUED || it.state == Dl.RUNNING) it.state = Dl.PAUSED }
        items.addAll(loaded.sortedByDescending { it.created })
    }

    private val partsDir get() = File(app.getExternalFilesDir(null) ?: app.filesDir, "parts").apply { mkdirs() }
    private fun engine(): TorrentEngine {
        torrentUsed = SystemClock.elapsedRealtime()
        return torrents ?: TorrentEngine(app).also { torrents = it }
    }
    private fun newId() = UUID.randomUUID().toString().replace("-", "").take(12)

    fun listen(r: Runnable) { listeners += r }
    fun unlisten(r: Runnable) { listeners -= r }

    fun changed() {
        store.save(items)
        main.post { listeners.forEach { it.run() } }
    }

    fun active() = items.any { it.state == Dl.QUEUED || it.state == Dl.RUNNING }

    fun count(tab: DlTab) = items.count { tab.holds(it) }

    private fun ensureService() {
        try {
            ContextCompat.startForegroundService(app, Intent(app, DownloadService::class.java))
        } catch (_: Throwable) {
            // The downloads still run; they just are not protected while the app is closed.
        }
    }

    // ---- adding ----

    /** Adds a web link. It throws IllegalArgumentException with a message the person can read. */
    fun addHttp(link: String, name: String = "", cookie: String = "", agent: String = "", referer: String = ""): Dl {
        val url = link.trim()
        require(DlLogic.isLink(url)) { "Paste a full link that starts with http:// or https://" }
        items.firstOrNull { it.kind == Dl.HTTP && it.url == url && (it.state == Dl.QUEUED || it.state == Dl.RUNNING || it.state == Dl.PAUSED) }
            ?.let { return it }
        val d = Dl(newId(), Dl.HTTP, url)
        d.name = if (name.isNotBlank()) DlLogic.safeName(name) else DlLogic.fileName(null, url)
        d.cookie = cookie; d.agent = agent; d.referer = referer
        items.add(0, d)
        startHttp(d)
        ensureService()
        changed()
        return d
    }

    fun addMagnet(magnet: String): Dl {
        val link = magnet.trim()
        require(DlLogic.isMagnet(link)) { "This is not a valid magnet link" }
        val hash = DlLogic.magnetHash(link)!!
        items.firstOrNull { it.torrent && it.infoHash == hash && (it.state == Dl.QUEUED || it.state == Dl.RUNNING || it.state == Dl.PAUSED) }
            ?.let { return it }
        val d = Dl(newId(), Dl.TORRENT, link)
        d.infoHash = hash
        d.name = DlLogic.magnetName(link)
        items.add(0, d)
        startTorrent(d)
        ensureService()
        changed()
        return d
    }

    /** Adds a .torrent file that was picked or downloaded. [done] is called on the main thread. */
    fun addTorrentFile(bytes: ByteArray, done: (Dl?, String?) -> Unit) {
        torrentPool.execute {
            var result: Dl? = null
            var problem: String? = null
            try {
                require(bytes.size in 20..MAX_TORRENT) { "This is not a valid torrent file" }
                val id = newId()
                val dir = File(app.filesDir, "torrents").apply { mkdirs() }
                val file = File(dir, "$id.torrent")
                file.writeBytes(bytes)
                val info = try { engine().read(file) } catch (e: Throwable) { file.delete(); throw e }
                val hash = info.infoHash().toHex()
                val same = items.firstOrNull { it.torrent && it.infoHash == hash && (it.state == Dl.QUEUED || it.state == Dl.RUNNING || it.state == Dl.PAUSED) }
                if (same != null) {
                    file.delete()
                    result = same
                } else {
                    val d = Dl(id, Dl.TORRENT, "")
                    d.torrentFile = file.absolutePath
                    d.infoHash = hash
                    d.name = info.name()
                    d.total = info.totalSize()
                    d.totalPieces = info.numPieces()
                    items.add(0, d)
                    result = d
                    runTorrent(d)
                    ensureService()
                    changed()
                }
            } catch (e: Throwable) {
                problem = e.message ?: "This is not a valid torrent file"
            }
            main.post { done(result, problem) }
        }
    }

    /** Downloads a small .torrent file from a link, then adds it. */
    fun addTorrentLink(url: String, cookie: String, agent: String, referer: String, done: (Dl?, String?) -> Unit) {
        pool.execute {
            try {
                val c = URL(url).openConnection() as HttpURLConnection
                c.connectTimeout = 20_000
                c.readTimeout = 30_000
                c.setRequestProperty("User-Agent", agent.ifEmpty { HttpJob.DEFAULT_AGENT })
                if (cookie.isNotEmpty()) c.setRequestProperty("Cookie", cookie)
                if (referer.isNotEmpty()) c.setRequestProperty("Referer", referer)
                if (c.responseCode !in 200..299) throw IOException(HttpJob.statusText(c.responseCode))
                val bytes = c.inputStream.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        if (out.size() > MAX_TORRENT) throw IOException("This file is too big for a torrent file")
                    }
                    out.toByteArray()
                }
                c.disconnect()
                addTorrentFile(bytes, done)
            } catch (e: Throwable) {
                main.post { done(null, friendly(e)) }
            }
        }
    }

    // ---- control ----

    private fun startHttp(d: Dl) {
        d.error = ""
        d.state = Dl.QUEUED
        val job = HttpJob(d, partsDir) { item, err -> httpEnded(item, err) }
        jobs[d.id] = job
        pool.execute {
            if (job.stop) return@execute
            d.state = Dl.RUNNING
            changed()
            job.run()
        }
    }

    private fun startTorrent(d: Dl) {
        d.error = ""
        d.state = Dl.RUNNING
        d.phase = "Starting"
        torrentPool.execute { runTorrent(d) }
    }

    private fun runTorrent(d: Dl) {
        try {
            d.state = Dl.RUNNING
            engine().resume(d)
            changed()
        } catch (e: Throwable) {
            d.state = Dl.FAILED
            d.error = e.message ?: "The torrent could not start"
            d.finished = System.currentTimeMillis()
            changed()
        }
    }

    fun pause(d: Dl) {
        if (d.state != Dl.QUEUED && d.state != Dl.RUNNING) return
        d.state = Dl.PAUSED
        d.speed = 0
        if (d.torrent) torrentPool.execute { runCatching { torrents?.pause(d) } }
        else jobs.remove(d.id)?.let { it.keep = true; it.stop = true }
        changed()
    }

    /** Also used for "Retry" after a failure. */
    fun resume(d: Dl) {
        if (d.state != Dl.PAUSED && d.state != Dl.FAILED) return
        d.speed = 0
        if (d.torrent) startTorrent(d) else startHttp(d)
        ensureService()
        changed()
    }

    fun cancel(d: Dl) {
        if (d.state == Dl.DONE || d.state == Dl.CANCELED) return
        d.state = Dl.CANCELED
        d.finished = System.currentTimeMillis()
        d.speed = 0
        if (d.torrent) {
            torrentPool.execute {
                runCatching { torrents?.drop(d, true) }
                if (d.torrentFile.isNotEmpty()) File(d.torrentFile).delete()
            }
        } else {
            jobs.remove(d.id)?.let { it.keep = false; it.stop = true }
            File(partsDir, d.id + ".part").delete()
        }
        changed()
    }

    /** Takes a record off the list. The saved file is deleted only when [deleteFile] is true. */
    fun remove(d: Dl, deleteFile: Boolean) {
        if (d.state == Dl.QUEUED || d.state == Dl.RUNNING || d.state == Dl.PAUSED) cancel(d)
        items.remove(d)
        if (d.torrent && d.torrentFile.isNotEmpty()) File(d.torrentFile).delete()
        if (deleteFile && d.out.isNotEmpty() && !d.out.startsWith(DlExport.FOLDER)) {
            runCatching {
                if (d.out.startsWith("content://")) app.contentResolver.delete(Uri.parse(d.out), null, null)
                else File(d.out).delete()
            }
        }
        changed()
    }

    fun clearHistory() {
        items.filter { it.state == Dl.DONE || it.state == Dl.FAILED || it.state == Dl.CANCELED }.forEach { remove(it, false) }
    }

    // ---- results ----

    private fun friendly(e: Throwable): String = when (e) {
        is UnknownHostException -> "No internet, or the site could not be found"
        is SocketTimeoutException -> "The connection timed out. Tap retry."
        is SSLException -> "The secure connection failed"
        else -> e.message ?: e.javaClass.simpleName
    }

    private fun httpEnded(d: Dl, err: Throwable?) {
        jobs.remove(d.id)
        d.speed = 0
        if (err == null) {
            d.phase = "Saving"
            try {
                d.out = DlExport.exportFile(app, File(partsDir, d.id + ".part"), d.name, d.mime)
                d.done = d.total
                d.state = Dl.DONE
                d.finished = System.currentTimeMillis()
                d.phase = ""
                changed()
                DlNotify.done(app, d)
            } catch (e: Throwable) {
                d.state = Dl.FAILED
                d.error = "The file could not be saved: " + (e.message ?: "")
                d.finished = System.currentTimeMillis()
                d.phase = ""
                changed()
            }
            return
        }
        if (err is HttpJob.StopException) {
            if (d.state == Dl.CANCELED) File(partsDir, d.id + ".part").delete()
            changed()
            return
        }
        d.state = Dl.FAILED
        d.error = friendly(err)
        d.finished = System.currentTimeMillis()
        changed()
    }

    private fun finishTorrent(d: Dl) {
        if (d.saving) return
        d.saving = true
        d.phase = "Saving"
        torrentPool.execute {
            try {
                val e = engine()
                e.drop(d, false)
                d.out = DlExport.exportTorrent(app, e.saveDir, d.name)
                if (d.torrentFile.isNotEmpty()) File(d.torrentFile).delete()
                d.done = d.total
                d.state = Dl.DONE
                d.finished = System.currentTimeMillis()
                d.speed = 0
                d.phase = ""
                changed()
                DlNotify.done(app, d)
            } catch (e: Throwable) {
                d.state = Dl.FAILED
                d.error = "The files could not be saved: " + (e.message ?: "")
                d.finished = System.currentTimeMillis()
                d.phase = ""
                changed()
            } finally {
                d.saving = false
            }
        }
    }

    /** Called once a second by the service while something runs. */
    fun tick() {
        val now = SystemClock.elapsedRealtime()
        for (d in items) {
            if (d.state != Dl.RUNNING && d.state != Dl.QUEUED) { last.remove(d.id); continue }
            if (d.torrent) {
                if (d.saving) continue
                val e = torrents ?: continue
                try { if (e.update(d)) finishTorrent(d) } catch (_: Throwable) { }
            } else {
                val before = last[d.id]
                if (before != null && now > before.second) {
                    val instant = (d.done - before.first) * 1000 / (now - before.second)
                    d.speed = if (d.speed == 0L) instant else (d.speed * 6 / 10 + instant * 4 / 10)
                }
                last[d.id] = d.done to now
            }
        }
        if (now - saved > 3000) { saved = now; store.save(items) }
        main.post { listeners.forEach { it.run() } }
        // The engine is closed only after it has been idle for a while, and on the same thread that
        // starts torrents, so it can never be closed while a torrent is being added.
        if (torrents != null && now - torrentUsed > IDLE_MS) {
            torrentPool.execute {
                val idle = items.none { it.torrent && (it.state == Dl.QUEUED || it.state == Dl.RUNNING || it.state == Dl.PAUSED) }
                if (idle && SystemClock.elapsedRealtime() - torrentUsed > IDLE_MS) {
                    torrents?.shutdown()
                    torrents = null
                }
            }
        }
    }

    fun totalSpeed() = items.filter { it.state == Dl.RUNNING }.sumOf { it.speed }

    // ---- opening ----

    private fun uriOf(context: Context, d: Dl): Uri? {
        if (d.out.isEmpty() || d.out.startsWith(DlExport.FOLDER)) return null
        if (d.out.startsWith("content://")) return Uri.parse(d.out)
        val file = File(d.out)
        if (!file.exists()) return null
        return FileProvider.getUriForFile(context, context.packageName + ".share", file)
    }

    fun open(activity: Activity, d: Dl) {
        if (d.out.startsWith(DlExport.FOLDER)) {
            activity.message("Saved in " + d.out.removePrefix(DlExport.FOLDER))
            return
        }
        val uri = uriOf(activity, d)
        if (uri == null) { activity.message("The file is not on the phone any more"); return }
        val type = d.mime.ifEmpty { DlExport.mimeOf(d.name) }
        // Videos and songs play inside Nova Player itself.
        if (DlLogic.group(d.name, d.mime) in setOf("video", "audio")) {
            activity.startActivity(Intent(activity, PlayerActivity::class.java).setData(uri))
            return
        }
        try {
            activity.startActivity(Intent.createChooser(
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), d.name))
        } catch (e: Exception) {
            activity.message("No app on this phone can open this file")
        }
    }

    fun share(activity: Activity, d: Dl) {
        val uri = uriOf(activity, d)
        if (uri == null) { activity.message("Nothing to share for this item"); return }
        val type = d.mime.ifEmpty { DlExport.mimeOf(d.name) }
        activity.startActivity(Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), d.name))
    }

    /** The picture shown for a finished file; null when there is nothing to draw. */
    fun thumbnailUri(context: Context, d: Dl): Uri? = if (d.state == Dl.DONE) uriOf(context, d) else null

    private const val MAX_TORRENT = 10 * 1024 * 1024
    private const val IDLE_MS = 30_000L
}
