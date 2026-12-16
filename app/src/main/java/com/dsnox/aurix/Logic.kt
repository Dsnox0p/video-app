package com.dsnox.aurix

import java.util.Locale

/** Pure functions, kept free of Android classes so they can be unit tested. */
object Logic {
    fun time(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
        else String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
    }

    fun size(bytes: Long): String = when {
        bytes >= 1L shl 30 -> String.format(Locale.ROOT, "%.2f GB", bytes / (1L shl 30).toDouble())
        bytes >= 1L shl 20 -> String.format(Locale.ROOT, "%.1f MB", bytes / (1L shl 20).toDouble())
        else -> "${bytes / 1024} KB"
    }

    /** Position to remember: a video watched to the last 5 seconds starts again from 0. */
    fun resumePosition(position: Long, duration: Long): Long =
        if (duration > 0 && duration - position < 5000) 0 else position.coerceAtLeast(0)

    private val stamp = Regex("""(\d{1,2}):(\d{2}):(\d{2})([,.])(\d{3})""")

    /** Moves every SRT/VTT timestamp on timing lines by offsetMs (positive = subtitles appear later). */
    fun shiftSubtitles(text: String, offsetMs: Long): String = text.lineSequence().joinToString("\n") { line ->
        if (!line.contains("-->")) line else stamp.replace(line) { m ->
            val (h, min, s, sep, ms) = m.destructured
            val t = ((h.toLong() * 3600 + min.toLong() * 60 + s.toLong()) * 1000 + ms.toLong() + offsetMs)
                .coerceAtLeast(0)
            String.format(Locale.ROOT, "%02d:%02d:%02d%s%03d",
                t / 3600000, t / 60000 % 60, t / 1000 % 60, sep, t % 1000)
        }
    }

    /** Newest first, without duplicates, at most limit entries. */
    fun pushRecent(list: List<String>, item: String, limit: Int): List<String> =
        (listOf(item) + list.filter { it != item }).take(limit)
}
