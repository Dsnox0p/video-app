package com.dsnox.aurix

import java.io.File
import java.nio.file.Files

/** One thing the cleaner found: a file, a folder, or a trashed item in MediaStore (then [uri] is set). */
class Junk(val path: String, val size: Long, val uri: String? = null, val kind: Kind = Kind.FILE) {
    enum class Kind { FILE, DIR, EMPTY_DIR, MEDIA }

    val key get() = uri ?: path
    val name get() = if (uri != null) path else File(path).name
}

/**
 * Looks through shared storage for junk and reports each find by category:
 * "bin" (recycle folders), "temp", "apk", "thumb", "zip" and "empty" (empty folders).
 * It never deletes anything. Plain Java files only, so it is unit tested on the JVM.
 */
class JunkScanner(private val root: File) {
    companion object {
        val BIN_DIRS = setOf(".recycle", ".trash", ".trashes", ".recyclebin", "recycle bin", "\$recycle.bin")
        val THUMB_DIRS = setOf(".thumbnails", ".thumbs", ".thumbcache", ".thumbnail")
        val ARCHIVES = setOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz")
        val TEMPORARY = setOf("tmp", "temp", "log", "dmp", "chk")

        /** Standard folders that must never be reported as "empty". */
        val KEEP = setOf("android", "dcim", "download", "downloads", "pictures", "movies", "music", "documents",
            "alarms", "notifications", "ringtones", "podcasts", "audiobooks", "recordings", "screenshots")

        /** Category of a file by its name, or null when it is not junk. */
        fun classify(fileName: String): String? {
            val n = fileName.lowercase()
            val extension = n.substringAfterLast('.', "")
            return when {
                n.startsWith(".thumbdata") -> "thumb"
                extension == "apk" -> "apk"
                extension in ARCHIVES -> "zip"
                extension in TEMPORARY || n.endsWith("~") -> "temp"
                else -> null
            }
        }

        fun sizeOf(file: File): Long =
            if (file.isFile) file.length() else file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private var visited = 0

    /**
     * [progress] gets the folder being looked at and a 0..1 guess of how far along the scan is.
     * [found] gets (category, item). [cancelled] is polled often so the screen can stop a scan.
     */
    fun scan(cancelled: () -> Boolean, progress: (String, Float) -> Unit, found: (String, Junk) -> Unit) {
        val top = root.listFiles().orEmpty()
        val empties = mutableListOf<File>()
        top.forEachIndexed { i, entry ->
            if (cancelled()) return
            progress(entry.path, i / top.size.coerceAtLeast(1).toFloat())
            visit(entry, 1, empties, cancelled, progress, found)
        }
        empties.forEach { found("empty", Junk(it.path, 0, kind = Junk.Kind.EMPTY_DIR)) }
        progress(root.path, 1f)
    }

    private fun link(file: File) = runCatching { Files.isSymbolicLink(file.toPath()) }.getOrDefault(true)

    /** Returns true when [entry] is a folder that holds no files at all (only empty folders, or nothing). */
    private fun visit(entry: File, depth: Int, empties: MutableList<File>, cancelled: () -> Boolean,
                      progress: (String, Float) -> Unit, found: (String, Junk) -> Unit): Boolean {
        if (cancelled() || link(entry)) return false
        if (!entry.isDirectory) {
            classify(entry.name)?.let { found(it, Junk(entry.path, entry.length())) }
            return false
        }
        val name = entry.name.lowercase()
        // Other apps' private folders cannot be read, and are not ours to clean.
        if (depth == 1 && name == "android") return false
        if (name in BIN_DIRS || name.startsWith(".trash")) {
            found("bin", Junk(entry.path, sizeOf(entry), kind = Junk.Kind.DIR))
            return false
        }
        if (name in THUMB_DIRS) {
            found("thumb", Junk(entry.path, sizeOf(entry), kind = Junk.Kind.DIR))
            return false
        }
        if (depth > 24) return false
        if (++visited % 50 == 0) progress(entry.path, -1f)
        val kids = entry.listFiles() ?: return false
        val mark = empties.size
        var allEmpty = true
        for (kid in kids) {
            if (!visit(kid, depth + 1, empties, cancelled, progress, found)) allEmpty = false
        }
        if (!allEmpty) return false
        // Every child is an empty folder: report this folder instead of each child.
        while (empties.size > mark) empties.removeAt(empties.size - 1)
        if (depth > 1 || name !in KEEP) empties += entry
        return true
    }
}
