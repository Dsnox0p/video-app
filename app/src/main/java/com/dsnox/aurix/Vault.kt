package com.dsnox.aurix

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class VaultItem(
    val id: String, val name: String, val folder: String, val mime: String,
    val size: Long, val hash: String, val key: SecretKey,
    val duration: Long = 0, val height: Int = 0,
)

/** A picture of one frame plus the video's length and height; all optional. */
internal class Probe(val jpeg: ByteArray?, val duration: Long, val height: Int)

/** Encrypted videos in app-private storage. Names and per-file keys are sealed with a Keystore key. */
class Vault(private val context: Context) {
    private val dir = File(context.filesDir, "vault").apply { mkdirs() }
    private val prefs = context.getSharedPreferences("vault", Context.MODE_PRIVATE)

    private fun file(id: String) = File(dir, "$id.enc")
    private fun meta(id: String) = File(dir, "$id.meta")

    // ---- PIN ----
    val hasPin get() = prefs.contains("pin")

    private fun pinHash(pin: String, salt: ByteArray) = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        .generateSecret(PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)).encoded

    fun setPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit().putString("salt", b64(salt)).putString("pin", b64(pinHash(pin, salt)))
            .putInt("fails", 0).putLong("wait", 0).apply()
    }

    /** Seconds the user still has to wait after too many wrong PINs. */
    fun waitSeconds() = ((prefs.getLong("wait", 0) - System.currentTimeMillis()) / 1000).coerceIn(0, 300)

    fun checkPin(pin: String): Boolean {
        if (waitSeconds() > 0) return false
        val ok = MessageDigest.isEqual(pinHash(pin, unb64(prefs.getString("salt", "")!!)),
            unb64(prefs.getString("pin", "")!!))
        val fails = if (ok) 0 else prefs.getInt("fails", 0) + 1
        prefs.edit().putInt("fails", fails)
            .putLong("wait", if (fails >= 5) System.currentTimeMillis() + 60_000 else 0).apply()
        return ok
    }

    // ---- Keys and metadata ----
    private fun master(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("aurix_vault", null) as SecretKey?)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder("aurix_vault",
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
            generateKey()
        }
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)

    private fun writeMeta(item: VaultItem) {
        val json = JSONObject().put("name", item.name).put("folder", item.folder).put("mime", item.mime)
            .put("size", item.size).put("hash", item.hash).put("key", b64(item.key.encoded))
            .put("dur", item.duration).put("h", item.height)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, master()) }
        val sealed = cipher.doFinal(json.toString().toByteArray())
        val part = File(dir, "${item.id}.meta.part")
        FileOutputStream(part).use {
            it.write(cipher.iv.size)
            it.write(cipher.iv)
            it.write(sealed)
            it.fd.sync()
        }
        if (!part.renameTo(meta(item.id))) throw IOException("Could not save vault record")
    }

    private fun readMeta(id: String): VaultItem {
        val bytes = meta(id).readBytes()
        val n = bytes[0].toInt()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, master(), GCMParameterSpec(128, bytes, 1, n))
        val j = JSONObject(String(cipher.doFinal(bytes, 1 + n, bytes.size - 1 - n)))
        return VaultItem(id, j.getString("name"), j.getString("folder"), j.getString("mime"),
            j.getLong("size"), j.getString("hash"), SecretKeySpec(unb64(j.getString("key")), "AES"),
            j.optLong("dur"), j.optInt("h"))
    }

    fun item(id: String): VaultItem? = runCatching { readMeta(id) }.getOrNull()

    fun items(): List<VaultItem> = dir.listFiles().orEmpty().filter { it.name.endsWith(".meta") }
        .mapNotNull { item(it.name.removeSuffix(".meta")) }.filter { file(it.id).exists() }
        .sortedBy { it.name.lowercase() }

    /** Removes leftovers of an interrupted move. Originals are only deleted after the record is saved. */
    fun cleanUp() {
        dir.listFiles().orEmpty().forEach {
            val orphan = (it.name.endsWith(".enc") || it.name.endsWith(".thumb") || it.name.endsWith(".nothumb")) &&
                !meta(it.name.substringBefore('.')).exists()
            if (it.name.endsWith(".part") || orphan) it.delete()
        }
    }

    fun reader(item: VaultItem) = VaultCrypto.Reader(file(item.id), item.key)

    // ---- Thumbnails: small pictures, encrypted with the video's own key like everything else ----
    private fun thumbFile(id: String) = File(dir, "$id.thumb")

    private fun probe(setup: (MediaMetadataRetriever) -> Unit): Probe {
        val retriever = MediaMetadataRetriever()
        return try {
            setup(retriever)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val frame = retriever.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0)
            val jpeg = frame?.let {
                val width = 320
                val tall = (it.height * width / it.width.coerceAtLeast(1)).coerceAtLeast(1)
                val small = Bitmap.createScaledBitmap(it, width, tall, true)
                ByteArrayOutputStream().also { out -> small.compress(Bitmap.CompressFormat.JPEG, 80, out) }.toByteArray()
            }
            Probe(jpeg, duration, height)
        } catch (e: Exception) {
            Probe(null, 0, 0)
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun saveThumb(id: String, key: SecretKey, jpeg: ByteArray) {
        val part = File(dir, "$id.thumb.part")
        try {
            FileOutputStream(part).use { out ->
                VaultCrypto.encrypt(ByteArrayInputStream(jpeg), out, key, jpeg.size.toLong())
                out.fd.sync()
            }
            if (!part.renameTo(thumbFile(id))) part.delete()
        } catch (e: Exception) {
            part.delete()
        }
    }

    /** The decrypted thumbnail (JPEG bytes), or null when there is none. */
    fun thumb(item: VaultItem): ByteArray? {
        val file = thumbFile(item.id)
        if (!file.exists()) return null
        return runCatching {
            ByteArrayOutputStream().also { out -> VaultCrypto.Reader(file, item.key).use { it.copyTo(out) } }.toByteArray()
        }.getOrNull()
    }

    /** Videos moved in by older versions have no thumbnail yet: make one from the encrypted copy. */
    fun backfill(item: VaultItem): VaultItem {
        if (item.mime.startsWith("audio") || thumbFile(item.id).exists() || File(dir, "${item.id}.nothumb").exists()) return item
        val found = reader(item).use { r ->
            probe {
                it.setDataSource(object : MediaDataSource() {
                    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int) =
                        r.read(position, buffer, offset, size)
                    override fun getSize() = r.length
                    override fun close() {}
                })
            }
        }
        if (found.jpeg == null) {
            File(dir, "${item.id}.nothumb").createNewFile()
            return item
        }
        saveThumb(item.id, item.key, found.jpeg)
        if (found.duration <= 0 && found.height <= 0) return item
        return VaultItem(item.id, item.name, item.folder, item.mime, item.size, item.hash, item.key,
            found.duration, found.height).also { writeMeta(it) }
    }

    // ---- Move in ----
    /** Encrypts and verifies a copy. The original is not touched here. */
    fun add(source: Uri, progress: (Int) -> Unit): VaultItem {
        val resolver = context.contentResolver
        val columns = mutableListOf(MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.MIME_TYPE)
        if (Build.VERSION.SDK_INT >= 29) columns += MediaStore.Video.Media.RELATIVE_PATH
        var name = "video.mp4"
        var mime = "video/mp4"
        var folder = ""
        resolver.query(source, columns.toTypedArray(), null, null, null)?.use {
            if (it.moveToFirst()) {
                name = it.getString(0) ?: name
                mime = it.getString(1) ?: mime
                if (columns.size > 2) folder = it.getString(2) ?: ""
            }
        }
        val size = resolver.openFileDescriptor(source, "r")?.use { it.statSize } ?: -1
        if (size <= 0) throw IOException("Could not read the videos")
        if (dir.usableSpace < size + size / 1000 + 50L * 1024 * 1024) {
            throw IOException("The phone is low on storage")
        }
        val look = if (mime.startsWith("video")) probe { it.setDataSource(context, source) } else Probe(null, 0, 0)
        val id = UUID.randomUUID().toString()
        val part = File(dir, "$id.enc.part")
        val key = KeyGenerator.getInstance("AES").run { init(256); generateKey() }
        try {
            val hash = resolver.openInputStream(source)!!.use { input ->
                FileOutputStream(part).use { out ->
                    VaultCrypto.encrypt(input, out, key, size) { progress((it * 50 / size).toInt()) }
                        .also { out.fd.sync() }
                }
            }
            val check = VaultCrypto.Reader(part, key).use { r ->
                r.copyTo(null) { progress(50 + (it * 50 / size).toInt()) }
            }
            if (!MessageDigest.isEqual(hash, check)) throw IOException("Verification failed")
            if (!part.renameTo(file(id))) throw IOException("Could not save the encrypted file")
            val item = VaultItem(id, name, folder, mime, size, b64(hash), key, look.duration, look.height)
            writeMeta(item)
            look.jpeg?.let { saveThumb(id, key, it) }
            return item
        } catch (e: Exception) {
            part.delete()
            file(id).delete()
            meta(id).delete()
            throw e
        }
    }

    fun remove(id: String) {
        meta(id).delete()
        file(id).delete()
        thumbFile(id).delete()
        File(dir, "$id.nothumb").delete()
    }

    // ---- Restore ----
    private fun verify(item: VaultItem, input: InputStream) {
        val hash = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            hash.update(buffer, 0, n)
        }
        if (b64(hash.digest()) != item.hash) throw IOException("Restore check failed")
    }

    /** Writes the video to a place the user picked, checks it, and only then removes the vault copy. */
    fun restoreTo(item: VaultItem, target: Uri, progress: (Int) -> Unit) {
        val resolver = context.contentResolver
        resolver.openOutputStream(target, "w")!!.use { out ->
            reader(item).use { r -> r.copyTo(out) { progress((it * 100 / item.size).toInt()) } }
        }
        resolver.openInputStream(target)!!.use { verify(item, it) }
        remove(item.id)
    }

    /** Restores to the original folder, or to Movies/NovaPlayer if Android does not allow that folder. */
    fun restoreOriginal(item: VaultItem, progress: (Int) -> Unit): String {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= 29) {
            val allowed = listOf("Movies/", "DCIM/", "Pictures/").any { item.folder.startsWith(it) }
            val folder = if (allowed) item.folder else "Movies/NovaPlayer/"
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, item.name)
                put(MediaStore.Video.Media.MIME_TYPE, item.mime)
                put(MediaStore.Video.Media.RELATIVE_PATH, folder)
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Could not create the file")
            try {
                resolver.openOutputStream(uri)!!.use { out ->
                    reader(item).use { r -> r.copyTo(out) { progress((it * 100 / item.size).toInt()) } }
                }
                resolver.openInputStream(uri)!!.use { verify(item, it) }
                val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                if (resolver.update(uri, done, null, null) < 1) throw IOException("Could not save the file")
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            remove(item.id)
            return folder
        }
        @Suppress("DEPRECATION")
        val movies = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "NovaPlayer")
        movies.mkdirs()
        var target = File(movies, item.name)
        if (target.exists()) target = File(movies, "${System.currentTimeMillis()}_${item.name}")
        try {
            target.outputStream().use { out ->
                reader(item).use { r -> r.copyTo(out) { progress((it * 100 / item.size).toInt()) } }
                out.fd.sync()
            }
            target.inputStream().use { verify(item, it) }
        } catch (e: Exception) {
            target.delete()
            throw e
        }
        MediaScannerConnection.scanFile(context, arrayOf(target.path), null, null)
        remove(item.id)
        return "Movies/NovaPlayer/"
    }
}
