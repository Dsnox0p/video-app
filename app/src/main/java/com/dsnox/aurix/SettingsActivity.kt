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
            "Band karne par game screen khali rahegi", games) { games.toggle() })
        content.addView(row(R.drawable.ic_info, "About Us", "Version, privacy") { page("about") })
    }

    private fun toggle(key: String, name: String, about: String, default: Boolean = true) {
        content.addView(Switch(this).apply {
            text = name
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
        content.addView(button("$name\n$current") {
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
        toggle("showHistory", "Home par history dikhao", "Video screen ke upar wali history")
        content.addView(button("History saaf karo") {
            Store(this).clearHistory()
            message("History saaf ho gayi")
        })
        content.addView(button("App permissions") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })
    }

    private fun video() {
        content.addView(title("Video"))
        content.addView(note("Display"))
        toggle("showName", "Video ka naam dikhao", "List mein naam dikhana")
        choice("orientation", "Screen orientation", listOf(0, 1, 2), listOf("Auto", "Landscape", "Portrait"), 0)
        toggle("fixedRatio", "Screen ratio yaad rakho", "Fit / Zoom / Stretch sabhi videos par", false)
        toggle("clock", "Battery aur time dikhao", "Controls chhupe hon tab bhi", false)
        content.addView(button("Video folders dikhao ya chhupao") { scanList("video") })
        content.addView(note("Playback"))
        toggle("resume", "Resume", "Jahan roka tha wahi se shuru")
        toggle("gestures", "Gesture control", "Swipe se seek, brightness aur volume")
        toggle("continuous", "Lagataar chalao", "Video khatam hone par agla")
        toggle("autopip", "Auto pop-up (PiP)", "Home dabane par chhoti window mein chale")
        toggle("doubleTap", "Double tap se seek", "Aage ya peeche")
        choice("seekSeconds", "Double tap ka time", listOf(5, 10, 15, 30), listOf("5 s", "10 s", "15 s", "30 s"), 10)
        toggle("longPress", "Dabaye rakhne par tez", "Chhodte hi speed wapas")
        choice("longSpeed", "Dabaye rakhne ki speed", listOf(150, 200, 250, 300), listOf("1.5x", "2x", "2.5x", "3x"), 200)
        toggle("vibrate", "Vibration", "Dabaye rakhne par halka vibration")
        toggle("zoom", "Zoom aur pan", "Do ungliyon se bada karo aur khisko")
    }

    private fun audio() {
        content.addView(title("Audio"))
        choice("minAudio", "Chhoti audio chhupao", listOf(0, 10, 30, 60, 90, 120, 180),
            listOf("Band") + listOf(10, 30, 60, 90, 120, 180).map { "$it second se chhoti" }, 0)
        content.addView(button("Audio folders dikhao ya chhupao") { scanList("audio") })
    }

    private fun scanList(kind: String) {
        thread {
            val folders = runCatching { folders(kind) }.getOrDefault(emptyList())
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                if (folders.isEmpty()) return@runOnUiThread message("Folder nahi mile. Pehle permission do.")
                val hidden = prefs.hidden(kind).toMutableSet()
                AlertDialog.Builder(this).setTitle("Tick wale folders dikhenge")
                    .setMultiChoiceItems(folders.toTypedArray(), folders.map { it !in hidden }.toBooleanArray()) { _, i, show ->
                        if (show) hidden.remove(folders[i]) else hidden.add(folders[i])
                    }
                    .setPositiveButton("Save") { _, _ -> prefs.setHidden(kind, hidden) }
                    .setNegativeButton("Cancel", null).show()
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
        content.addView(note("Version ${packageManager.getPackageInfo(packageName, 0).versionName}").apply {
            gravity = android.view.Gravity.CENTER
        })
        content.addView(label("Nova Player ek video aur music player hai: gestures, subtitles, background play, " +
            "playlists, private vault, themes aur 2048 game. Ye free hai aur ads se chalta hai. " +
            "Koi VIP ya subscription nahi.", 15f).apply { setPadding(dp(4), dp(8), dp(4), dp(14)) })
        fun card(icon: Int, text: String, click: () -> Unit) = content.addView(
            row(icon, text, null, null, click).apply { background = rounded(CARD, 10) },
            LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(5), 0, dp(5)) })
        fun link(icon: Int, text: String, url: String) = card(icon, text) {
            if (url.isEmpty()) message("This link is not set yet")
            else runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        }
        card(R.drawable.ic_refer, "Invite friends, get free VIP") {
            AlertDialog.Builder(this).setTitle("Invite friends")
                .setMessage("1 friend = 1 day VIP (ad-free), up to 365 days. This needs our server, which is not connected yet. It is coming soon.")
                .setPositiveButton("OK", null).show()
        }
        link(R.drawable.ic_telegram, "Join our Telegram", Config.TELEGRAM_URL)
        link(R.drawable.ic_youtube, "YouTube channel", Config.YOUTUBE_URL)
        link(R.drawable.ic_instagram, "Follow us on Instagram", Config.INSTAGRAM_URL)
        link(R.drawable.ic_donate, "Donate", Config.DONATE_URL)
        link(R.drawable.ic_web, "Official website", Config.WEBSITE_URL)
        card(R.drawable.ic_update, "Check for update") {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Dsnox0p/video-app/releases")))
            }
        }
        card(R.drawable.ic_share, "Share Nova Player") {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,
                "Nova Player: https://github.com/Dsnox0p/video-app/releases")
            startActivity(Intent.createChooser(send, "Share"))
        }
        card(R.drawable.ic_info, "Privacy") {
            AlertDialog.Builder(this).setTitle("Privacy")
                .setMessage("Videos, gaane, history aur vault phone par hi rehte hain. Ads Google AdMob se aate hain, " +
                    "jo apne hisaab se device ki jaankari leta hai. Vault ka koi data ads ko nahi diya jaata.")
                .setPositiveButton("OK", null).show()
        }
        content.addView(note("© 2026 Nova Player").apply {
            gravity = android.view.Gravity.CENTER
            setPadding(0, dp(18), 0, 0)
        })
    }
}
