package com.dsnox.aurix

import java.io.Closeable
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-256-GCM file format with independently authenticated chunks, so a video can be
 * played and seeked without ever writing plain data to disk. Every file must use its own new key:
 * the chunk number is the IV. No Android classes here, so it is unit tested on the JVM.
 */
object VaultCrypto {
    private const val MAGIC = 0x41555831 // "AUX1"
    private const val HEADER = 16
    private const val TAG = 16
    const val CHUNK = 1 shl 20

    private fun header(length: Long, chunk: Int) =
        ByteBuffer.allocate(HEADER).putInt(MAGIC).putLong(length).putInt(chunk).array()

    private fun cipher(mode: Int, key: SecretKey, header: ByteArray, index: Long): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, key, GCMParameterSpec(128, ByteBuffer.allocate(12).putInt(0).putLong(index).array()))
            updateAAD(header)
            updateAAD(ByteBuffer.allocate(8).putLong(index).array())
        }

    /** Encrypts exactly length bytes and returns the SHA-256 of the plain data. */
    fun encrypt(
        input: InputStream, output: OutputStream, key: SecretKey, length: Long,
        chunk: Int = CHUNK, progress: (Long) -> Unit = {},
    ): ByteArray {
        val header = header(length, chunk)
        output.write(header)
        val hash = MessageDigest.getInstance("SHA-256")
        val data = DataInputStream(input)
        val buffer = ByteArray(chunk)
        var done = 0L
        var index = 0L
        while (done < length) {
            val n = minOf(chunk.toLong(), length - done).toInt()
            data.readFully(buffer, 0, n)
            hash.update(buffer, 0, n)
            output.write(cipher(Cipher.ENCRYPT_MODE, key, header, index++).doFinal(buffer, 0, n))
            done += n
            progress(done)
        }
        if (input.read() != -1) throw IOException("File changed while it was being read")
        output.flush()
        return hash.digest()
    }

    class Reader(file: File, private val key: SecretKey) : Closeable {
        private val raf = RandomAccessFile(file, "r")
        private val header = ByteArray(HEADER)
        val length: Long
        private val chunk: Int
        private var cached = -1L
        private var plain = ByteArray(0)

        init {
            try {
                raf.readFully(header)
                val b = ByteBuffer.wrap(header)
                if (b.int != MAGIC) throw IOException("Not a vault file")
                length = b.long
                chunk = b.int
                if (length < 0 || chunk <= 0 || chunk > 8 * CHUNK) throw IOException("Damaged header")
                val chunks = (length + chunk - 1) / chunk
                if (raf.length() != HEADER + length + chunks * TAG) throw IOException("File is incomplete")
            } catch (e: Exception) {
                raf.close()
                throw e
            }
        }

        /** Reads up to size bytes at position; returns -1 at the end. */
        fun read(position: Long, target: ByteArray, offset: Int, size: Int): Int {
            if (position >= length) return -1
            val index = position / chunk
            if (index != cached) {
                val start = index * chunk
                val sealed = ByteArray(minOf(chunk.toLong(), length - start).toInt() + TAG)
                raf.seek(HEADER + index * (chunk + TAG))
                raf.readFully(sealed)
                plain = cipher(Cipher.DECRYPT_MODE, key, header, index).doFinal(sealed)
                cached = index
            }
            val from = (position % chunk).toInt()
            val n = minOf(size, plain.size - from)
            System.arraycopy(plain, from, target, offset, n)
            return n
        }

        /** Decrypts everything into output (or only checks it) and returns the SHA-256. */
        fun copyTo(output: OutputStream?, progress: (Long) -> Unit = {}): ByteArray {
            val hash = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            var position = 0L
            while (position < length) {
                val n = read(position, buffer, 0, buffer.size)
                hash.update(buffer, 0, n)
                output?.write(buffer, 0, n)
                position += n
                progress(position)
            }
            return hash.digest()
        }

        override fun close() = raf.close()
    }
}
