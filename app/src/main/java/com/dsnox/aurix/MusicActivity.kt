package com.dsnox.aurix

import android.Manifest
import android.app.AlertDialog
import android.app.Dialog
import android.content.ComponentName
import android.content.ContentUris
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.RepeatModeUtil
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerControlView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class Track(
    val uri: String, val title: String, val artist: String, val album: String,
    val folder: String, val duration: Long, val art: Uri,
)

private class Entry(
    val title: String, val subtitle: String, val art: Uri?,
    val click: () -> Unit, val menu: (() -> Unit)? = null,
)

private class EntryAdapter : RecyclerView.Adapter<EntryAdapter.Holder>() {
    var entries = listOf<Entry>()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    class Holder(root: View, val art: ImageView, val title: TextView, val sub: TextView, val more: TextView) :
        RecyclerView.ViewHolder(root)

    override fun getItemCount() = entries.size

    override fun onCreateViewHolder(parent: ViewGroup, type: Int): Holder {
        val c = parent.context
        val root = LinearLayout(c).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = c.rounded(CARD, 14)
            setPadding(c.dp(8), c.dp(8), c.dp(4), c.dp(8))
            layoutParams = RecyclerView.LayoutParams(-1, -2).apply { setMargins(c.dp(10), c.dp(4), c.dp(10), c.dp(4)) }
        }
        val art = ImageView(c).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = c.rounded(Color.parseColor("#2A2348"), 10)
            clipToOutline = true
        }
        val title = c.label("", 15f).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        val sub = c.label("", 12f, MUTED).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        val texts = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(c.dp(12), 0, c.dp(4), 0)
            addView(title)
            addView(sub)
        }
        val more = c.label("⋮", 22f, MUTED).apply { gravity = Gravity.CENTER; contentDescription = "Options" }
        root.addView(art, LinearLayout.LayoutParams(c.dp(48), c.dp(48)))
        root.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(more, LinearLayout.LayoutParams(c.dp(40), c.dp(48)))
        return Holder(root, art, title, sub, more)
    }

    override fun onBindViewHolder(h: Holder, position: Int) {
        val e = entries[position]
        h.title.text = e.title
        h.sub.text = e.subtitle
        h.art.load(e.art) { error(android.R.drawable.ic_media_play) }
        h.more.visibility = if (e.menu == null) View.GONE else View.VISIBLE
        h.more.setOnClickListener { e.menu?.invoke() }
        h.itemView.setOnClickListener { e.click() }
    }
}

class MusicActivity : ComponentActivity() {
    private val sections = listOf("Songs", "Albums", "Artists", "Folders", "Playlists", "Recent")
    private var section = 0
    private var group: String? = null
    private var tracks = listOf<Track>()
    private lateinit var store: MusicStore
    private val adapter = EntryAdapter()
    private val chips = mutableListOf<TextView>()
    private lateinit var search: EditText
    private lateinit var status: TextView
    private lateinit var mini: LinearLayout
    private lateinit var miniTitle: TextView
    private lateinit var miniPlay: TextView
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    private val permission =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { load() }

    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            group = null
            render()
        }
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = updateMini()
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        store = MusicStore(this)
        section = state?.getInt("section") ?: 0
        group = state?.getString("group")

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true }
        root.addView(label("Music", 22f).apply { setPadding(dp(16), dp(14), dp(16), dp(8)) })
        search = EditText(this).apply {
            hint = "Gaana, artist ya album dhoondo"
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
        root.addView(search, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(10), 0, dp(10), 0) })
        val row = LinearLayout(this)
        sections.forEachIndexed { i, name ->
            val chip = label(name).apply {
                setPadding(dp(16), dp(10), dp(16), dp(10))
                setOnClickListener { section = i; group = null; render() }
            }
            chips += chip
            row.addView(chip)
        }
        root.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) })
        status = label("", 12f, MUTED).apply { setPadding(dp(18), dp(4), dp(18), dp(4)) }
        root.addView(status)
        val list = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(context)
            adapter = this@MusicActivity.adapter
        }
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))

        miniTitle = label("", 14f).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        miniPlay = control("▶") {
            controller?.let { if (it.isPlaying) it.pause() else it.play() }
        }
        mini = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(Color.parseColor("#2A2150"), 16)
            setPadding(dp(16), dp(6), dp(8), dp(6))
            visibility = View.GONE
            addView(miniTitle, LinearLayout.LayoutParams(0, -2, 1f))
            addView(miniPlay)
            addView(control("⏭") { controller?.seekToNext() })
            setOnClickListener { nowPlaying() }
        }
        root.addView(mini, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(10), dp(6), dp(10), dp(10)) })
        root.addView(bottomBar(1))
        themed(root)

        onBackPressedDispatcher.addCallback(this, back)
        if (!granted()) {
            val wanted = if (Build.VERSION.SDK_INT >= 33)
                arrayOf(permission, Manifest.permission.POST_NOTIFICATIONS) else arrayOf(permission)
            ask.launch(wanted)
        }
    }

    private fun control(symbol: String, click: () -> Unit) = label(symbol, 20f).apply {
        gravity = Gravity.CENTER
        minWidth = dp(48)
        minHeight = dp(48)
        setOnClickListener { click() }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("section", section)
        out.putString("group", group)
    }

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, MusicService::class.java))
        val pending = MediaController.Builder(this, token).buildAsync()
        future = pending
        pending.addListener({
            if (pending.isCancelled) return@addListener
            controller = pending.get().also { it.addListener(listener) }
            updateMini()
        }, mainExecutor)
        load()
    }

    override fun onStop() {
        super.onStop()
        controller?.removeListener(listener)
        controller = null
        future?.let { MediaController.releaseFuture(it) }
        future = null
    }

    private fun granted() = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun load() {
        if (!granted()) return render()
        lifecycleScope.launch {
            val prefs = Prefs(this@MusicActivity)
            val hidden = prefs.hidden("audio")
            val shortest = prefs.number("minAudio", 0) * 1000L
            tracks = withContext(Dispatchers.IO) { query() }
                .filter { it.folder !in hidden && it.duration >= shortest }
            render()
        }
    }

    private fun query(): List<Track> {
        val m = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        @Suppress("DEPRECATION")
        val columns = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATA,
        )
        val found = mutableListOf<Track>()
        contentResolver.query(m, columns, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null,
            MediaStore.Audio.Media.TITLE + " COLLATE NOCASE")?.use { c ->
            while (c.moveToNext()) {
                val folder = c.getString(6)?.substringBeforeLast('/')?.substringAfterLast('/') ?: "Storage"
                found += Track(
                    ContentUris.withAppendedId(m, c.getLong(0)).toString(),
                    c.getString(1) ?: "Unknown", c.getString(2) ?: "Unknown artist",
                    c.getString(3) ?: "Unknown album", folder, c.getLong(5),
                    ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), c.getLong(4)),
                )
            }
        }
        return found
    }

    private fun render() {
        chips.forEachIndexed { i, chip -> chip.setTextColor(if (i == section) ACCENT else MUTED) }
        back.isEnabled = group != null
        if (!granted()) {
            status.text = "Music dikhane ke liye audio permission chahiye. Yahan dabao."
            status.setOnClickListener { ask.launch(arrayOf(permission)) }
            adapter.entries = emptyList()
            return
        }
        status.setOnClickListener(null)
        val q = search.text.toString().trim().lowercase()
        val matching = tracks.filter { q.isEmpty() || "${it.title} ${it.artist} ${it.album}".lowercase().contains(q) }
        val byUri = tracks.associateBy { it.uri }
        val open = group
        adapter.entries = when (section) {
            0 -> songs(matching)
            1, 2, 3 -> {
                val key: (Track) -> String = when (section) {
                    1 -> { t -> t.album }
                    2 -> { t -> t.artist }
                    else -> { t -> t.folder }
                }
                if (open != null) songs(matching.filter { key(it) == open })
                else matching.groupBy(key).toSortedMap(String.CASE_INSENSITIVE_ORDER).map { (name, items) ->
                    Entry(name, "${items.size} songs", items.first().art, { group = name; render() })
                }
            }
            4 -> if (open != null) songs(store.tracks(open).mapNotNull { byUri[it] }, open)
            else listOf(Entry("+ Nayi playlist", "Banane ke liye dabao", null, { newPlaylist(null) })) +
                store.names().map { name ->
                    Entry(name, "${store.tracks(name).size} songs", null, { group = name; render() },
                        { confirmDelete(name) })
                }
            else -> songs(store.recent().mapNotNull { byUri[it] })
        }
        status.text = (open?.let { "$it  •  " } ?: "") + "${adapter.entries.size} items"
    }

    private fun songs(list: List<Track>, playlist: String? = null) = list.mapIndexed { i, t ->
        Entry(t.title, "${t.artist}  •  ${Logic.time(t.duration)}", t.art, { play(list, i) }, {
            if (playlist == null) choosePlaylist(t) else {
                store.save(playlist, store.tracks(playlist) - t.uri)
                toast("Playlist se hataya")
                render()
            }
        })
    }

    private fun play(list: List<Track>, index: Int) {
        val c = controller ?: return toast("Player abhi taiyar nahi, dobara dabao")
        c.setMediaItems(list.map { t ->
            MediaItem.Builder().setMediaId(t.uri).setUri(t.uri).setMediaMetadata(
                MediaMetadata.Builder().setTitle(t.title).setArtist(t.artist).setArtworkUri(t.art).build()).build()
        }, index, 0)
        c.setPlaybackSpeed(1f)
        c.prepare()
        c.play()
    }

    private fun updateMini() {
        val c = controller ?: return
        mini.visibility = if (c.mediaItemCount == 0) View.GONE else View.VISIBLE
        miniTitle.text = c.mediaMetadata.title ?: "Playing"
        miniPlay.text = if (c.isPlaying) "⏸" else "▶"
    }

    private fun nowPlaying() {
        val c = controller ?: return
        val dialog = Dialog(this, android.R.style.Theme_Material_NoActionBar)
        val title = label(c.mediaMetadata.title?.toString() ?: "", 20f).apply { gravity = Gravity.CENTER }
        val artist = label(c.mediaMetadata.artist?.toString() ?: "", 14f, MUTED).apply { gravity = Gravity.CENTER }
        val art = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(CARD, 24)
            clipToOutline = true
            load(c.mediaMetadata.artworkUri) { error(android.R.drawable.ic_media_play) }
        }
        val controls = PlayerControlView(this).apply {
            showTimeoutMs = 0
            setShowShuffleButton(true)
            setRepeatToggleModes(RepeatModeUtil.REPEAT_TOGGLE_MODE_ONE or RepeatModeUtil.REPEAT_TOGGLE_MODE_ALL)
            player = c
        }
        val extras = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            addView(control("Sleep timer") { sleepTimer() }.apply { textSize = 14f; setPadding(dp(16), 0, dp(16), 0) })
            addView(control("Equalizer") { equalizer() }.apply { textSize = 14f; setPadding(dp(16), 0, dp(16), 0) })
        }
        val follow = object : Player.Listener {
            override fun onMediaMetadataChanged(metadata: MediaMetadata) {
                title.text = metadata.title
                artist.text = metadata.artist
                art.load(metadata.artworkUri) { error(android.R.drawable.ic_media_play) }
            }
        }
        c.addListener(follow)
        dialog.setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            fitsSystemWindows = true
            setBackgroundColor(Color.parseColor("#0E0B1A"))
            addView(art, LinearLayout.LayoutParams(dp(240), 0, 1f).apply { setMargins(0, dp(24), 0, dp(16)) })
            addView(title)
            addView(artist)
            addView(extras)
            addView(controls)
        })
        dialog.setOnDismissListener {
            c.removeListener(follow)
            controls.player = null
        }
        dialog.show()
    }

    private fun sleepTimer() {
        val minutes = intArrayOf(0, 15, 30, 45, 60)
        val left = (MusicService.sleepAt - SystemClock.elapsedRealtime()) / 60_000 + 1
        AlertDialog.Builder(this)
            .setTitle(if (MusicService.sleepAt > 0) "Sleep timer ($left min baaki)" else "Sleep timer")
            .setItems(minutes.map { if (it == 0) "Band" else "$it minute" }.toTypedArray()) { _, i ->
                MusicService.instance?.setSleep(minutes[i])
            }.show()
    }

    private fun equalizer() {
        val service = MusicService.instance ?: return
        val presets = service.presets()
        if (presets.isEmpty()) return toast("Is phone par equalizer nahi mila")
        AlertDialog.Builder(this).setTitle("Equalizer")
            .setItems((listOf("Band") + presets).toTypedArray()) { _, i -> service.usePreset(i - 1) }.show()
    }

    private fun choosePlaylist(t: Track) {
        val names = store.names()
        AlertDialog.Builder(this).setTitle("Playlist mein daalo")
            .setItems((listOf("+ Nayi playlist") + names).toTypedArray()) { _, i ->
                if (i == 0) newPlaylist(t.uri) else add(names[i - 1], t.uri)
            }.show()
    }

    private fun add(name: String, uri: String) {
        store.save(name, (store.tracks(name) + uri).distinct())
        toast("$name mein add ho gaya")
        render()
    }

    private fun newPlaylist(first: String?) {
        val input = EditText(this)
        AlertDialog.Builder(this).setTitle("Playlist ka naam").setView(input)
            .setPositiveButton("Banao") { _, _ ->
                val name = input.text.toString().trim()
                when {
                    name.isEmpty() -> toast("Naam likho")
                    name in store.names() -> toast("Ye naam pehle se hai")
                    else -> {
                        store.save(name, listOfNotNull(first))
                        render()
                    }
                }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun confirmDelete(name: String) {
        AlertDialog.Builder(this).setTitle("$name hataayein?")
            .setPositiveButton("Hatao") { _, _ -> store.delete(name); render() }
            .setNegativeButton("Cancel", null).show()
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
}
