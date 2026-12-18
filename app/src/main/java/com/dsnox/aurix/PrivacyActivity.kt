package com.dsnox.aurix

import android.os.Bundle
import android.webkit.WebView
import android.widget.LinearLayout
import androidx.activity.ComponentActivity

/** The privacy policy as an HTML page, shown from the app itself so it also works offline. */
class PrivacyActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val web = WebView(this).apply {
            setBackgroundColor(android.graphics.Color.parseColor("#0E0F10"))
            settings.javaScriptEnabled = false
            settings.allowFileAccess = false
            loadUrl("file:///android_asset/privacy.html")
        }
        themed(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(title("Privacy policy"), LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(12), dp(4), 0, 0) })
            addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        })
    }
}
