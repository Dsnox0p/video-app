package com.dsnox.aurix

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class MainActivity : ComponentActivity() {
    private val model: LibraryViewModel by viewModels()
    private lateinit var store: Store
    private lateinit var adapter: RowAdapter
    private lateinit var search: EditText
    private lateinit var status: TextView
    private lateinit var action: Button
    private lateinit var sortButton: TextView
    private val tabs = mutableListOf<TextView>()
    private var tab = 0
    private var folder: String? = null
    private var sort = 0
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
        tab = state?.getInt("tab") ?: 0
        folder = state?.getString("folder")
        sort = getPreferences(MODE_PRIVATE).getInt("sort", 0)
        val files = FileActions(this) { model.load() }
        adapter = RowAdapter(::open, files::menu)

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(8))
        }
        header.addView(label("Videos", 22f), LinearLayout.LayoutParams(0, -2, 1f))
        sortButton = label("", 13f, ACCENT).apply {
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = rounded(CARD, 20)
            setOnClickListener { chooseSort() }
        }
        header.addView(sortButton)

        search = EditText(this).apply {
            hint = "Video ya folder dhoondo"
            setSingleLine()
            setTextColor(Color.WHITE)
            setHintTextColor(MUTED)
            background = rounded(CARD, 14)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = render()
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        status = label("", 12f, MUTED).apply { setPadding(dp(18), dp(8), dp(18), dp(4)) }
        action = Button(this)
        val list = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(context)
            adapter = this@MainActivity.adapter
        }
        val nav = LinearLayout(this)
        listOf("Videos", "Folders", "Playlists", "History").forEachIndexed { i, name ->
            val t = label(name).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(16), 0, dp(16))
                setOnClickListener { tab = i; folder = null; render() }
            }
            tabs += t
            nav.addView(t, LinearLayout.LayoutParams(0, -2, 1f))
        }

        root.addView(header)
        root.addView(search, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(10), 0, dp(10), 0) })
        root.addView(status)
        root.addView(action)
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(nav)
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

    private var shownTheme = ""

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

    private fun chooseSort() {
        AlertDialog.Builder(this).setTitle("Sort by")
            .setSingleChoiceItems(sorts, sort) { d, which ->
                sort = which
                getPreferences(MODE_PRIVATE).edit().putInt("sort", which).apply()
                d.dismiss()
                render()
            }.show()
    }

    private fun render() {
        tabs.forEachIndexed { i, t -> t.setTextColor(if (i == tab) ACCENT else MUTED) }
        back.isEnabled = folder != null
        sortButton.text = "Sort: ${sorts[sort]}"
        sortButton.visibility = if (tab >= 2) View.GONE else View.VISIBLE

        if (!granted()) {
            adapter.submit(emptyList())
            status.text = "Videos dikhane ke liye permission chahiye. Button kaam na kare to Settings se allow karo."
            action.visibility = View.VISIBLE
            action.text = "Allow video access"
            action.setOnClickListener { request() }
            if (!shouldShowRequestPermissionRationale(permission)) {
                action.setOnLongClickListener {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                    true
                }
                action.text = "Allow (lamba dabao: Settings)"
            }
            return
        }

        val q = search.text.toString().trim().lowercase()
        val all = model.videos.value.orEmpty()
        val matching = all.filter { q.isEmpty() || "${it.name} ${it.folder}".lowercase().contains(q) }
        val sorted = when (sort) {
            1 -> matching.sortedBy { it.name.lowercase() }
            2 -> matching.sortedByDescending { it.size }
            3 -> matching.sortedByDescending { it.duration }
            else -> matching.sortedByDescending { it.added }
        }
        action.visibility = View.GONE
        val rows = when {
            tab == 1 && folder == null -> sorted.groupBy { it.folder }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
                .map { (name, items) -> Row(name, "${items.size} videos", null, name) }
            tab == 1 -> sorted.filter { it.folder == folder }.map(::row)
            tab == 2 && folder == null -> store.names().map { name ->
                Row(name, "${store.tracks(name).size} videos  •  hatane ke liye andar jao", null, name)
            }
            tab == 2 -> {
                val name = folder!!
                action.visibility = View.VISIBLE
                action.text = "Ye playlist hatao"
                action.setOnClickListener { store.deleteList(name); folder = null; render() }
                val byUri = matching.associateBy { it.uri.toString() }
                store.tracks(name).mapNotNull { byUri[it] }.map(::row)
            }
            tab == 3 -> {
                val history = store.history()
                if (history.isNotEmpty()) {
                    action.visibility = View.VISIBLE
                    action.text = "Clear history"
                    action.setOnClickListener { store.clearHistory(); render() }
                }
                matching.filter { it.uri.toString() in history }
                    .sortedByDescending { history[it.uri.toString()] }.map(::row)
            }
            else -> sorted.map(::row)
        }
        adapter.submit(rows)
        status.text = model.error.value ?: when {
            rows.isEmpty() && tab == 3 -> "Abhi koi history nahi"
            rows.isEmpty() && tab == 2 && folder == null -> "Video ke ⋮ se playlist banao"
            rows.isEmpty() -> "Koi video nahi mila"
            tab == 1 && folder == null -> "${rows.size} folders"
            tab == 1 -> "$folder  •  ${rows.size} videos"
            else -> "${rows.size} videos"
        }
    }

    private fun row(v: Video): Row {
        val at = store.position(v.uri.toString())
        val resume = if (at > 0) "  •  ${Logic.time(at)} se aage" else ""
        return Row(v.name, "${Logic.time(v.duration)}  •  ${Logic.size(v.size)}$resume", v, null)
    }

    private fun open(row: Row) {
        val video = row.video
        if (video == null) {
            folder = row.folder
            render()
            return
        }
        PlayQueue.videos = currentList()
        startActivity(Intent(this, PlayerActivity::class.java).setData(video.uri))
    }

    private fun currentList(): List<Video> {
        val name = folder
        if (tab == 2 && name != null) {
            val byUri = model.videos.value.orEmpty().associateBy { it.uri.toString() }
            return store.tracks(name).mapNotNull { byUri[it] }
        }
        return sortedList()
    }

    private fun sortedList() = model.videos.value.orEmpty()
        .filter { folder == null || it.folder == folder }
        .let { list ->
            when (sort) {
                1 -> list.sortedBy { it.name.lowercase() }
                2 -> list.sortedByDescending { it.size }
                3 -> list.sortedByDescending { it.duration }
                else -> list.sortedByDescending { it.added }
            }
        }
}
