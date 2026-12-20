package com.dsnox.aurix

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import androidx.activity.ComponentActivity
import kotlin.concurrent.thread

/** Settings menu and its General, Video, Audio and About pages. */
class SettingsActivity : ComponentActivity() {
    private lateinit var prefs: Prefs
    private lateinit var content: LinearLayout

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        prefs = Prefs(this)
        build()
    }

    private fun build() {
        content = column()
        when (intent.getStringExtra("page")) {
            "general" -> general()
            "video" -> video()
            "audio" -> audio()
            "about" -> about()
            else -> menu()
        }
        themed(ScrollView(this).apply { fitsSystemWindows = true; addView(content) })
    }

    private fun menu() {
        content.addView(title("Settings"))
        fun page(name: String) = startActivity(Intent(this, SettingsActivity::class.java).putExtra("page", name))
        content.addView(row(R.drawable.ic_settings, "General", "Language, History, permissions") { page("general") })
        content.addView(row(R.drawable.ic_nav_video, "Video", "Playback, gestures, orientation") { page("video") })
        content.addView(row(R.drawable.ic_nav_music, "Audio", "Duration filter, folders") { page("audio") })
        val games = Switch(this).apply {
            isChecked = prefs.on("games", true)
            setOnCheckedChangeListener { _, on -> prefs.set("games", on) }
        }
        content.addView(row(R.drawable.ic_nav_game, "Game Center",
            "When off, the Game screen stays empty", games) { games.toggle() })
        content.addView(row(R.drawable.ic_info, "About Us", "Version, privacy") { page("about") })
    }

    private fun toggle(key: String, name: String, about: String, default: Boolean = true) {
        content.addView(Switch(this).apply {
            text = I18n.tr(name)
            textSize = 16f
            setTextColor(TEXT)
            setPadding(dp(4), dp(14), dp(4), 0)
            isChecked = prefs.on(key, default)
            setOnCheckedChangeListener { _, on -> prefs.set(key, on) }
        })
        content.addView(note(about))
    }

    private fun choice(key: String, name: String, values: List<Int>, labels: List<String>, default: Int) {
        val current = labels.getOrElse(values.indexOf(prefs.number(key, default))) { "" }
        content.addView(button("${I18n.tr(name)}\n$current") {
            AlertDialog.Builder(this).setTitle(name)
                .setSingleChoiceItems(labels.toTypedArray(), values.indexOf(prefs.number(key, default))) { d, i ->
                    prefs.set(key, values[i])
                    d.dismiss()
                    build()
                }.show()
        })
    }

    private fun general() {
        content.addView(title("General"))
        content.addView(button("${I18n.tr("Language")}\n${I18n.name()}") { languageDialog() })
        toggle("showHistory", "Show history on Home", "The history at the top of the Video screen")
        content.addView(button("Clear history") {
            Store(this).clearHistory()
            message("History cleared")
        })
        content.addView(button("App permissions") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })
    }

    private fun languageDialog() {
        val names = I18n.languages.map { it.name }.toTypedArray()
        AlertDialog.Builder(this).setTitle(I18n.tr("Language"))
            .setSingleChoiceItems(names, I18n.languages.indexOfFirst { it.code == I18n.current }) { d, i ->
                d.dismiss()
                I18n.set(this, I18n.languages[i].code)
                // Start again from the home screen so that every screen uses the new language.
                startActivity(Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            }.setNegativeButton(I18n.tr("Cancel"), null).show()
    }

    private fun video() {
        content.addView(title("Video"))
        content.addView(note("Display"))
        toggle("showName", "Show video name", "Show the name in the list")
        choice("orientation", "Screen orientation", listOf(0, 1, 2), listOf("Auto", "Landscape", "Portrait"), 0)
        toggle("fixedRatio", "Remember screen ratio", "Fit / Zoom / Stretch on all videos", false)
        toggle("clock", "Show battery and time", "Even when the controls are hidden", false)
        content.addView(button("Show or hide video folders") { scanList("video") })
        content.addView(note("Playback"))
        toggle("resume", "Resume", "Continue where you stopped")
        toggle("gestures", "Gesture control", "Swipe to seek, brightness and volume")
        toggle("continuous", "Play continuously", "Next video when one ends")
        toggle("autopip", "Auto pop-up (PiP)", "Plays in a small window when you press Home")
        toggle("doubleTap", "Double-tap to seek", "Forward or back")
        choice("seekSeconds", "Double-tap seek time", listOf(5, 10, 15, 30), listOf("5 s", "10 s", "15 s", "30 s"), 10)
        toggle("longPress", "Fast on long-press", "Speed returns when you let go")
        choice("longSpeed", "Long-press speed", listOf(150, 200, 250, 300), listOf("1.5x", "2x", "2.5x", "3x"), 200)
        toggle("vibrate", "Vibration", "A light vibration on long-press")
        toggle("zoom", "Zoom and pan", "Pinch to zoom and drag")
    }

    private fun audio() {
        content.addView(title("Audio"))
        choice("minAudio", "Hide short audio", listOf(0, 10, 30, 60, 90, 120, 180),
            listOf("Band") + listOf(10, 30, 60, 90, 120, 180).map { "$it second se chhoti" }, 0)
        content.addView(button("Show or hide audio folders") { scanList("audio") })
    }

    private fun scanList(kind: String) {
        thread {
            val folders = runCatching { folders(kind) }.getOrDefault(emptyList())
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                if (folders.isEmpty()) return@runOnUiThread message("No folders found. Allow permission first.")
                val hidden = prefs.hidden(kind).toMutableSet()
                AlertDialog.Builder(this).setTitle(I18n.tr("Ticked folders will be shown"))
                    .setMultiChoiceItems(folders.toTypedArray(), folders.map { it !in hidden }.toBooleanArray()) { _, i, show ->
                        if (show) hidden.remove(folders[i]) else hidden.add(folders[i])
                    }
                    .setPositiveButton(I18n.tr("Save")) { _, _ -> prefs.setHidden(kind, hidden) }
                    .setNegativeButton(I18n.tr("Cancel"), null).show()
            }
        }
    }

    private fun folders(kind: String): List<String> {
        val uri = if (kind == "video") MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val found = sortedSetOf(String.CASE_INSENSITIVE_ORDER)
        @Suppress("DEPRECATION")
        contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use {
            while (it.moveToNext()) it.getString(0)?.let { path -> found += Logic.folderName(path) }
        }
        return found.toList()
    }

    private fun about() {
        content.addView(title("About Us"))
        content.addView(android.widget.ImageView(this).apply { setImageResource(R.mipmap.ic_launcher) },
            LinearLayout.LayoutParams(dp(88), dp(88)).apply { gravity = android.view.Gravity.CENTER_HORIZONTAL })
        content.addView(label("Nova Player", 24f).apply {
            gravity = android.view.Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(0, dp(12), 0, 0)
        })
        var taps = 0
        content.addView(note("Version ${packageManager.getPackageInfo(packageName, 0).versionName}").apply {
            gravity = android.view.Gravity.CENTER
            // Seven taps switch test ads on or off, so the owner never taps a real ad by mistake.
            setOnClickListener {
                if (++taps >= 7) {
                    taps = 0
                    message(if (Ads.toggleTestAds(this@SettingsActivity)) "Test ads are ON" else "Test ads are OFF")
                }
            }
        })
        content.addView(label("Nova Player is a free video and music player with gestures, subtitles, background " +
            "play, playlists, a private folder, themes and a 2048 game. It is supported by ads. Invite friends to " +
            "earn ad-free VIP days.", 15f).apply { setPadding(dp(4), dp(8), dp(4), dp(14)) })
        fun card(icon: Int, text: String, click: () -> Unit) = content.addView(
            row(icon, text, null, null, click).apply { background = rounded(CARD, 10) },
            LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(5), 0, dp(5)) })
        fun link(icon: Int, text: String, url: String) = card(icon, text) {
            if (url.isEmpty()) message("This link is not set yet")
            else runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        }
        card(R.drawable.ic_refer, "Invite friends, get free VIP") { startActivity(Intent(this, InviteActivity::class.java)) }
        link(R.drawable.ic_telegram, "Join our Telegram", Remote.link(this, "telegram", Config.TELEGRAM_URL))
        link(R.drawable.ic_youtube, "YouTube channel", Remote.link(this, "youtube", Config.YOUTUBE_URL))
        link(R.drawable.ic_instagram, "Follow us on Instagram", Remote.link(this, "instagram", Config.INSTAGRAM_URL))
        link(R.drawable.ic_donate, "Donate", Remote.link(this, "donate", Config.DONATE_URL))
        link(R.drawable.ic_web, "Official website", Remote.link(this, "website", Config.WEBSITE_URL))
        card(R.drawable.ic_update, "Check for update") {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Remote.link(this, "updateUrl", Config.SHARE_LINK))))
            }
        }
        card(R.drawable.ic_share, "Share Nova Player") {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,
                "Nova Player: ${Remote.shareLink(this)}")
            startActivity(Intent.createChooser(send, "Share"))
        }
        card(R.drawable.ic_info, "Privacy policy") { startActivity(Intent(this, PrivacyActivity::class.java)) }
        if (Consent.canChange(this)) card(R.drawable.ic_info, "Ad privacy choices") { Consent.change(this) }
        content.addView(note("© 2026 Nova Player").apply {
            gravity = android.view.Gravity.CENTER
            setPadding(0, dp(18), 0, 0)
        })
    }
}
