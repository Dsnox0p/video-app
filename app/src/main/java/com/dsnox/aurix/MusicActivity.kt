package com.dsnox.aurix

import android.Manifest
import android.app.AlertDialog
import android.app.Dialog
import android.content.ComponentName
import android.content.ContentUris
import android.content.Intent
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
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(c.dp(10), c.dp(10), c.dp(10), c.dp(10))
            setColorFilter(ACCENT)
            background = c.rounded(Color.parseColor("#29292D"), 10)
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
        h.art.setImageResource(R.drawable.ic_note)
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
    private lateinit var miniPlay: ImageView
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
            hint = I18n.tr("Search song, artist or album")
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
        miniPlay = control(R.drawable.ic_play, true) {
            controller?.let { if (it.isPlaying) it.pause() else it.play() }
        }
        mini = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(Color.parseColor("#232327"), 16)
            setPadding(dp(16), dp(6), dp(8), dp(6))
            visibility = View.GONE
            addView(miniTitle, LinearLayout.LayoutParams(0, -2, 1f))
            addView(control(R.drawable.ic_prev, false) { controller?.seekToPrevious() }, LinearLayout.LayoutParams(dp(44), dp(44)))
            addView(miniPlay, LinearLayout.LayoutParams(dp(44), dp(44)).apply { setMargins(dp(4), 0, dp(4), 0) })
            addView(control(R.drawable.ic_next, false) { controller?.seekToNext() }, LinearLayout.LayoutParams(dp(44), dp(44)))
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

    private fun control(icon: Int, filled: Boolean, click: () -> Unit) = ImageView(this).apply {
        setImageResource(icon)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        val pad = dp(if (filled) 9 else 10)
        setPadding(pad, pad, pad, pad)
        if (filled) {
            background = rounded(ACCENT, 22)
            setColorFilter(Color.BLACK)
        } else setColorFilter(Color.WHITE)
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
            status.text = I18n.tr("Audio permission is needed to show music. Tap here.")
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
            else listOf(Entry("+ New playlist", "Tap to create", null, { newPlaylist(null) })) +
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
                toast("Removed from playlist")
                render()
            }
        })
    }

    private fun play(list: List<Track>, index: Int) {
        val c = controller ?: return toast("The player is not ready yet, tap again")
        c.setMediaItems(list.map { t ->
            MediaItem.Builder().setMediaId(t.uri).setUri(t.uri).setMediaMetadata(
                MediaMetadata.Builder().setTitle(t.title).setArtist(t.artist).build()).build()
        }, index, 0)
        c.setPlaybackSpeed(1f)
        c.prepare()
        c.play()
    }

    private fun updateMini() {
        val c = controller ?: return
        mini.visibility = if (c.mediaItemCount == 0) View.GONE else View.VISIBLE
        miniTitle.text = c.mediaMetadata.title ?: "Playing"
        miniPlay.setImageResource(if (c.isPlaying) R.drawable.ic_pause else R.drawable.ic_play)
    }

    private fun nowPlaying() {
        if ((controller?.mediaItemCount ?: 0) > 0) startActivity(Intent(this, NowPlayingActivity::class.java))
    }

    private fun choosePlaylist(t: Track) {
        val names = store.names()
        AlertDialog.Builder(this).setTitle(I18n.tr("Add to playlist"))
            .setItems((listOf("+ New playlist") + names).toTypedArray()) { _, i ->
                if (i == 0) newPlaylist(t.uri) else add(names[i - 1], t.uri)
            }.show()
    }

    private fun add(name: String, uri: String) {
        store.save(name, (store.tracks(name) + uri).distinct())
        toast("Added to $name")
        render()
    }

    private fun newPlaylist(first: String?) {
        val input = EditText(this)
        AlertDialog.Builder(this).setTitle(I18n.tr("Playlist name")).setView(input)
            .setPositiveButton(I18n.tr("Create")) { _, _ ->
                val name = input.text.toString().trim()
                when {
                    name.isEmpty() -> toast("Enter a name")
                    name in store.names() -> toast("This name already exists")
                    else -> {
                        store.save(name, listOfNotNull(first))
                        render()
                    }
                }
            }.setNegativeButton(I18n.tr("Cancel"), null).show()
    }

    private fun confirmDelete(name: String) {
        AlertDialog.Builder(this).setTitle("Delete playlist $name?")
            .setPositiveButton(I18n.tr("Delete")) { _, _ -> store.delete(name); render() }
            .setNegativeButton(I18n.tr("Cancel"), null).show()
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
}
