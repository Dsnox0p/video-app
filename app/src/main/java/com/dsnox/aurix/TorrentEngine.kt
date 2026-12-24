package com.dsnox.aurix

import android.content.Context
import org.libtorrent4j.AlertListener
import org.libtorrent4j.SessionHandle
import org.libtorrent4j.SessionManager
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.TorrentStatus
import org.libtorrent4j.alerts.AddTorrentAlert
import org.libtorrent4j.alerts.Alert
import android.util.Log
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Torrent downloads with libtorrent4j. libtorrent finds peers (trackers, DHT, peer exchange),
 * downloads the pieces from several peers at once and checks every piece against its hash.
 * Finished torrents are stopped, so the app does not keep uploading in the background.
 */
class TorrentEngine(private val context: Context) {
    private var manager: SessionManager? = null
    private val handles = ConcurrentHashMap<String, TorrentHandle>()

    val saveDir: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "torrents").apply { mkdirs() }

    @Synchronized
    private fun session(): SessionManager {
        manager?.let { return it }
        try {
            val s = SessionManager()
            s.addListener(object : AlertListener {
                override fun types(): IntArray? = null
                override fun alert(alert: Alert<*>) {
                    if (alert is AddTorrentAlert) {
                        val h = alert.handle()
                        if (h != null && h.isValid) handles[h.infoHash().toHex()] = h
                    }
                }
            })
            Log.i(TAG, "starting the session")
            s.start()
            Log.i(TAG, "session started")
            manager = s
            return s
        } catch (e: Throwable) {
            throw IOException("Torrents do not work on this phone")
        }
    }

    /** Reads a .torrent file. It throws when the file is not a real torrent. */
    fun read(file: File): TorrentInfo {
        session()
        try {
            Log.i(TAG, "reading " + file.name)
            return TorrentInfo(file).also { Log.i(TAG, "read ok: " + it.name()) }
        } catch (e: Throwable) {
            throw IOException("This is not a valid torrent file")
        }
    }

    /** Starts the torrent of a record. The record's link is a magnet, or it has a saved .torrent file. */
    fun add(d: Dl) {
        val s = session()
        if (d.torrentFile.isNotEmpty()) {
            val info = read(File(d.torrentFile))
            d.infoHash = info.infoHash().toHex()
            d.name = info.name()
            d.total = info.totalSize()
            d.totalPieces = info.numPieces()
            Log.i(TAG, "adding torrent file")
            s.download(info, saveDir, null, null, null, TorrentFlags.APPLY_IP_FILTER)
            Log.i(TAG, "torrent file added")
        } else {
            d.infoHash = DlLogic.magnetHash(d.url) ?: throw IOException("This magnet link is not valid")
            Log.i(TAG, "adding magnet")
            s.download(d.url, saveDir, TorrentFlags.APPLY_IP_FILTER)
            Log.i(TAG, "magnet added")
        }
    }

    fun pause(d: Dl) {
        handles[d.infoHash]?.takeIf { it.isValid }?.pause()
    }

    fun resume(d: Dl) {
        val h = handles[d.infoHash]
        if (h != null && h.isValid) h.resume() else add(d)
    }

    /** Takes the torrent out of the session. The files are deleted only when asked. */
    fun drop(d: Dl, deleteFiles: Boolean) {
        val h = handles.remove(d.infoHash) ?: return
        val s = manager ?: return
        if (!h.isValid) return
        Log.i(TAG, "removing a torrent")
        if (deleteFiles) s.remove(h, SessionHandle.DELETE_FILES) else s.remove(h)
    }

    /** Copies the live numbers into the record. Returns true when every wanted piece is downloaded. */
    fun update(d: Dl): Boolean {
        val h = handles[d.infoHash]?.takeIf { it.isValid } ?: return false
        val st = h.status()
        d.speed = st.downloadRate().toLong()
        d.seeds = st.numSeeds()
        d.leechers = (st.numPeers() - st.numSeeds()).coerceAtLeast(0)
        // Pieces we have are pieces whose hash was checked.
        d.pieces = st.numPieces()
        if (st.hasMetadata()) {
            d.total = st.totalWanted()
            d.done = st.totalWantedDone()
            if (d.totalPieces == 0) d.totalPieces = h.torrentFile()?.numPieces() ?: 0
            val n = st.name()
            if (!n.isNullOrEmpty()) d.name = n
        }
        d.phase = when (st.state()) {
            TorrentStatus.State.DOWNLOADING_METADATA -> "Getting file list from peers"
            TorrentStatus.State.CHECKING_FILES, TorrentStatus.State.CHECKING_RESUME_DATA -> "Checking pieces"
            else -> ""
        }
        return st.isFinished
    }

    /** Stops the engine when no torrent needs it any more. */
    @Synchronized
    fun shutdown() {
        val s = manager ?: return
        Log.i(TAG, "stopping the session")
        manager = null
        handles.clear()
        runCatching { s.stop() }
    }

    private companion object {
        const val TAG = "NOVATORRENT"
    }
}
