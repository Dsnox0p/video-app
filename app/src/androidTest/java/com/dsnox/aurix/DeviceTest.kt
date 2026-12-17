package com.dsnox.aurix

import android.content.ContentValues
import android.provider.MediaStore
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

/** Runs on an emulator: real Android Keystore, MediaStore and screens. */
@RunWith(AndroidJUnit4::class)
class DeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val data = ByteArray(3_000_000) { (it % 253).toByte() }

    private fun video(name: String) = context.contentResolver.insert(
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
        ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/AurixTest/")
        })!!.also { uri -> context.contentResolver.openOutputStream(uri)!!.use { it.write(data) } }

    @Test fun vaultEncryptsAndRestores() {
        val vault = Vault(context)
        val source = video("vault-test.mp4")
        val item = vault.add(source) {}
        context.contentResolver.delete(source, null, null)
        assertEquals("vault-test.mp4", vault.items().single { it.id == item.id }.name)
        val out = ByteArrayOutputStream()
        vault.reader(item).use { it.copyTo(out) }
        assertArrayEquals(data, out.toByteArray())
        assertEquals("Movies/AurixTest/", vault.restoreOriginal(item) {})
        assertTrue(vault.items().none { it.id == item.id })
    }

    @Test fun pinLocksAfterFiveWrongTries() {
        val vault = Vault(context)
        vault.setPin("1234")
        assertTrue(vault.checkPin("1234"))
        repeat(5) { assertFalse(vault.checkPin("0000")) }
        assertFalse(vault.checkPin("1234"))
        assertTrue(vault.waitSeconds() > 0)
    }

    @Test fun walletRejectsEditsAndSpendsCorrectly() {
        val prefs = context.getSharedPreferences("wallet", 0)
        prefs.edit().clear().commit()
        val wallet = Wallet(context)
        assertFalse(wallet.buyAdFree())
        repeat(5) { wallet.reward() }
        assertEquals(50, wallet.balance())
        assertFalse(wallet.buyTheme("forest", 100))
        assertTrue(wallet.buyAdFree())
        assertEquals(0, wallet.balance())
        assertTrue(wallet.adFreeLeft() > 29 * 60_000)
        repeat(10) { wallet.reward() }
        assertTrue(wallet.buyTheme("forest", 100))
        assertTrue(wallet.owns("forest"))
        prefs.edit().putString("data", prefs.getString("data", "")!!.replace("10", "99999")).commit()
        assertEquals(0, wallet.balance())
    }

    @Test fun everyScreenOpens() {
        listOf(HomeActivity::class.java, MainActivity::class.java, MusicActivity::class.java,
            VaultActivity::class.java, ThemesActivity::class.java, CoinsActivity::class.java,
            SettingsActivity::class.java, FilesActivity::class.java, GameActivity::class.java,
        ).forEach { screen -> ActivityScenario.launch(screen).use { Thread.sleep(1500) } }
    }
}
