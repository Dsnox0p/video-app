package com.dsnox.aurix

import android.content.Context
import org.libtorrent4j.SessionHandle
import org.libtorrent4j.SessionManager
import org.libtorrent4j.Sha1Hash
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.TorrentStatus
import android.util.Log
import java.io.File
import java.io.IOException

/**
 * Torrent downloads with libtorrent4j. libtorrent finds peers (trackers, DHT, peer exchange),
 * downloads the pieces from several peers at once and checks every piece against its hash.
 * Finished torrents are stopped, so the app does not keep uploading in the background.
 */
class TorrentEngine(private val context: Context) {
    private var manager: SessionManager? = null

    val saveDir: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "torrents").apply { mkdirs() }

    @Synchronized
    private fun session(): SessionManager {
        manager?.let { return it }
        try {
            val s = SessionManager()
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

    /**
     * Asks the session for the torrent's handle each time. A handle taken from an alert must not be kept:
     * it points into the alert, which is freed after the listener returns, and using it later crashes.
     */
    private fun find(d: Dl): TorrentHandle? {
        val s = manager ?: return null
        if (d.infoHash.length != 40) return null
        return try { s.find(Sha1Hash.parseHex(d.infoHash))?.takeIf { it.isValid } } catch (e: Throwable) { null }
    }

    fun pause(d: Dl) {
        find(d)?.pause()
    }

    fun resume(d: Dl) {
        val h = find(d)
        if (h != null) h.resume() else add(d)
    }

    /** Takes the torrent out of the session. The files are deleted only when asked. */
    fun drop(d: Dl, deleteFiles: Boolean) {
        val s = manager ?: return
        val h = find(d) ?: return
        Log.i(TAG, "removing a torrent")
        if (deleteFiles) s.remove(h, SessionHandle.DELETE_FILES) else s.remove(h)
    }

    /** Copies the live numbers into the record. Returns true when every wanted piece is downloaded. */
    fun update(d: Dl): Boolean {
        val h = find(d) ?: return false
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
        runCatching { s.stop() }
    }

    private companion object {
        const val TAG = "NOVATORRENT"
    }
}
