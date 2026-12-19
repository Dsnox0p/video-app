package com.dsnox.aurix

import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.RingtoneManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.imageLoader
import coil.request.Disposable
import coil.request.ImageRequest
import com.google.common.util.concurrent.ListenableFuture
import kotlin.math.max

/** The full music screen: a turning record with a live spectrum, controls, equalizer, queue and player themes. */
class NowPlayingActivity : ComponentActivity() {
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var store: MusicStore
    private lateinit var background: PlayerBackground
    private lateinit var vinyl: VinylView
    private lateinit var titleView: TextView
    private lateinit var artistView: TextView
    private lateinit var seek: SeekBar
    private lateinit var elapsed: TextView
    private lateinit var total: TextView
    private lateinit var play: ImageView
    private lateinit var shuffle: ImageView
    private lateinit var repeat: ImageView
    private lateinit var heart: TextView
    private lateinit var layer: FrameLayout
    private var artLoad: Disposable? = null
    private var artUri: Uri? = null
    private var touching = false
    private var sheetOpen = false

    private val ui get() = getSharedPreferences("playerui", MODE_PRIVATE)

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh()
    }

    private val tick = object : Runnable {
        override fun run() {
            progress()
            handler.postDelayed(this, 400)
        }
    }

    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = closeSheet()
    }

    // ---- building the screen ----------------------------------------------------------------------

    private fun button(res: Int, description: String, size: Int = 48, click: () -> Unit) = ImageView(this).apply {
        setImageResource(res)
        scaleType = ImageView.ScaleType.CENTER
        setColorFilter(Color.WHITE)
        contentDescription = description
        setOnClickListener { click() }
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        store = MusicStore(this)
        background = PlayerBackground(this, ui.getInt("theme", 0))
        vinyl = VinylView(this)
        titleView = label("", 17f).apply {
            gravity = Gravity.CENTER
            setSingleLine()
            ellipsize = TextUtils.TruncateAt.MARQUEE
            marqueeRepeatLimit = -1
            isSelected = true
        }
        artistView = label("", 13f, MUTED).apply { gravity = Gravity.CENTER; setSingleLine() }

        val top = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(button(R.drawable.ic_back, "Back") { finish() })
            addView(titleView, LinearLayout.LayoutParams(0, -2, 1f))
            addView(button(R.drawable.ic_share, "Share") { share() })
        }

        heart = label("\u2665", 24f).apply {
            gravity = Gravity.CENTER
            contentDescription = "Favourite"
            setOnClickListener { toggleFavourite() }
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        }
        val actions = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            addView(heart)
            addView(button(R.drawable.ic_plus, "Add to playlist") { addToPlaylist() })
            addView(button(R.drawable.ic_moon, "Sleep timer") { sleepTimer() })
            addView(button(R.drawable.ic_eq, "Equalizer") { equalizerSheet() })
            addView(button(R.drawable.ic_more, "More") { menuSheet() })
        }

        elapsed = label("0:00", 12f, MUTED)
        total = label("0:00", 12f, MUTED)
        seek = SeekBar(this).apply {
            progressTintList = ColorStateList.valueOf(ACCENT)
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#55FFFFFF"))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                    if (fromUser) elapsed.text = Logic.time(value.toLong())
                }
                override fun onStartTrackingTouch(bar: SeekBar) { touching = true }
                override fun onStopTrackingTouch(bar: SeekBar) {
                    touching = false
                    controller?.seekTo(bar.progress.toLong())
                }
            })
        }
        val seekRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(elapsed)
            addView(seek, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(6), 0, dp(6), 0) })
            addView(total)
        }

        shuffle = button(R.drawable.ic_shuffle, "Shuffle") { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
        repeat = button(R.drawable.ic_loop, "Repeat") {
            controller?.let {
                it.repeatMode = when (it.repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
            }
        }
        play = button(R.drawable.ic_play, "Play or pause", 64) {
            controller?.let { if (it.isPlaying) it.pause() else it.play() }
        }.apply { background = rounded(Color.parseColor("#33FFFFFF"), 32) }
        val controls = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            addView(shuffle)
            addView(button(R.drawable.ic_prev, "Previous", 52) { controller?.seekToPrevious() })
            addView(play, LinearLayout.LayoutParams(dp(64), dp(64)).apply { setMargins(dp(8), 0, dp(8), 0) })
            addView(button(R.drawable.ic_next, "Next", 52) { controller?.seekToNext() })
            addView(repeat)
        }
        val queue = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            addView(label("\u2630  Queue", 14f).apply {
                setPadding(dp(20), dp(10), dp(20), dp(10))
                contentDescription = "Queue"
                setOnClickListener { queueSheet() }
            })
        }

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(top)
            addView(artistView)
            addView(vinyl, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(actions)
            addView(seekRow, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(16), 0, dp(16), 0) })
            addView(controls)
            addView(queue)
        }
        layer = FrameLayout(this).apply { visibility = View.GONE }
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(background, FrameLayout.LayoutParams(-1, -1))
            addView(page, FrameLayout.LayoutParams(-1, -1))
            addView(layer, FrameLayout.LayoutParams(-1, -1))
        })
        onBackPressedDispatcher.addCallback(this, back)
    }

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, MusicService::class.java))
        val pending = MediaController.Builder(this, token).buildAsync()
        future = pending
        pending.addListener({
            if (pending.isCancelled) return@addListener
            controller = pending.get().also { it.addListener(listener) }
            if (controller?.mediaItemCount == 0) {
                Toast.makeText(this, "Koi gaana nahi chal raha", Toast.LENGTH_SHORT).show()
                finish()
            } else refresh()
        }, mainExecutor)
        handler.post(tick)
    }

    override fun onStop() {
        super.onStop()
        handler.removeCallbacks(tick)
        controller?.removeListener(listener)
        controller = null
        future?.let { MediaController.releaseFuture(it) }
        future = null
        vinyl.playing = false
    }

    // ---- showing what is playing ------------------------------------------------------------------

    private fun refresh() {
        val c = controller ?: return
        val meta = c.mediaMetadata
        titleView.text = meta.title ?: "Playing"
        artistView.text = meta.artist ?: ""
        vinyl.playing = c.isPlaying
        play.setImageResource(if (c.isPlaying) R.drawable.ic_pause else R.drawable.ic_play)
        shuffle.alpha = if (c.shuffleModeEnabled) 1f else 0.45f
        shuffle.setColorFilter(if (c.shuffleModeEnabled) ACCENT else Color.WHITE)
        repeat.setImageResource(if (c.repeatMode == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat1 else R.drawable.ic_loop)
        repeat.alpha = if (c.repeatMode == Player.REPEAT_MODE_OFF) 0.45f else 1f
        repeat.setColorFilter(if (c.repeatMode == Player.REPEAT_MODE_OFF) Color.WHITE else ACCENT)
        heart.setTextColor(if (isFavourite()) ACCENT else Color.WHITE)
        if (meta.artworkUri != artUri) {
            artUri = meta.artworkUri
            artLoad?.dispose()
            val uri = artUri
            if (uri == null) vinyl.setArt(null) else artLoad = imageLoader.enqueue(
                ImageRequest.Builder(this).data(uri).size(512).allowHardware(false)
                    .target(onSuccess = { vinyl.setArt(bitmapOf(it)) }, onError = { vinyl.setArt(null) }).build())
        }
        progress()
    }

    private fun bitmapOf(d: Drawable): Bitmap {
        if (d is BitmapDrawable && d.bitmap != null) return d.bitmap
        val b = Bitmap.createBitmap(max(1, d.intrinsicWidth), max(1, d.intrinsicHeight), Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, b.width, b.height)
        d.draw(Canvas(b))
        return b
    }

    private fun progress() {
        val c = controller ?: return
        val duration = c.duration.takeIf { it > 0 } ?: 0L
        seek.max = duration.toInt()
        total.text = Logic.time(duration)
        if (!touching) {
            seek.progress = c.currentPosition.coerceIn(0, duration).toInt()
            elapsed.text = Logic.time(c.currentPosition)
        }
    }

    private fun current(): MediaItem? = controller?.currentMediaItem
    private fun currentUri(): String? = current()?.mediaId

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    // ---- favourites, playlists, share --------------------------------------------------------------

    private fun isFavourite() = currentUri()?.let { it in store.tracks(FAVOURITES) } == true

    private fun toggleFavourite() {
        val uri = currentUri() ?: return
        val now = store.tracks(FAVOURITES)
        store.save(FAVOURITES, if (uri in now) now - uri else (now + uri).distinct())
        refresh()
    }

    private fun addToPlaylist() {
        val uri = currentUri() ?: return
        val names = store.names()
        AlertDialog.Builder(this).setTitle("Playlist mein daalo")
            .setItems((listOf("+ Nayi playlist") + names).toTypedArray()) { _, i ->
                if (i == 0) {
                    val input = android.widget.EditText(this)
                    AlertDialog.Builder(this).setTitle("Playlist ka naam").setView(input)
                        .setPositiveButton("Banao") { _, _ ->
                            val name = input.text.toString().trim()
                            if (name.isEmpty()) toast("Naam likho") else if (name in store.names()) toast("Ye naam pehle se hai")
                            else {
                                store.save(name, listOf(uri))
                                toast("$name mein add ho gaya")
                            }
                        }.setNegativeButton("Cancel", null).show()
                } else {
                    store.save(names[i - 1], (store.tracks(names[i - 1]) + uri).distinct())
                    toast("${names[i - 1]} mein add ho gaya")
                }
            }.show()
    }

    private fun share() {
        val uri = currentUri() ?: return
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "audio/*"
            putExtra(Intent.EXTRA_STREAM, Uri.parse(uri))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, "Share"))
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

    // ---- bottom sheets ----------------------------------------------------------------------------

    private fun openSheet(content: View) {
        layer.removeAllViews()
        layer.addView(View(this).apply {
            setBackgroundColor(Color.parseColor("#88000000"))
            setOnClickListener { closeSheet() }
        }, FrameLayout.LayoutParams(-1, -1))
        content.setOnClickListener { }
        layer.addView(content, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        layer.visibility = View.VISIBLE
        sheetOpen = true
        back.isEnabled = true
    }

    private fun closeSheet() {
        layer.visibility = View.GONE
        layer.removeAllViews()
        sheetOpen = false
        back.isEnabled = false
    }

    private fun sheetBox() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(Color.parseColor("#2A2A2D"))
            cornerRadii = floatArrayOf(dp(18).toFloat(), dp(18).toFloat(), dp(18).toFloat(), dp(18).toFloat(), 0f, 0f, 0f, 0f)
        }
        setPadding(0, dp(8), 0, dp(16))
    }

    private fun row(res: Int?, text: String, value: String? = null, click: () -> Unit) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(20), dp(8), dp(20), dp(8))
        minimumHeight = dp(56)
        addView(if (res != null) ImageView(context).apply {
            setImageResource(res)
            setColorFilter(Color.parseColor("#C9C9CE"))
        } else label(value ?: "", 13f, Color.parseColor("#C9C9CE")).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(dp(28), dp(28)))
        addView(label(text, 17f), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(18) })
        setOnClickListener { click() }
    }

    fun menuSheet() {
        val speed = controller?.playbackParameters?.speed ?: 1f
        val box = sheetBox()
        box.addView(row(R.drawable.ic_audio, "Set as ringtone") { closeSheet(); ringtone() })
        box.addView(row(R.drawable.ic_plus, "Add to playlist") { closeSheet(); addToPlaylist() })
        box.addView(row(null, "Speed play", String.format(java.util.Locale.US, "%.1fx", speed)) { closeSheet(); speedChoice() })
        box.addView(row(R.drawable.ic_star, "Player theme") { themeSheet() })
        box.addView(row(R.drawable.ic_info, "File info") { closeSheet(); fileInfo() })
        openSheet(box)
    }

    private fun speedChoice() {
        val speeds = floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
        AlertDialog.Builder(this).setTitle("Speed play")
            .setItems(speeds.map { "${it}x" }.toTypedArray()) { _, i -> controller?.setPlaybackSpeed(speeds[i]) }.show()
    }

    private fun ringtone() {
        val uri = currentUri()?.let { Uri.parse(it) } ?: return
        if (!Settings.System.canWrite(this)) {
            AlertDialog.Builder(this).setTitle("Permission chahiye")
                .setMessage("Ringtone badalne ke liye Nova Player ko \"Modify system settings\" ki ijazat do.")
                .setPositiveButton("Settings kholo") { _, _ ->
                    startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
                }.setNegativeButton("Cancel", null).show()
            return
        }
        try {
            RingtoneManager.setActualDefaultRingtoneUri(this, RingtoneManager.TYPE_RINGTONE, uri)
            toast("Ringtone set ho gaya")
        } catch (e: RuntimeException) {
            toast("Ringtone set nahi ho paya")
        }
    }

    private fun fileInfo() {
        val item = current() ?: return
        val uri = Uri.parse(item.mediaId)
        val lines = mutableListOf<String>()
        lines += "Title: ${item.mediaMetadata.title ?: "-"}"
        lines += "Artist: ${item.mediaMetadata.artist ?: "-"}"
        try {
            @Suppress("DEPRECATION")
            contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DURATION, MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.DATA),
                null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    lines += "File: ${c.getString(0)}"
                    lines += "Size: ${Logic.size(c.getLong(1))}"
                    lines += "Length: ${Logic.time(c.getLong(2))}"
                    lines += "Type: ${c.getString(3)}"
                    c.getString(4)?.let { lines += "Path: $it" }
                }
            }
        } catch (_: RuntimeException) {
        }
        AlertDialog.Builder(this).setTitle("File info").setMessage(lines.joinToString("\n"))
            .setPositiveButton("OK", null).show()
    }

    fun queueSheet() {
        val c = controller ?: return
        val box = sheetBox()
        val title = label("", 20f).apply { typeface = Typeface.DEFAULT_BOLD }
        box.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(button(R.drawable.ic_back, "Close", 48) { closeSheet() }.apply { rotation = -90f })
            addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        })
        val adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun getItemCount() = c.mediaItemCount
            override fun onCreateViewHolder(parent: ViewGroup, type: Int): RecyclerView.ViewHolder {
                val root = LinearLayout(parent.context).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(16), dp(8), dp(8), dp(8))
                    layoutParams = RecyclerView.LayoutParams(-1, -2)
                }
                root.addView(label("", 14f, MUTED).apply { gravity = Gravity.CENTER; tag = "n" }, LinearLayout.LayoutParams(dp(34), -2))
                root.addView(LinearLayout(parent.context).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(label("", 16f).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END; tag = "t" })
                    addView(label("", 12f, MUTED).apply { setSingleLine(); tag = "a" })
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(8), 0, dp(8), 0) })
                root.addView(label("\u2715", 18f, MUTED).apply { gravity = Gravity.CENTER; tag = "x"; contentDescription = "Remove" },
                    LinearLayout.LayoutParams(dp(44), dp(44)))
                return object : RecyclerView.ViewHolder(root) {}
            }

            override fun onBindViewHolder(h: RecyclerView.ViewHolder, i: Int) {
                val item = c.getMediaItemAt(i)
                val now = i == c.currentMediaItemIndex
                val tint = if (now) ACCENT else Color.WHITE
                h.itemView.findViewWithTag<TextView>("n").apply { text = if (now) "\u25B6" else "${i + 1}"; setTextColor(if (now) ACCENT else MUTED) }
                h.itemView.findViewWithTag<TextView>("t").apply { text = item.mediaMetadata.title ?: "Song"; setTextColor(tint) }
                h.itemView.findViewWithTag<TextView>("a").text = item.mediaMetadata.artist ?: ""
                h.itemView.setOnClickListener { c.seekTo(i, 0); c.play(); notifyDataSetChanged() }
                h.itemView.findViewWithTag<TextView>("x").setOnClickListener {
                    val at = h.bindingAdapterPosition
                    if (at == RecyclerView.NO_POSITION) return@setOnClickListener
                    c.removeMediaItem(at)
                    notifyItemRemoved(at)
                    title.text = "${c.mediaItemCount} songs"
                    if (c.mediaItemCount == 0) finish()
                }
            }
        }
        title.text = "${c.mediaItemCount} songs"
        box.addView(RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(context)
            this.adapter = adapter
            layoutParams = LinearLayout.LayoutParams(-1, (resources.displayMetrics.heightPixels * 0.45f).toInt())
            scrollToPosition(max(0, c.currentMediaItemIndex - 1))
        })
        openSheet(box)
    }

    fun equalizerSheet() {
        val service = MusicService.instance ?: return toast("Player abhi taiyar nahi, dobara dabao")
        val state = service.eqState() ?: return toast("Is phone par equalizer nahi mila")
        val box = sheetBox()
        val sliders = mutableListOf<VerticalSlider>()
        var selected = state.preset
        val chips = mutableListOf<TextView>()

        box.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(20), 0)
            addView(label("\u2039", 30f).apply {
                gravity = Gravity.CENTER
                contentDescription = "Back"
                setOnClickListener { closeSheet() }
            }, LinearLayout.LayoutParams(dp(48), dp(48)))
            addView(label("Equalizer", 18f), LinearLayout.LayoutParams(0, -2, 1f))
            val status = label(if (state.on) "ON" else "OFF", 16f)
            addView(status)
            addView(Switch(context).apply {
                isChecked = state.on
                thumbTintList = ColorStateList.valueOf(Color.WHITE)
                trackTintList = ColorStateList.valueOf(ACCENT)
                setOnCheckedChangeListener { _, on -> service.setEqOn(on); status.text = if (on) "ON" else "OFF" }
            }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(12) })
        })

        fun paintChips() = chips.forEachIndexed { i, chip ->
            chip.background = if (i == selected) rounded(ACCENT, 20) else android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.parseColor("#AAAAAF"))
            }
            chip.setTextColor(if (i == selected) Color.BLACK else Color.WHITE)
        }
        val chipRow = LinearLayout(this).apply { setPadding(dp(16), dp(6), dp(8), dp(6)) }
        state.presets.forEachIndexed { i, name ->
            val chip = label(name, 15f).apply {
                setPadding(dp(18), dp(8), dp(18), dp(8))
                setOnClickListener {
                    service.usePreset(i)
                    selected = i
                    service.eqState()?.bands?.forEachIndexed { b, band -> sliders.getOrNull(b)?.setLevel(band.level) }
                    paintChips()
                }
            }
            chips += chip
            chipRow.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
        }
        paintChips()
        box.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chipRow) })

        val bandRow = LinearLayout(this).apply { setPadding(dp(8), dp(14), dp(8), dp(4)) }
        state.bands.forEachIndexed { i, band ->
            val slider = VerticalSlider(this, state.min, state.max, band.level) { level ->
                service.setBand(i, level)
                selected = -1
                paintChips()
            }
            sliders += slider
            bandRow.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                addView(slider, LinearLayout.LayoutParams(dp(56), dp(150)))
                addView(label("${band.hz}Hz", 12f, Color.parseColor("#D0D0D5")))
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        box.addView(bandRow)

        var reverbIndex = service.reverbIndex()
        val reverbName = label(MusicService.reverbNames.getOrElse(reverbIndex) { "None" }, 16f, ACCENT)
        box.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
            addView(label("Reverb", 17f), LinearLayout.LayoutParams(dp(110), -2))
            addView(reverbName)
            addView(label("  \u25BE", 16f, ACCENT))
            setOnClickListener {
                AlertDialog.Builder(context).setTitle("Reverb")
                    .setItems(MusicService.reverbNames.toTypedArray()) { _, i ->
                        reverbIndex = i
                        service.setReverb(i)
                        reverbName.text = MusicService.reverbNames[i]
                    }.show()
            }
        })

        fun strength(name: String, value: Int, set: (Int) -> Unit) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(label(name, 17f))
            addView(SeekBar(context).apply {
                max = 1000
                progress = value
                progressTintList = ColorStateList.valueOf(Color.WHITE)
                thumbTintList = ColorStateList.valueOf(Color.WHITE)
                progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#77FFFFFF"))
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar, v: Int, fromUser: Boolean) { if (fromUser) set(v) }
                    override fun onStartTrackingTouch(bar: SeekBar) { bar.parent.requestDisallowInterceptTouchEvent(true) }
                    override fun onStopTrackingTouch(bar: SeekBar) {}
                })
            })
        }
        box.addView(LinearLayout(this).apply {
            setPadding(dp(20), dp(8), dp(20), dp(8))
            addView(strength("Bass Booster", service.bassLevel()) { service.setBass(it) },
                LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(10) })
            addView(strength("Virtualizer", service.virtualLevel()) { service.setVirtual(it) },
                LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(10) })
        })
        openSheet(ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(box) }.let { scroll ->
            FrameLayout(this).apply { addView(scroll) }
        })
    }

    fun themeSheet() {
        val unlocked = ui.getStringSet("unlocked", setOf("0", "1")) ?: setOf("0", "1")
        val current = ui.getInt("theme", 0)
        val box = sheetBox()
        box.addView(label("Player themes", 18f).apply { setPadding(dp(20), dp(8), dp(20), dp(10)) })
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(12), 0) }
        PlayerBackground.NAMES.chunked(2).forEachIndexed { rowIndex, names ->
            val line = LinearLayout(this)
            names.forEachIndexed { col, name ->
                val index = rowIndex * 2 + col
                val open = index.toString() in unlocked
                line.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    addView(FrameLayout(context).apply {
                        background = rounded(Color.BLACK, 14)
                        clipToOutline = true
                        addView(PlayerBackground(context, index), FrameLayout.LayoutParams(-1, -1))
                        addView(label(name, 14f).apply {
                            gravity = Gravity.CENTER
                            typeface = Typeface.DEFAULT_BOLD
                        }, FrameLayout.LayoutParams(-1, -1))
                    }, LinearLayout.LayoutParams(dp(150), dp(110)))
                    addView(label(if (index == current) "In use" else if (open) "Use" else "Explore (AD)", 14f,
                        if (index == current) Color.parseColor("#B07090") else Color.WHITE).apply {
                        gravity = Gravity.CENTER
                        typeface = Typeface.DEFAULT_BOLD
                        background = rounded(if (index == current) Color.parseColor("#5A2338") else Color.parseColor("#FF2E78"), 18)
                        setOnClickListener {
                            when {
                                index == current -> {}
                                open -> { choose(index); closeSheet() }
                                else -> Ads.watchToUnlock(this@NowPlayingActivity) {
                                    ui.edit().putStringSet("unlocked", unlocked + index.toString()).apply()
                                    choose(index)
                                    toast("${PlayerBackground.NAMES[index]} unlock ho gaya")
                                }
                            }
                        }
                    }, LinearLayout.LayoutParams(dp(130), dp(36)).apply { topMargin = dp(8) })
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(12)) })
            }
            grid.addView(line)
        }
        box.addView(ScrollView(this).apply { addView(grid) },
            LinearLayout.LayoutParams(-1, (resources.displayMetrics.heightPixels * 0.5f).toInt()))
        openSheet(box)
    }

    private fun choose(index: Int) {
        ui.edit().putInt("theme", index).apply()
        background.theme = index
    }

    private companion object {
        const val FAVOURITES = "Favorites"
    }
}
