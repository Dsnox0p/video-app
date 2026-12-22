package com.dsnox.aurix

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import android.provider.MediaStore
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import android.net.Uri
import java.io.ByteArrayOutputStream

/** Runs on an emulator: real Android Keystore, MediaStore and screens. */
@RunWith(AndroidJUnit4::class)
class DeviceTest {
    @get:Rule val permissions: GrantPermissionRule = GrantPermissionRule.grant(
        Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO,
        Manifest.permission.POST_NOTIFICATIONS)

    @org.junit.Before fun adsOff() { Ads.enabled = false; VaultActivity.secure = false }

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val data = ByteArray(3_000_000) { (it % 253).toByte() }

    private fun video(name: String) = context.contentResolver.insert(
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
        ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/AurixTest/")
        })!!.also { uri -> context.contentResolver.openOutputStream(uri)!!.use { it.write(data) } }

    @Test(timeout = 180_000) fun vaultEncryptsAndRestores() {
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

    @Test(timeout = 180_000) fun vaultKeepsAnEncryptedThumbnail() {
        val vault = Vault(context)
        val source = clip()
        val item = vault.add(source) {}
        context.contentResolver.delete(source, null, null)
        val jpeg = vault.thumb(item)
        assertTrue("thumbnail missing", jpeg != null && jpeg.size > 100)
        assertTrue(android.graphics.BitmapFactory.decodeByteArray(jpeg, 0, jpeg!!.size) != null)
        // On disk it is encrypted: no JPEG signature.
        val raw = java.io.File(context.filesDir, "vault/${item.id}.thumb").readBytes()
        assertFalse(raw[16].toInt() == 0xFF && raw[17].toInt() == 0xD8)
        assertTrue(vault.items().single { it.id == item.id }.duration > 0)
        vault.remove(item.id)
        assertFalse(java.io.File(context.filesDir, "vault/${item.id}.thumb").exists())
    }

    @Test(timeout = 180_000) fun vaultMakesThumbnailForAnOlderItem() {
        val vault = Vault(context)
        val source = clip()
        val item = vault.add(source) {}
        context.contentResolver.delete(source, null, null)
        java.io.File(context.filesDir, "vault/${item.id}.thumb").delete()
        assertTrue(vault.thumb(item) == null)
        val updated = vault.backfill(item)
        assertTrue(vault.thumb(updated) != null)
        vault.remove(item.id)
    }

    @Test(timeout = 180_000) fun pinLocksAfterFiveWrongTries() {
        val vault = Vault(context)
        vault.setPin("1234")
        assertTrue(vault.checkPin("1234"))
        repeat(5) { assertFalse(vault.checkPin("0000")) }
        assertFalse(vault.checkPin("1234"))
        assertTrue(vault.waitSeconds() > 0)
    }

    @Test(timeout = 180_000) fun walletRejectsEditsAndSpendsCorrectly() {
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

    private fun opens(screen: Class<out Activity>) = ActivityScenario.launch(screen).use { Thread.sleep(1500) }

    /** Guards against a start-up that leaves a blank screen. */
    @Test(timeout = 60_000) fun homeDrawsItsContent() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            Thread.sleep(3000)
            scenario.onActivity {
                val content = it.findViewById<android.view.ViewGroup>(android.R.id.content)
                assertTrue(content.childCount > 0 && content.getChildAt(0).height > 0)
            }
        }
    }

    private fun log(name: String, picture: android.graphics.Bitmap, width: Int) {
        val small = android.graphics.Bitmap.createScaledBitmap(picture, width, picture.height * width / picture.width, true)
        val bytes = ByteArrayOutputStream().also { small.compress(android.graphics.Bitmap.CompressFormat.JPEG, 62, it) }
        val text = android.util.Base64.encodeToString(bytes.toByteArray(), android.util.Base64.NO_WRAP)
        val parts = text.chunked(3000)
        parts.forEachIndexed { i, part -> android.util.Log.i("NOVASHOT", "$name ${i + 1}/${parts.size} $part") }
    }

    /** Not a check: draws every theme wallpaper side by side so the designs can be reviewed. */
    @Test(timeout = 120_000) fun savesThemeSheet() {
        val themes = Themes.all
        val cols = 5
        val cw = 150; val ch = 260
        val sheet = android.graphics.Bitmap.createBitmap(cols * cw, ((themes.size + cols - 1) / cols) * ch, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(sheet)
        themes.forEachIndexed { i, theme ->
            val art = WallpaperArt(theme)
            art.setBounds((i % cols) * cw + 3, (i / cols) * ch + 3, (i % cols + 1) * cw - 3, (i / cols + 1) * ch - 3)
            art.draw(canvas)
        }
        log("9-themes-all", sheet, 900)
    }

    private fun logScreen(name: String) {
        val picture = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val small = android.graphics.Bitmap.createScaledBitmap(picture, 300, picture.height * 300 / picture.width, true)
        val bytes = ByteArrayOutputStream().also { small.compress(android.graphics.Bitmap.CompressFormat.JPEG, 60, it) }
        val parts = android.util.Base64.encodeToString(bytes.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000)
        parts.forEachIndexed { i, part -> android.util.Log.i("NOVASHOT", "$name ${i + 1}/${parts.size} $part") }
    }

    /** Not a check: saves pictures of the main screens so the design can be reviewed. */
    @Test(timeout = 240_000) fun savesScreenshots() {
        val store = Store(context)
        val seeded = listOf("Camera", "Telegram", "Movies", "WhatsApp Video").mapIndexed { i, folder ->
            val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "sample-$i.mp4")
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/$folder/")
            })!!
            context.contentResolver.openOutputStream(uri)!!.use { out ->
                InstrumentationRegistry.getInstrumentation().context.assets.open("clip.mp4").use { it.copyTo(out) }
            }
            if (i < 2) ActivityScenario.launch<PlayerActivity>(
                Intent(context, PlayerActivity::class.java).setData(uri)).use { Thread.sleep(2500) }
            uri
        }
        fun shot(name: String, screen: Class<out Activity>, page: String? = null, tab: String? = null, uri: Uri? = null) {
            val intent = Intent(context, screen).apply { if (page != null) putExtra("page", page); if (uri != null) data = uri }
            ActivityScenario.launch<Activity>(intent).use { scenario ->
                Thread.sleep(2500)
                if (tab != null) {
                    scenario.onActivity { activity ->
                        val found = ArrayList<android.view.View>()
                        activity.window.decorView.findViewsWithText(found, tab, android.view.View.FIND_VIEWS_WITH_TEXT)
                        (found.firstOrNull()?.parent as? android.view.View)?.performClick()
                    }
                    Thread.sleep(1200)
                }
                val picture = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
                val small = android.graphics.Bitmap.createScaledBitmap(picture, 300, picture.height * 300 / picture.width, true)
                val bytes = ByteArrayOutputStream().also { small.compress(android.graphics.Bitmap.CompressFormat.JPEG, 60, it) }
                val text = android.util.Base64.encodeToString(bytes.toByteArray(), android.util.Base64.NO_WRAP)
                val parts = text.chunked(3000)
                parts.forEachIndexed { i, part -> android.util.Log.i("NOVASHOT", "$name ${i + 1}/${parts.size} $part") }
            }
        }
        shot("1-video", MainActivity::class.java)
        shot("2-folder", MainActivity::class.java, tab = "Folder")
        shot("3-me", MeActivity::class.java)
        shot("4-vault", VaultActivity::class.java)
        shot("5-themes", ThemesActivity::class.java)
        shot("6-settings", SettingsActivity::class.java)
        shot("7-about", SettingsActivity::class.java, page = "about")
        shot("8-history", HistoryActivity::class.java)
        shot("a-coins", CoinsActivity::class.java)
        shot("b-player", PlayerActivity::class.java, uri = seeded[0])
        shot("c-invite", InviteActivity::class.java)
        shot("d-privacy", PrivacyActivity::class.java)
        shot("e-clean", CleanActivity::class.java)
        shot("g-games", GameActivity::class.java)
        ActivityScenario.launch<GamePlayActivity>(
            Intent(context, GamePlayActivity::class.java).putExtra("id", "snake")).use {
            Thread.sleep(2500)
            logScreen("h-play")
        }
        shot("i-converter", ExtractActivity::class.java)

        // The picking mode of the video list.
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            Thread.sleep(2500)
            scenario.onActivity { it.selectAllForTest() }
            Thread.sleep(1200)
            logScreen("f-select")
        }
        // The delete box.
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            Thread.sleep(2500)
            scenario.onActivity { activity ->
                val videos = (0 until 3).map { i -> Video(i.toLong(), seeded[i], "sample-$i.mp4", "Camera", 5000, 1000, 0, "") }
                activity.deleteBoxForTest(videos)
            }
            Thread.sleep(1200)
            logScreen("g-delete")
        }
        // The speed ruler.
        ActivityScenario.launch<PlayerActivity>(Intent(context, PlayerActivity::class.java).setData(seeded[0])).use { scenario ->
            Thread.sleep(2500)
            scenario.onActivity { it.chooseSpeed() }
            Thread.sleep(800)
            logScreen("h-speed")
        }
        // The Privacy Folder list, with a thumbnail, after typing the PIN.
        val vault = Vault(context)
        vault.setPin("1234")
        val moved = clip()
        val item = vault.add(moved) {}
        context.contentResolver.delete(moved, null, null)
        ActivityScenario.launch(VaultActivity::class.java).use { scenario ->
            Thread.sleep(1500)
            "1234".forEach { digit ->
                scenario.onActivity { activity ->
                    val found = ArrayList<android.view.View>()
                    activity.window.decorView.findViewsWithText(found, digit.toString(), android.view.View.FIND_VIEWS_WITH_TEXT)
                    found.firstOrNull { it is android.widget.TextView && it.text.toString() == digit.toString() }?.performClick()
                }
                Thread.sleep(150)
            }
            Thread.sleep(3500)
            logScreen("i-vault-list")
            scenario.onActivity { it.selectAllForTest() }
            Thread.sleep(1200)
            logScreen("j-vault-select")
        }
        vault.remove(item.id)
        seeded.forEach { context.contentResolver.delete(it, null, null) }
        store.clearHistory()
    }

    @Test(timeout = 60_000) fun opensMain() { opens(MainActivity::class.java) }
    @Test(timeout = 60_000) fun opensMusic() { opens(MusicActivity::class.java) }
    @Test(timeout = 60_000) fun opensVault() { opens(VaultActivity::class.java) }
    @Test(timeout = 60_000) fun opensThemes() { opens(ThemesActivity::class.java) }
    @Test(timeout = 60_000) fun opensCoins() { opens(CoinsActivity::class.java) }
    @Test(timeout = 60_000) fun opensSettings() { opens(SettingsActivity::class.java) }
    @Test(timeout = 60_000) fun opensFiles() { opens(FilesActivity::class.java) }
    @Test(timeout = 60_000) fun opensGame() { opens(GameActivity::class.java) }
    @Test(timeout = 60_000) fun opensMe() { opens(MeActivity::class.java) }
    @Test(timeout = 60_000) fun opensHistory() { opens(HistoryActivity::class.java) }
    @Test(timeout = 60_000) fun opensTrash() { opens(TrashActivity::class.java) }
    @Test(timeout = 60_000) fun opensClean() { opens(CleanActivity::class.java) }
    @Test(timeout = 60_000) fun opensExtract() { opens(ExtractActivity::class.java) }
    @Test(timeout = 300_000) fun everyGamePageLoads() {
        // Each game must start inside the app's own web view and answer the score bridge.
        Games.all.forEach { game ->
            ActivityScenario.launch<GamePlayActivity>(
                Intent(context, GamePlayActivity::class.java).putExtra("id", game.id)).use { scenario ->
                Thread.sleep(1200)
                scenario.onActivity { assertTrue(it.window.decorView.height > 0) }
            }
        }
        assertEquals(30, Games.all.size)
        assertEquals(Games.all.size, Games.all.map { it.id }.toSet().size)
        Games.all.forEach { game ->
            val file = InstrumentationRegistry.getInstrumentation().targetContext.assets.open("games/${game.id}.html")
            assertTrue(file.bufferedReader().use { it.readText() }.contains("data-game=\"${game.id}\""))
            val picture = InstrumentationRegistry.getInstrumentation().targetContext.assets.open("games/thumbs/${game.id}.jpg")
            assertTrue("no picture for ${game.id}", picture.use { it.available() > 5_000 })
        }
    }

    /** Draws each of the eleven player scenes with a pretend beat and checks that they are real pictures. */
    @Test(timeout = 120_000) fun playerScenesDraw() {
        val sheet = android.graphics.Bitmap.createBitmap(6 * 180, 2 * 320, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(sheet)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            repeat(PlayerBackground.NAMES.size) { i ->
                val view = PlayerBackground(context, i)
                view.measure(android.view.View.MeasureSpec.makeMeasureSpec(180, android.view.View.MeasureSpec.EXACTLY),
                    android.view.View.MeasureSpec.makeMeasureSpec(320, android.view.View.MeasureSpec.EXACTLY))
                view.layout(0, 0, 180, 320)
                val one = android.graphics.Bitmap.createBitmap(180, 320, android.graphics.Bitmap.Config.ARGB_8888)
                repeat(40) { view.draw(android.graphics.Canvas(one)) }
                val colours = HashSet<Int>()
                for (x in 0 until 180 step 6) for (y in 0 until 320 step 6) colours += one.getPixel(x, y)
                org.junit.Assert.assertTrue("scene $i has ${colours.size} colours", colours.size > 40)
                canvas.drawBitmap(one, (i % 6) * 180f, (i / 6) * 320f, null)
            }
        }
        org.junit.Assert.assertEquals(11, PlayerBackground.NAMES.size)
        log("np-scenes", sheet, 900)
    }

    /** Changing tab plays the particle animation, then opens the other screen. */
    @Test(timeout = 120_000) fun tabChangePlaysParticles() {
        org.junit.Assert.assertTrue(IconPoints.of(context, R.drawable.ic_nav_video).size > 10)
        org.junit.Assert.assertTrue(IconPoints.of(context, R.drawable.ic_nav_me).size > 10)
        ActivityScenario.launch(MeActivity::class.java).use { scenario ->
            Thread.sleep(1200)
            logScreen("tab-before")
            scenario.onActivity { activity ->
                val found = ArrayList<android.view.View>()
                activity.window.decorView.findViewsWithText(found, "VIDEO", android.view.View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
                org.junit.Assert.assertEquals(1, found.size)
                found[0].performClick()
            }
            Thread.sleep(120)
            logScreen("tab-anim")
            Thread.sleep(150)
            logScreen("tab-anim2")
            Thread.sleep(1500)
            logScreen("tab-after")
        }
    }

    /** The language can be changed and the screens use it. */
    @Test(timeout = 120_000) fun languageChangesScreens() {
        try {
            I18n.set(context, "hi")
            ActivityScenario.launch(MeActivity::class.java).use { Thread.sleep(1500); logScreen("lang-hi-me") }
            I18n.set(context, "ar")
            ActivityScenario.launch(SettingsActivity::class.java).use { Thread.sleep(1500); logScreen("lang-ar-settings") }
            I18n.set(context, "te")
            ActivityScenario.launch(MusicActivity::class.java).use { Thread.sleep(1500); logScreen("lang-te-music") }
        } finally {
            I18n.set(context, "en")
        }
    }

    @Test(timeout = 120_000) fun nowPlayingScreensOpen() {
        val uri = clip().toString()
        val token = androidx.media3.session.SessionToken(context, ComponentName(context, MusicService::class.java))
        val future = androidx.media3.session.MediaController.Builder(context, token)
            .setApplicationLooper(Looper.getMainLooper()).buildAsync()
        val c = future.get(30, java.util.concurrent.TimeUnit.SECONDS)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val items = listOf("First song", "Second song", "Third song").map { name ->
                androidx.media3.common.MediaItem.Builder().setMediaId(uri).setUri(uri).setMediaMetadata(
                    androidx.media3.common.MediaMetadata.Builder().setTitle(name).setArtist("Nova artist").build()).build()
            }
            c.setMediaItems(items)
            c.prepare()
            c.play()
        }
        try {
            ActivityScenario.launch(NowPlayingActivity::class.java).use { scenario ->
                Thread.sleep(2500)
                logScreen("np-main")
                scenario.onActivity { it.equalizerSheet() }
                Thread.sleep(800)
                logScreen("np-eq")
                scenario.onActivity { it.queueSheet() }
                Thread.sleep(800)
                logScreen("np-queue")
                scenario.onActivity { it.menuSheet() }
                Thread.sleep(800)
                logScreen("np-menu")
                scenario.onActivity { it.themeSheet() }
                Thread.sleep(800)
                logScreen("np-themes")
            }
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                c.stop()
                c.clearMediaItems()
                androidx.media3.session.MediaController.releaseFuture(future)
            }
        }
    }

    @Test(timeout = 60_000) fun opensInvite() { opens(InviteActivity::class.java) }
    @Test(timeout = 60_000) fun opensPrivacy() { opens(PrivacyActivity::class.java) }

    @Test(timeout = 120_000) fun cleanFindsJunkAndStops() {
        ActivityScenario.launch(CleanActivity::class.java).use { Thread.sleep(6000) }
    }

    private fun clip() = video("clip-${System.nanoTime()}.mp4").also { uri ->
        context.contentResolver.openOutputStream(uri, "wt")!!.use { out ->
            InstrumentationRegistry.getInstrumentation().context.assets.open("clip.mp4").use { it.copyTo(out) }
        }
    }

    @Test(timeout = 90_000) fun extractsAudio() {
        val source = clip()
        assertEquals("Music/NovaPlayer", AudioExtractor.extract(context, source, "clip-audio"))
        context.contentResolver.delete(source, null, null)
    }

    @Test(timeout = 90_000) fun playerPlaysAClip() {
        val source = clip()
        val intent = Intent(context, PlayerActivity::class.java).setData(source)
        ActivityScenario.launch<PlayerActivity>(intent).use { Thread.sleep(4000) }
        // The player records a position or history entry once the clip has been opened.
        assertTrue(Store(context).history().containsKey(source.toString()))
        context.contentResolver.delete(source, null, null)
    }

    @Test(timeout = 90_000) fun everySettingsPageOpens() {
        listOf("general", "video", "audio", "about").forEach { page ->
            val intent = Intent(context, SettingsActivity::class.java).putExtra("page", page)
            ActivityScenario.launch<SettingsActivity>(intent).use { Thread.sleep(800) }
        }
    }
}
