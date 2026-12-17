package com.dsnox.aurix

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Video home: history strip, then all videos, folders or playlists. */
class MainActivity : ComponentActivity() {
    private val model: LibraryViewModel by viewModels()
    private lateinit var store: Store
    private lateinit var prefs: Prefs
    private lateinit var adapter: FeedAdapter
    private lateinit var search: EditText
    private var tab = 0
    private var folder: String? = null
    private var shownTheme = ""
    private val sorts = arrayOf("Newest", "Name", "Size", "Duration")

    private val permission =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh() }

    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            folder = null
            render()
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        store = Store(this)
        prefs = Prefs(this)
        tab = state?.getInt("tab") ?: 0
        folder = state?.getString("folder")
        val files = FileActions(this) { model.load() }
        adapter = FeedAdapter(::open, files::menu) { folder = it; render() }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(8), dp(6))
        }
        header.addView(label("", 28f).apply {
            typeface = android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.NORMAL)
            text = android.text.SpannableString("NOVAplayer").apply {
                setSpan(android.text.style.ForegroundColorSpan(ACCENT), 4, length, 0)
                setSpan(android.text.style.RelativeSizeSpan(0.7f), 4, length, 0)
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(iconButton(R.drawable.ic_trash, "Recycle bin") {
            startActivity(Intent(this, TrashActivity::class.java))
        })
        header.addView(iconButton(R.drawable.ic_search, "Search") {
            search.visibility = if (search.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            if (search.visibility == View.GONE) search.setText("") else search.requestFocus()
        })
        search = EditText(this).apply {
            hint = "Video ya folder dhoondo"
            setSingleLine()
            setTextColor(TEXT)
            setHintTextColor(MUTED)
            background = rounded(CARD, 14)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            visibility = View.GONE
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = render()
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        val list = RecyclerView(this).apply {
            layoutManager = GridLayoutManager(context, 6).apply {
                spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                    override fun getSpanSize(position: Int) = this@MainActivity.adapter.span(position)
                }
            }
            adapter = this@MainActivity.adapter
        }
        root.addView(header)
        root.addView(search, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(10), 0, dp(10), 0) })
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(bottomBar(0))
        themed(root)
        shownTheme = Themes.current.id

        onBackPressedDispatcher.addCallback(this, back)
        model.videos.observe(this) { render() }
        model.error.observe(this) { render() }
        if (!granted()) request()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("tab", tab)
        out.putString("folder", folder)
    }

    override fun onResume() {
        super.onResume()
        if (shownTheme != Themes.current.id) return recreate()
        refresh()
        Ads.afterVideo(this)
    }

    private fun granted() = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun request() {
        val wanted = if (Build.VERSION.SDK_INT < 30)
            arrayOf(permission, Manifest.permission.WRITE_EXTERNAL_STORAGE) else arrayOf(permission)
        ask.launch(wanted)
    }

    private fun refresh() {
        if (granted()) model.load()
        render()
    }

    private fun sorted(list: List<Video>) = when (prefs.number("sort", 0)) {
        1 -> list.sortedBy { it.name.lowercase() }
        2 -> list.sortedByDescending { it.size }
        3 -> list.sortedByDescending { it.duration }
        else -> list.sortedByDescending { it.added }
    }

    private fun visibleVideos(): List<Video> {
        val hidden = prefs.hidden("video")
        return model.videos.value.orEmpty().filter { it.folder !in hidden }
    }

    /** The videos behind the current view, in the order shown; also the play queue. */
    private fun current(): List<Video> {
        val q = search.text.toString().trim().lowercase()
        val matching = visibleVideos().filter { q.isEmpty() || "${it.name} ${it.folder}".lowercase().contains(q) }
        val name = folder
        return when {
            tab == 2 && name != null -> {
                val byUri = matching.associateBy { it.uri.toString() }
                store.tracks(name).mapNotNull { byUri[it] }
            }
            else -> sorted(matching.filter { tab != 1 || name == null || it.folder == name })
        }
    }

    private fun history(): View {
        val byUri = visibleVideos().associateBy { it.uri.toString() }
        val recent = store.history().entries.sortedByDescending { it.value }.mapNotNull { byUri[it.key] }.take(10)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (recent.isEmpty() || !prefs.on("showHistory")) return box
        box.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(label("History", 18f).apply { setPadding(dp(16), 0, 0, 0) }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(iconButton(R.drawable.ic_trash, "Clear history") { store.clearHistory(); render() })
        })
        val strip = LinearLayout(this).apply { setPadding(dp(8), 0, dp(8), 0) }
        recent.forEach { v ->
            strip.addView(thumbnail(v, store.position(v.uri.toString()), dp(148), dp(84)).apply {
                (layoutParams as LinearLayout.LayoutParams).setMargins(dp(4), 0, dp(4), 0)
                contentDescription = v.name
                setOnClickListener { play(v, listOf(v)) }
            })
        }
        box.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(strip) })
        return box
    }

    private fun tabs() = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(4), dp(8), dp(4), 0)
        listOf("Video", "Folder", "Playlist").forEachIndexed { i, name ->
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(12), dp(10), dp(12), dp(6))
                addView(context.label(name, 17f, if (i == tab) ACCENT else TEXT).apply {
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                })
                addView(View(context).apply { background = rounded(if (i == tab) ACCENT else 0, 2) },
                    LinearLayout.LayoutParams(dp(28), dp(3)).apply { topMargin = dp(4) })
                setOnClickListener { tab = i; folder = null; render() }
            })
        }
        addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        addView(iconButton(R.drawable.ic_sort, "Sort") { chooseSort() })
        addView(iconButton(if (adapter.grid) R.drawable.ic_list else R.drawable.ic_grid, "List or grid") {
            prefs.set("grid", !prefs.on("grid", false))
            render()
        })
    }

    private fun chooseSort() {
        AlertDialog.Builder(this).setTitle("Sort by")
            .setSingleChoiceItems(sorts, prefs.number("sort", 0)) { d, which ->
                prefs.set("sort", which)
                d.dismiss()
                render()
            }.show()
    }

    private fun note(text: String, click: (() -> Unit)? = null) = Item.Block {
        label(text, 13f, if (click == null) MUTED else ACCENT).apply {
            setPadding(dp(16), dp(10), dp(16), dp(10))
            if (click != null) setOnClickListener { click() }
        }
    }

    private fun render() {
        back.isEnabled = folder != null
        adapter.grid = prefs.on("grid", false)
        adapter.showNames = prefs.on("showName")

        val items = mutableListOf<Item>()
        if (!granted()) {
            items += note("Videos dikhane ke liye permission chahiye.")
            items += note("Allow video access") { request() }
            items += note("Button kaam na kare to yahan se Settings kholo") {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
            return adapter.submit(items)
        }
        if (folder == null && search.text.isEmpty()) items += Item.Block { history() }
        items += Item.Block { tabs() }
        model.error.value?.let { items += note(it) }

        val name = folder
        val videos = current()
        when {
            tab == 1 && name == null -> videos.groupBy { it.folder }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
                .forEach { (folderName, list) -> items += Item.Folder(folderName, list.size) }
            tab == 2 && name == null -> {
                store.names().forEach { items += Item.Folder(it, store.tracks(it).size) }
                if (store.names().isEmpty()) items += note("Video ke ⋮ se playlist banao")
            }
            else -> {
                if (name != null) items += note("$name  •  ${videos.size} videos")
                if (tab == 2 && name != null) items += note("Ye playlist hatao") {
                    store.deleteList(name)
                    folder = null
                    render()
                }
                val format = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
                var month = ""
                videos.forEach { v ->
                    if (prefs.number("sort", 0) == 0 && tab == 0) {
                        val next = format.format(Date(v.added * 1000))
                        if (next != month) {
                            month = next
                            items += Item.Month(next)
                        }
                    }
                    items += Item.Clip(v, store.position(v.uri.toString()))
                }
                if (videos.isEmpty()) items += note("Koi video nahi mila")
            }
        }
        adapter.submit(items)
    }

    private fun open(video: Video) = play(video, current())

    private fun play(video: Video, queue: List<Video>) {
        PlayQueue.videos = queue
        startActivity(Intent(this, PlayerActivity::class.java).setData(video.uri))
    }
}
