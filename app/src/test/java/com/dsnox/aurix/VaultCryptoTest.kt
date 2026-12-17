package com.dsnox.aurix

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import javax.crypto.KeyGenerator

class VaultCryptoTest {
    private val key = KeyGenerator.getInstance("AES").run { init(256); generateKey() }
    private val data = ByteArray(5000) { (it * 7 % 251).toByte() }

    private fun sealed(): Pair<File, ByteArray> {
        val file = File.createTempFile("vault", ".enc").apply { deleteOnExit() }
        val hash = file.outputStream().use {
            VaultCrypto.encrypt(ByteArrayInputStream(data), it, key, data.size.toLong(), 1024)
        }
        return file to hash
    }

    @Test fun roundTripAndSeek() {
        val (file, hash) = sealed()
        VaultCrypto.Reader(file, key).use { r ->
            val out = ByteArrayOutputStream()
            assertArrayEquals(hash, r.copyTo(out))
            assertArrayEquals(data, out.toByteArray())
            val part = ByteArray(10)
            assertEquals(10, r.read(3000, part, 0, 10))
            assertArrayEquals(data.copyOfRange(3000, 3010), part)
            assertEquals(-1, r.read(5000, part, 0, 10))
        }
    }

    @Test(expected = Exception::class) fun changedByteIsDetected() {
        val (file, _) = sealed()
        RandomAccessFile(file, "rw").use { it.seek(100); val b = it.read(); it.seek(100); it.write(b xor 1) }
        VaultCrypto.Reader(file, key).use { it.copyTo(null) }
    }

    @Test(expected = Exception::class) fun truncatedFileIsRejected() {
        val (file, _) = sealed()
        RandomAccessFile(file, "rw").use { it.setLength(file.length() - 1) }
        VaultCrypto.Reader(file, key).close()
    }

    @Test(expected = Exception::class) fun shortSourceFails() {
        VaultCrypto.encrypt(ByteArrayInputStream(data), ByteArrayOutputStream(), key, data.size + 1L, 1024)
    }
}
