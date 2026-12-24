package com.dsnox.aurix

import android.Manifest
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.dispose
import coil.load
import coil.request.videoFrameMillis
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Downloads: web links, magnet links and .torrent files in one list. This is its own section;
 * the Games tab is not touched.
 */
class DownloadsActivity : ComponentActivity() {
    private var tab = DlTab.ACTIVE
    private lateinit var list: RecyclerView
    private lateinit var empty: View
    private lateinit var tabs: LinearLayout
    private lateinit var adHolder: FrameLayout
    private val adapter = RowAdapter()
    private var shown: List<String> = emptyList()
    private val refresh = Runnable { render() }
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val pickTorrent = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) addTorrentFile(uri)
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Downloads.init(applicationContext)
        list = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(context)
            adapter = this@DownloadsActivity.adapter
            itemAnimator = null
            clipToPadding = false
            setPadding(dp(10), dp(4), dp(10), dp(8))
        }
        empty = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_nav_download)
                imageTintList = android.content.res.ColorStateList.valueOf(MUTED)
                alpha = 0.5f
            }, LinearLayout.LayoutParams(dp(72), dp(72)))
            addView(label(I18n.tr("Nothing here yet"), 14f, MUTED).apply { gravity = Gravity.CENTER; setPadding(0, dp(10), 0, 0) })
            addView(label(I18n.tr("Tap + to add a link, a magnet link or a torrent file"), 12f, MUTED).apply {
                gravity = Gravity.CENTER; setPadding(dp(24), dp(4), dp(24), 0)
            })
        }
        tabs = LinearLayout(this)
        adHolder = FrameLayout(this)
        val body = FrameLayout(this).apply {
            addView(list, FrameLayout.LayoutParams(-1, -1))
            addView(empty, FrameLayout.LayoutParams(-1, -1))
        }
        themed(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(4), dp(8), 0)
                addView(label(I18n.tr("Downloads"), 22f).apply { typeface = android.graphics.Typeface.DEFAULT_BOLD },
                    LinearLayout.LayoutParams(0, -2, 1f))
                addView(iconButton(R.drawable.ic_web, "Browser") { openBrowser("") })
                addView(ImageView(context).apply {
                    setImageResource(R.drawable.ic_plus)
                    scaleType = ImageView.ScaleType.CENTER
                    background = rounded(ACCENT, 20)
                    contentDescription = I18n.tr("Add download")
                    setOnClickListener { addDialog() }
                }, LinearLayout.LayoutParams(dp(40), dp(40)).apply { setMargins(dp(4), 0, dp(8), 0) })
            })
            addView(HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
                addView(tabs)
            })
            addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(adHolder, LinearLayout.LayoutParams(-1, -2))
            addView(bottomBar(3))
        })
        adHolder.post { Ads.banner(this, adHolder) }
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    override fun onStart() {
        super.onStart()
        Downloads.listen(refresh)
        render()
    }

    override fun onStop() {
        Downloads.unlisten(refresh)
        super.onStop()
    }

    override fun onDestroy() {
        (adHolder.getChildAt(0) as? com.google.android.gms.ads.AdView)?.destroy()
        super.onDestroy()
    }

    // ---- list ----

    private fun render() {
        val rows = Downloads.items.filter { tab.holds(it) }
            .let { if (tab == DlTab.HISTORY) it.sortedByDescending { d -> maxOf(d.finished, d.created) } else it }
        tabs.removeAllViews()
        DlTab.values().forEach { t ->
            val count = Downloads.count(t).takeIf { it > 0 && t != DlTab.HISTORY }
            tabs.addView(tabLabel(I18n.tr(t.title) + (if (count != null) " $count" else ""), t == tab, 13f).apply {
                setPadding(dp(9), dp(10), dp(9), dp(10))
                setOnClickListener { tab = t; shown = emptyList(); render() }
            })
        }
        empty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        adapter.rows = rows
        val key = rows.map { it.id + it.state }
        if (key != shown) {
            shown = key
            adapter.notifyDataSetChanged()
        } else if (rows.isNotEmpty()) {
            adapter.notifyItemRangeChanged(0, rows.size, "live")
        }
    }

    private inner class Holder(val root: LinearLayout) : RecyclerView.ViewHolder(root) {
        val thumb = ImageView(root.context)
        val name = root.context.label("", 15f).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE }
        val info = root.context.label("", 12f, MUTED).apply { maxLines = 3 }
        val extra = root.context.label("", 12f, MUTED)
        val progress = ProgressBar(root.context, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progressTintList = android.content.res.ColorStateList.valueOf(ACCENT)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#2A302D"))
        }
        val primary = ImageView(root.context)
        val secondary = ImageView(root.context)
    }

    private inner class RowAdapter : RecyclerView.Adapter<Holder>() {
        var rows: List<Dl> = emptyList()

        init { setHasStableIds(true) }

        override fun getItemCount() = rows.size
        override fun getItemId(position: Int) = rows[position].id.hashCode().toLong()

        override fun onCreateViewHolder(parent: ViewGroup, type: Int): Holder {
            val c = parent.context
            val h = Holder(LinearLayout(c))
            h.root.apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(10), dp(4), dp(10))
                background = rounded(CARD, 14)
                layoutParams = RecyclerView.LayoutParams(-1, -2).apply { setMargins(0, dp(4), 0, dp(4)) }
            }
            h.thumb.apply {
                background = rounded(Color.parseColor("#1B211E"), 10)
                clipToOutline = true
                outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            }
            h.root.addView(h.thumb, LinearLayout.LayoutParams(dp(56), dp(56)))
            h.root.addView(LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, dp(4), 0)
                addView(h.name)
                addView(h.info)
                addView(h.progress, LinearLayout.LayoutParams(-1, dp(6)).apply { topMargin = dp(6); bottomMargin = dp(2) })
                addView(h.extra)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            listOf(h.primary, h.secondary).forEach {
                it.scaleType = ImageView.ScaleType.CENTER
                h.root.addView(it, LinearLayout.LayoutParams(dp(42), dp(48)))
            }
            return h
        }

        override fun onBindViewHolder(h: Holder, position: Int) {
            val d = rows[position]
            picture(h, d)
            controls(h, d)
            live(h, d)
        }

        override fun onBindViewHolder(h: Holder, position: Int, payloads: MutableList<Any>) {
            if (payloads.isEmpty()) onBindViewHolder(h, position) else live(h, rows[position])
        }
    }

    private fun picture(h: Holder, d: Dl) {
        val group = DlLogic.group(d.name, d.mime)
        val uri = Downloads.thumbnailUri(this, d)
        if (uri != null && (group == "video" || group == "image")) {
            h.thumb.imageTintList = null
            h.thumb.setPadding(0, 0, 0, 0)
            h.thumb.scaleType = ImageView.ScaleType.CENTER_CROP
            h.thumb.load(uri) { if (group == "video") videoFrameMillis(1000) }
        } else {
            h.thumb.dispose()
            h.thumb.scaleType = ImageView.ScaleType.FIT_CENTER
            h.thumb.setPadding(dp(14), dp(14), dp(14), dp(14))
            h.thumb.setImageResource(when (group) {
                "video" -> R.drawable.ic_nav_video
                "audio" -> R.drawable.ic_nav_music
                "image" -> R.drawable.ic_nav_me
                else -> if (d.torrent) R.drawable.ic_web else R.drawable.ic_nav_download
            })
            h.thumb.imageTintList = android.content.res.ColorStateList.valueOf(ACCENT)
        }
    }

    private fun slot(view: ImageView, icon: Int, description: String, click: (() -> Unit)?) {
        if (click == null) { view.visibility = View.GONE; return }
        view.visibility = View.VISIBLE
        view.setImageResource(icon)
        view.imageTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
        view.contentDescription = I18n.tr(description)
        view.setOnClickListener { click() }
    }

    private fun controls(h: Holder, d: Dl) {
        when (d.state) {
            Dl.QUEUED, Dl.RUNNING -> {
                slot(h.primary, R.drawable.ic_pause, "Pause") { Downloads.pause(d) }
                slot(h.secondary, R.drawable.ic_close, "Cancel") { confirmCancel(d) }
            }
            Dl.PAUSED -> {
                slot(h.primary, R.drawable.ic_play, "Resume") { Downloads.resume(d) }
                slot(h.secondary, R.drawable.ic_close, "Cancel") { confirmCancel(d) }
            }
            Dl.FAILED -> {
                slot(h.primary, R.drawable.ic_reload, "Retry") { Downloads.resume(d) }
                slot(h.secondary, R.drawable.ic_trash, "Remove") { Downloads.remove(d, false) }
            }
            Dl.DONE -> {
                slot(h.primary, R.drawable.ic_play, "Open") { Downloads.open(this, d) }
                slot(h.secondary, R.drawable.ic_more, "More") { menu(d) }
            }
            else -> {
                slot(h.primary, 0, "", null)
                slot(h.secondary, R.drawable.ic_trash, "Remove") { Downloads.remove(d, false) }
            }
        }
    }

    /** The numbers that change every second. */
    private fun live(h: Holder, d: Dl) {
        h.name.text = d.name.ifEmpty { I18n.tr(if (d.torrent) "Getting torrent info…" else "Download") }
        val active = d.state == Dl.QUEUED || d.state == Dl.RUNNING
        val size = if (d.total > 0) DlLogic.bytes(d.total) else "?"
        h.info.text = when (d.state) {
            Dl.RUNNING -> {
                val base = DlLogic.bytes(d.done) + " / " + size
                if (d.phase.isNotEmpty()) base + " · " + I18n.tr(d.phase)
                else base + " · " + DlLogic.rate(d.speed) + " · ETA " + DlLogic.eta(d.total - d.done, d.speed)
            }
            Dl.QUEUED -> I18n.tr("Waiting")
            Dl.PAUSED -> DlLogic.bytes(d.done) + " / " + size + " · " + I18n.tr("Paused")
            Dl.DONE -> size + " · " + I18n.tr("Completed") + " · " +
                SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(d.finished))
            Dl.FAILED -> d.error.ifEmpty { I18n.tr("Failed") }
            else -> I18n.tr("Cancelled")
        }
        h.info.setTextColor(if (d.state == Dl.FAILED) Color.parseColor("#FF7A7A") else MUTED)
        val bar = d.state == Dl.QUEUED || d.state == Dl.RUNNING || d.state == Dl.PAUSED
        h.progress.visibility = if (bar) View.VISIBLE else View.GONE
        h.progress.isIndeterminate = active && d.total <= 0
        if (!h.progress.isIndeterminate) h.progress.progress = (d.progress * 1000).toInt()
        val torrentLine = d.torrent && bar
        h.extra.visibility = if (torrentLine) View.VISIBLE else View.GONE
        if (torrentLine) {
            h.extra.text = I18n.tr("Seeders") + " ${d.seeds} · " + I18n.tr("Leechers") + " ${d.leechers} · " +
                I18n.tr("Verified pieces") + " ${d.pieces}/${d.totalPieces}"
        }
    }

    private fun confirmCancel(d: Dl) {
        AlertDialog.Builder(this).setTitle(I18n.tr("Cancel this download?"))
            .setMessage(I18n.tr("The part that is already downloaded will be deleted."))
            .setPositiveButton(I18n.tr("Cancel download")) { _, _ -> Downloads.cancel(d) }
            .setNegativeButton(I18n.tr("Keep"), null).show()
    }

    private fun menu(d: Dl) {
        val entries = mutableListOf(I18n.tr("Share"), I18n.tr("Copy link"), I18n.tr("Remove from list"), I18n.tr("Delete file"))
        AlertDialog.Builder(this).setTitle(d.name).setItems(entries.toTypedArray()) { _, which ->
            when (which) {
                0 -> Downloads.share(this, d)
                1 -> {
                    val text = d.url.ifEmpty { d.name }
                    (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                        .setPrimaryClip(ClipData.newPlainText("link", text))
                    message("Copied")
                }
                2 -> Downloads.remove(d, false)
                else -> AlertDialog.Builder(this).setTitle(I18n.tr("Delete this file?"))
                    .setMessage(d.name)
                    .setPositiveButton(I18n.tr("Delete")) { _, _ -> Downloads.remove(d, true) }
                    .setNegativeButton(I18n.tr("Cancel"), null).show()
            }
        }.show()
    }

    // ---- adding ----

    private fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun openBrowser(url: String) {
        startActivity(Intent(this, BrowserActivity::class.java).putExtra("url", url))
    }

    private fun addDialog() {
        val input = EditText(this).apply {
            hint = I18n.tr("Paste a link or a magnet link")
            minLines = 2
            maxLines = 4
            gravity = Gravity.TOP
        }
        val helper = LinearLayout(this).apply {
            setPadding(0, dp(8), 0, 0)
            addView(label(I18n.tr("Paste"), 14f, ACCENT).apply {
                setPadding(0, dp(8), dp(24), dp(8))
                setOnClickListener {
                    val clip = (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
                    val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                    if (text.isNotBlank()) input.setText(text.trim())
                }
            })
            addView(label(I18n.tr("Open browser"), 14f, ACCENT).apply {
                setPadding(0, dp(8), 0, dp(8))
                setOnClickListener { openBrowser(input.text.toString().trim().takeIf { DlLogic.isLink(it) }.orEmpty()) }
            })
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(input)
            addView(helper)
            addView(label(I18n.tr("Download only what you have the right to download. Nova does not get around " +
                "copy protection or a site's limits."), 11f, MUTED))
        }
        AlertDialog.Builder(this).setTitle(I18n.tr("Add download")).setView(box)
            .setPositiveButton(I18n.tr("Download")) { _, _ -> addFrom(input.text.toString()) }
            .setNeutralButton(I18n.tr("Torrent file")) { _, _ -> pickTorrent.launch(arrayOf("*/*")) }
            .setNegativeButton(I18n.tr("Cancel"), null).show()
    }

    private fun addFrom(text: String) {
        val t = text.trim()
        askNotifications()
        try {
            when {
                DlLogic.isMagnet(t) -> Downloads.addMagnet(t)
                DlLogic.isLink(t) && DlLogic.extension(t.substringBefore('#').substringBefore('?')) == "torrent" ->
                    Downloads.addTorrentLink(t, "", "", "") { _, problem -> if (problem != null) message(problem) }
                DlLogic.isLink(t) -> Downloads.addHttp(t)
                else -> { message("Paste a full link or a magnet link"); return }
            }
            tab = DlTab.ACTIVE
            render()
        } catch (e: IllegalArgumentException) {
            message(e.message ?: "This link cannot be added")
        }
    }

    private fun addTorrentFile(uri: Uri) {
        askNotifications()
        Thread {
            val bytes = try {
                contentResolver.openInputStream(uri)?.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        if (out.size() > 10 * 1024 * 1024) break
                    }
                    out.toByteArray()
                }
            } catch (e: Exception) { null }
            runOnUiThread {
                if (bytes == null) { message("This file could not be read"); return@runOnUiThread }
                Downloads.addTorrentFile(bytes) { _, problem ->
                    if (problem != null) message(problem) else { tab = DlTab.ACTIVE; render() }
                }
            }
        }.start()
    }

    /** A magnet link or a .torrent file opened from another app. */
    private fun handle(intent: Intent?) {
        val data = intent?.data ?: return
        if (intent.action != Intent.ACTION_VIEW) return
        setIntent(Intent())
        if (data.scheme == "magnet") {
            val link = data.toString()
            if (!DlLogic.isMagnet(link)) { message("This is not a valid magnet link"); return }
            val name = DlLogic.magnetName(link).ifEmpty { "Magnet link" }
            AlertDialog.Builder(this).setTitle(I18n.tr("Add this torrent?")).setMessage(name)
                .setPositiveButton(I18n.tr("Add")) { _, _ -> addFrom(link) }
                .setNegativeButton(I18n.tr("Cancel"), null).show()
        } else {
            AlertDialog.Builder(this).setTitle(I18n.tr("Add this torrent?")).setMessage(data.lastPathSegment.orEmpty())
                .setPositiveButton(I18n.tr("Add")) { _, _ -> addTorrentFile(data) }
                .setNegativeButton(I18n.tr("Cancel"), null).show()
        }
    }
}
