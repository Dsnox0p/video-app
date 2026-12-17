package com.dsnox.aurix

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/**
 * Copies a video's AAC sound into an .m4a file without re-encoding.
 * Android has no built-in MP3 encoder, so MP3 output is not offered.
 */
object AudioExtractor {
    fun extract(context: Context, source: Uri, name: String): String {
        val temp = File(context.cacheDir, "extract.m4a")
        try {
            copy(context, source, temp)
            publish(context, temp, "$name.m4a")
            return "Music/NovaPlayer"
        } finally {
            temp.delete()
        }
    }

    private fun copy(context: Context, source: Uri, target: File) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, source, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw IOException("Is video mein awaaz nahi hai")
            val format = extractor.getTrackFormat(track)
            if (format.getString(MediaFormat.KEY_MIME) != MediaFormat.MIMETYPE_AUDIO_AAC) {
                throw IOException("Is video ki audio AAC nahi hai, abhi support nahi")
            }
            extractor.selectTrack(track)
            val muxer = MediaMuxer(target.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                val out = muxer.addTrack(format)
                muxer.start()
                val size = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE))
                    format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0
                val buffer = ByteBuffer.allocate(maxOf(size, 1 shl 20))
                val info = MediaCodec.BufferInfo()
                while (true) {
                    val n = extractor.readSampleData(buffer, 0)
                    if (n < 0) break
                    info.set(0, n, extractor.sampleTime, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                    muxer.writeSampleData(out, buffer, info)
                    extractor.advance()
                }
                muxer.stop()
            } finally {
                muxer.release()
            }
        } finally {
            extractor.release()
        }
    }

    private fun publish(context: Context, file: File, name: String) {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/NovaPlayer/")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("File nahi ban paayi")
            try {
                resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
                resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "NovaPlayer")
            dir.mkdirs()
            var target = File(dir, name)
            if (target.exists()) target = File(dir, "${System.currentTimeMillis()}_$name")
            file.copyTo(target)
            MediaScannerConnection.scanFile(context, arrayOf(target.path), null, null)
        }
    }
}
