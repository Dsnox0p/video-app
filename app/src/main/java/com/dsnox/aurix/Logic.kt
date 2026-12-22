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

    /** Milliseconds of ad-free time left; moving the phone clock back cannot extend it. */
    fun adFreeLeft(now: Long, elapsed: Long, until: Long, start: Long, length: Long): Long {
        val byClock = until - now
        val byUptime = if (elapsed >= start) length - (elapsed - start) else byClock
        return minOf(byClock, byUptime, length).coerceAtLeast(0)
    }

    /** One 2048 move on a 4x4 board. direction: 0 left, 1 right, 2 up, 3 down. Returns board and points. */
    fun slide(board: IntArray, direction: Int): Pair<IntArray, Int> {
        val next = board.copyOf()
        var gained = 0
        for (line in 0..3) {
            val index = IntArray(4) { i ->
                when (direction) {
                    0 -> line * 4 + i
                    1 -> line * 4 + 3 - i
                    2 -> i * 4 + line
                    else -> (3 - i) * 4 + line
                }
            }
            val values = index.map { board[it] }.filter { it != 0 }
            val out = mutableListOf<Int>()
            var i = 0
            while (i < values.size) {
                if (i + 1 < values.size && values[i] == values[i + 1]) {
                    out += values[i] * 2
                    gained += values[i] * 2
                    i += 2
                } else out += values[i++]
            }
            for (j in 0..3) next[index[j]] = out.getOrElse(j) { 0 }
        }
        return next to gained
    }

    /** "720p", "1080p": the shorter side of the picture, or empty when unknown. */
    fun resolution(width: Int, height: Int): String {
        val side = minOf(width, height)
        return if (side > 0) "${side}p" else ""
    }

    fun folderName(path: String): String = path.substringBeforeLast('/', "").substringAfterLast('/').ifEmpty { "Storage" }

    /** App open ads: only after really being away, not too often, and not with a stale ad. */
    fun appOpenAllowed(away: Long, sinceShown: Long, adAge: Long, minAway: Long, gap: Long): Boolean =
        away >= minAway && sinceShown >= gap && adAge < 4 * 60 * 60_000L

    /** The software boost for 0 to 100 percent, in millibels; 100 percent is 1200 (about 12 dB). */
    fun boostMillibels(percent: Int): Int = percent.coerceIn(0, 100) * 12

    /** A band level from a -1..1 amount, scaled to what the phone's equalizer allows. */
    fun bandLevel(fraction: Float, min: Int, max: Int): Int {
        val f = fraction.coerceIn(-1f, 1f)
        return if (f >= 0f) (f * max).toInt() else (-f * min).toInt()
    }

    /** The four DJ sound shapes, five points each from the lowest to the highest band. */
    val DJ_CURVES = listOf(
        floatArrayOf(-0.1f, 0.1f, 0.4f, 0.5f, 0.1f),   // Vocals
        floatArrayOf(0.6f, 0.4f, 0f, -0.1f, 0f),       // Bass
        floatArrayOf(0.1f, 0.2f, 0.1f, 0f, -0.1f),     // Smooth
        floatArrayOf(0.9f, 0.6f, 0.1f, -0.2f, -0.2f),  // Low end
    )

    /** The value of a five-point curve for band [index] out of [count] bands, with a straight line between points. */
    fun curveAt(curve: FloatArray, index: Int, count: Int): Float {
        if (count <= 1) return curve[0]
        val at = index.toFloat() / (count - 1) * (curve.size - 1)
        val low = at.toInt().coerceIn(0, curve.size - 1)
        val high = (low + 1).coerceAtMost(curve.size - 1)
        return curve[low] + (curve[high] - curve[low]) * (at - low)
    }
}
