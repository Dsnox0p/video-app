package com.dsnox.aurix

import android.Manifest
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.HttpAuthHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

/**
 * A small browser that notices downloads. The person signs in and solves any check on the site
 * themselves; Nova only receives the file link, and the site's own cookies so the site can allow it.
 * Nothing here works around a site's limits.
 */
class BrowserActivity : ComponentActivity() {
    private lateinit var web: WebView
    private lateinit var address: EditText
    private lateinit var bar: ProgressBar
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        web = WebView(this)
        address = EditText(this).apply {
            setSingleLine()
            hint = I18n.tr("Search or type a web address")
            setHintTextColor(MUTED)
            setTextColor(Color.WHITE)
            textSize = 14f
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            background = rounded(CARD, 22)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            setOnEditorActionListener { _, action, event ->
                if (action == EditorInfo.IME_ACTION_GO || event?.keyCode == KeyEvent.KEYCODE_ENTER) {
                    go(text.toString())
                    true
                } else false
            }
        }
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = android.content.res.ColorStateList.valueOf(ACCENT)
            visibility = View.INVISIBLE
        }
        setup()

        val back = iconButton(R.drawable.ic_back, "Back") { if (web.canGoBack()) web.goBack() else finish() }
        val forward = iconButton(R.drawable.ic_back, "Forward") { if (web.canGoForward()) web.goForward() }
        forward.rotation = 180f
        val reload = iconButton(R.drawable.ic_reload, "Reload") { web.reload() }
        val list = iconButton(R.drawable.ic_nav_download, "Downloads") { finish() }
        themed(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(4), dp(12), dp(4))
                addView(iconButton(R.drawable.ic_close, "Close") { finish() })
                addView(address, LinearLayout.LayoutParams(0, dp(44), 1f))
            })
            addView(bar, LinearLayout.LayoutParams(-1, dp(3)))
            addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(LinearLayout(context).apply {
                setBackgroundColor(CARD)
                addView(back, LinearLayout.LayoutParams(0, -2, 1f))
                addView(forward, LinearLayout.LayoutParams(0, -2, 1f))
                addView(reload, LinearLayout.LayoutParams(0, -2, 1f))
                addView(list, LinearLayout.LayoutParams(0, -2, 1f))
            })
        })
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (web.canGoBack()) web.goBack() else finish()
            }
        })
        val first = intent.getStringExtra("url").orEmpty()
        if (first.isNotEmpty()) go(first) else home()
    }

    private fun home() {
        val text = I18n.tr("Type a web address above. Sign in or solve a check yourself when the site asks. " +
            "When a file is ready, Nova asks if you want to download it.")
        web.loadDataWithBaseURL(null,
            "<html><body style='background:#0B0F0D;color:#9EA8A2;font-family:sans-serif;padding:28px;line-height:1.5'>" +
                "<h2 style='color:#fff'>Nova Browser</h2><p>" + text.replace("<", "&lt;") + "</p></body></html>",
            "text/html", "utf-8", null)
    }

    /** Turns what the person typed into a page address or a search. */
    private fun go(typed: String) {
        val t = typed.trim()
        if (t.isEmpty()) return
        val target = when {
            t.startsWith("http://", true) || t.startsWith("https://", true) -> t
            t.startsWith("magnet:", true) -> { askMagnet(t); return }
            t.contains(' ') || !t.contains('.') -> "https://duckduckgo.com/?q=" + java.net.URLEncoder.encode(t, "UTF-8")
            else -> "https://$t"
        }
        web.loadUrl(target)
    }

    private fun setup() {
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                bar.progress = newProgress
                bar.visibility = if (newProgress in 1..99) View.VISIBLE else View.INVISIBLE
            }
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri = request.url
                val scheme = uri.scheme.orEmpty().lowercase()
                if (scheme == "magnet") { askMagnet(uri.toString()); return true }
                if (scheme != "http" && scheme != "https") return true
                // A tap on a plain file link: offer to download it instead of opening it in the page.
                if (request.isForMainFrame && request.hasGesture() &&
                    DlLogic.extension(uri.path.orEmpty()) in FILE_LINKS) {
                    offer(uri.toString(), view.settings.userAgentString, null, "")
                    return true
                }
                return false
            }

            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                if (!address.hasFocus() && !url.startsWith("about:") && !url.startsWith("data:")) address.setText(url)
            }

            override fun onReceivedHttpAuthRequest(view: WebView, handler: HttpAuthHandler, host: String, realm: String) {
                askLogin(handler, host)
            }
        }
        web.setDownloadListener { url, agent, disposition, mime, _ ->
            offer(url, agent, disposition, mime)
        }
    }

    /** The site asked for a user name and password. The person types them; they are not saved. */
    private fun askLogin(handler: HttpAuthHandler, host: String) {
        val user = EditText(this).apply { hint = I18n.tr("User name"); setSingleLine() }
        val pass = EditText(this).apply {
            hint = I18n.tr("Password"); setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(user)
            addView(pass)
        }
        AlertDialog.Builder(this).setTitle(host).setView(box)
            .setPositiveButton(I18n.tr("Sign in")) { _, _ -> handler.proceed(user.text.toString(), pass.text.toString()) }
            .setNegativeButton(I18n.tr("Cancel")) { _, _ -> handler.cancel() }
            .setOnCancelListener { handler.cancel() }
            .show()
    }

    private fun offer(url: String, agent: String?, disposition: String?, mime: String?) {
        if (url.startsWith("blob:") || url.startsWith("data:")) {
            message("This site keeps the file inside the page, so Nova cannot download it")
            return
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        val name = DlLogic.fileName(disposition, url)
        val cookie = CookieManager.getInstance().getCookie(url).orEmpty()
        val referer = web.url.orEmpty()
        val agentText = agent ?: ""
        val torrent = mime == "application/x-bittorrent" || DlLogic.extension(name) == "torrent"
        AlertDialog.Builder(this)
            .setTitle(I18n.tr(if (torrent) "Add this torrent?" else "Download this file?"))
            .setMessage(name)
            .setPositiveButton(I18n.tr(if (torrent) "Add" else "Download")) { _, _ ->
                askNotifications()
                if (torrent) {
                    Downloads.addTorrentLink(url, cookie, agentText, referer) { _, problem ->
                        message(problem ?: "Added to Downloads")
                    }
                } else {
                    try {
                        Downloads.addHttp(url, name, cookie, agentText, referer)
                        message("Added to Downloads")
                    } catch (e: IllegalArgumentException) {
                        message(e.message ?: "This link cannot be downloaded")
                    }
                }
            }
            .setNegativeButton(I18n.tr("Cancel"), null)
            .show()
    }

    private fun askMagnet(magnet: String) {
        if (!DlLogic.isMagnet(magnet)) { message("This is not a valid magnet link"); return }
        val name = DlLogic.magnetName(magnet).ifEmpty { "Magnet link" }
        AlertDialog.Builder(this).setTitle(I18n.tr("Add this torrent?")).setMessage(name)
            .setPositiveButton(I18n.tr("Add")) { _, _ ->
                askNotifications()
                try { Downloads.addMagnet(magnet); message("Added to Downloads") }
                catch (e: IllegalArgumentException) { message(e.message ?: "This link cannot be added") }
            }
            .setNegativeButton(I18n.tr("Cancel"), null).show()
    }

    private fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onDestroy() {
        (web.parent as? android.view.ViewGroup)?.removeView(web)
        web.destroy()
        super.onDestroy()
    }

    companion object {
        /** Links that end like this are files, so a tap offers a download. */
        val FILE_LINKS = setOf("mp4", "mkv", "webm", "avi", "mov", "m4v", "3gp", "mp3", "m4a", "aac", "flac", "wav",
            "ogg", "zip", "rar", "7z", "pdf", "epub", "torrent", "iso")
    }
}
