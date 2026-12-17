package com.dsnox.aurix

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.ScrollView
import android.widget.Switch
import androidx.activity.ComponentActivity

class SettingsActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val prefs = getSharedPreferences("settings", MODE_PRIVATE)
        val content = column()
        content.addView(title("Settings"))
        listOf("resume" to "Video wahi se shuru karo", "autopip" to "Home dabane par PiP").forEach { (key, text) ->
            content.addView(Switch(this).apply {
                this.text = text
                textSize = 15f
                setTextColor(TEXT)
                setPadding(dp(16), dp(16), dp(16), dp(16))
                isChecked = prefs.getBoolean(key, true)
                setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean(key, on).apply() }
            })
        }
        content.addView(button("Video history saaf karo") {
            Store(this).clearHistory()
            message("History saaf ho gayi")
        })
        content.addView(button("App permissions") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })
        content.addView(button("Privacy") {
            AlertDialog.Builder(this).setTitle("Privacy")
                .setMessage("Videos, gaane, history aur vault phone par hi rehte hain. Ads Google AdMob se aate hain, " +
                    "jo apne hisaab se device ki jaankari leta hai. Vault ka koi data ads ko nahi diya jaata.")
                .setPositiveButton("OK", null).show()
        })
        content.addView(note("Version ${packageManager.getPackageInfo(packageName, 0).versionName}. Vault PIN, Vault ke andar se badlo."))
        themed(ScrollView(this).apply { fitsSystemWindows = true; addView(content) })
    }
}
