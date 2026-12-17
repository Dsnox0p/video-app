package com.dsnox.aurix

import android.app.AlertDialog
import android.app.PictureInPictureParams
import android.content.ComponentName
import android.app.Dialog
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.media.audiofx.AudioEffect
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.Window
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.SeekBar
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.view.GestureDetector
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.DefaultTimeBar
import androidx.media3.ui.PlayerView
import java.io.File
import kotlin.math.abs

object PlayQueue {
    var videos: List<Video> = emptyList()
}

class PlayerActivity : ComponentActivity() {
    private lateinit var view: PlayerView
    private lateinit var bar: LinearLayout
    private lateinit var store: Store
    private lateinit var prefs: Prefs
    private var zoom = 1f
    private var player: ExoPlayer? = null
    private var speed = 1f
    private var subtitle: Uri? = null
    private var subtitleOffset = 0L
    private lateinit var barHolder: HorizontalScrollView
    private lateinit var lockIcon: ImageView
    private lateinit var night: View
    private var locked = false
    private var mirror = false
    private var loop = false
    private var sleepJob: Runnable? = null

    private val pickSubtitle = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            subtitle = uri
            subtitleOffset = 0
        }
        // The player may not exist yet: onStart builds it with the chosen file.
        player?.let { reload(it.currentPosition) }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        store = Store(this)
        prefs = Prefs(this)
        state?.let {
            speed = it.getFloat("speed", 1f)
            subtitle = it.getString("subtitle")?.let(Uri::parse)
            subtitleOffset = it.getLong("offset")
        }
        view = PlayerView(this).apply {
            setShowSubtitleButton(true)
            setShowNextButton(true)
            setShowPreviousButton(true)
        }
        bar = LinearLayout(this).apply {
            gravity = Gravity.END
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        button("Lock") { lock() }
        button("Background") { background() }
        button("Speed") { chooseSpeed() }
        button("Audio") { chooseAudio() }
        button("Subtitle") { subtitleMenu() }
        button("Fit") { cycleResize() }
        button("Rotate") { rotate() }
        button("Shot") { screenshot() }
        if (packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) button("Popup") { pip() }
        button("More") { moreSheet() }
        barHolder = HorizontalScrollView(this).apply {
            isFillViewport = true
            isHorizontalScrollBarEnabled = false
            addView(bar)
        }
        applyOrientation()
        if (prefs.on("fixedRatio", false)) view.resizeMode = prefs.number("ratio", AspectRatioFrameLayout.RESIZE_MODE_FIT)
        view.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { barHolder.visibility = if (locked) View.GONE else it })
        setContentView(FrameLayout(this).apply {
            addView(view)
            addView(barHolder, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        })
        view.findViewById<DefaultTimeBar>(androidx.media3.ui.R.id.exo_progress)?.apply {
            setPlayedColor(ACCENT)
            setScrubberColor(ACCENT)
        }
        addGestures()
        night = View(this).apply {
            setBackgroundColor(Color.argb(95, 255, 120, 0))
            visibility = View.GONE
        }
        addContentView(night, FrameLayout.LayoutParams(-1, -1))
        lockIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_lock)
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = "Unlock"
            background = rounded(Color.parseColor("#CC1C1C1F"), 28)
            visibility = View.GONE
            setOnClickListener { unlock() }
        }
        addContentView(lockIcon, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER_VERTICAL or Gravity.START)
            .apply { marginStart = dp(20) })
        if (prefs.on("clock", false)) addClock()
    }

    private fun addClock() {
        val battery = getSystemService(BATTERY_SERVICE) as BatteryManager
        val box = LinearLayout(this).apply {
            setPadding(dp(14), dp(4), dp(14), dp(4))
            val level = label("", 12f, Color.LTGRAY)
            addView(TextClock(context).apply {
                setTextColor(Color.LTGRAY)
                textSize = 12f
                // TextClock updates once a minute; refresh the battery figure with it.
                addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                    level.text = "  ${battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%"
                }
            })
            addView(level)
        }
        addContentView(box, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END))
    }

    private fun applyOrientation() {
        requestedOrientation = when (prefs.number("orientation", 0)) {
            1 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            2 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        }
    }

    private fun rotate() {
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        prefs.set("orientation", if (landscape) 2 else 1)
        applyOrientation()
        toast(if (landscape) "Portrait lock" else "Landscape lock")
    }

    private fun setting(key: String) = prefs.on(key)

    private fun button(text: String, click: () -> Unit) {
        val b = label(text, 13f).apply {
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = rounded(Color.parseColor("#99000000"), 18)
            setOnClickListener { click() }
        }
        bar.addView(b, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) })
    }

    override fun onWindowFocusChanged(focus: Boolean) {
        super.onWindowFocusChanged(focus)
        if (!focus) return
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.apply {
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsets.Type.systemBars())
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_FULLSCREEN
        }
    }

    private fun addGestures() {
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        var volume = 0f
        var brightness = 0.5f
        var seekFrom = 0L
        var seekTo = -1L
        var mode = 0 // 1 = seek, 2 = brightness or volume
        var fast = false
        var pinched = false
        val hint: TextView = label("", 18f).apply {
            setPadding(dp(18), dp(10), dp(18), dp(10))
            background = rounded(Color.parseColor("#CC1C1C1F"), 12)
            visibility = View.GONE
        }
        addContentView(hint, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean {
                mode = 0
                seekTo = -1
                volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
                val current = window.attributes.screenBrightness
                brightness = if (current < 0) 0.5f else current
                seekFrom = player?.currentPosition ?: 0
                pinched = false
                return true
            }

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (view.isControllerFullyVisible) view.hideController() else view.showController()
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                val p = player ?: return
                if (!prefs.on("longPress") || !p.isPlaying || pinched) return
                fast = true
                val value = prefs.number("longSpeed", 200) / 100f
                p.setPlaybackSpeed(value)
                if (prefs.on("vibrate")) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                hint.text = "${value}x speed"
                hint.visibility = View.VISIBLE
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (!prefs.on("doubleTap")) return true
                if (e.x < view.width / 2f) player?.seekBack() else player?.seekForward()
                return true
            }

            override fun onScroll(start: MotionEvent?, now: MotionEvent, dx: Float, dy: Float): Boolean {
                if (start == null || fast || pinched || !prefs.on("gestures")) return false
                if (mode == 0) mode = if (abs(now.x - start.x) > abs(now.y - start.y)) 1 else 2
                if (mode == 1) {
                    val duration = player?.duration ?: return true
                    if (duration <= 0) return true
                    // A full-width swipe moves 90 seconds.
                    seekTo = (seekFrom + ((now.x - start.x) / view.width * 90_000).toLong()).coerceIn(0, duration)
                    hint.text = "${Logic.time(seekTo)} / ${Logic.time(duration)}"
                } else if (start.x < view.width / 2f) {
                    brightness = (brightness + dy / view.height).coerceIn(0.01f, 1f)
                    window.attributes = window.attributes.apply { screenBrightness = brightness }
                    hint.text = "Brightness ${(brightness * 100).toInt()}%"
                } else {
                    volume = (volume + dy / view.height * max).coerceIn(0f, max.toFloat())
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(volume), 0)
                    hint.text = "Volume ${(volume / max * 100).toInt()}%"
                }
                hint.visibility = View.VISIBLE
                return true
            }
        })
        var lastX = 0f
        var lastY = 0f
        fun place(x: Float, y: Float) {
            val surface = view.videoSurfaceView ?: return
            val maxX = surface.width * (zoom - 1) / 2
            val maxY = surface.height * (zoom - 1) / 2
            surface.scaleX = if (mirror) -zoom else zoom
            surface.scaleY = zoom
            surface.translationX = x.coerceIn(-maxX, maxX)
            surface.translationY = y.coerceIn(-maxY, maxY)
        }
        val pinch = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                zoom = (zoom * d.scaleFactor).coerceIn(1f, 4f)
                val surface = view.videoSurfaceView ?: return true
                place(surface.translationX, surface.translationY)
                return true
            }
        })
        view.setOnTouchListener { _, e ->
            if (locked) {
                if (e.actionMasked == MotionEvent.ACTION_UP) showLockIcon()
                return@setOnTouchListener true
            }
            if (prefs.on("zoom")) pinch.onTouchEvent(e)
            if (e.pointerCount > 1) {
                pinched = true
                seekTo = -1
                hint.visibility = View.GONE
                val x = (e.getX(0) + e.getX(1)) / 2
                val y = (e.getY(0) + e.getY(1)) / 2
                val surface = view.videoSurfaceView
                if (e.actionMasked == MotionEvent.ACTION_MOVE && surface != null && prefs.on("zoom")) {
                    place(surface.translationX + x - lastX, surface.translationY + y - lastY)
                }
                lastX = x
                lastY = y
            }
            detector.onTouchEvent(e)
            if (fast && (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL)) {
                fast = false
                player?.setPlaybackSpeed(speed)
            }
            if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) {
                if (e.actionMasked == MotionEvent.ACTION_UP && seekTo >= 0) player?.seekTo(seekTo)
                seekTo = -1
                hint.visibility = View.GONE
            }
            true
        }
    }

    /** Hands the sound of this video to the music service and closes the video screen. */
    private fun background() {
        val p = player ?: return
        val id = p.currentMediaItem?.mediaId ?: return
        val position = p.currentPosition
        val title = PlayQueue.videos.firstOrNull { it.uri.toString() == id }?.name ?: "Video"
        val token = SessionToken(this, ComponentName(this, MusicService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        future.addListener({
            val controller = future.get()
            p.pause()
            controller.setMediaItem(MediaItem.Builder().setMediaId(id).setUri(id)
                .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build()).build(), position)
            controller.setPlaybackSpeed(speed)
            controller.prepare()
            controller.play()
            // Give the service a moment to take over before this connection closes.
            view.postDelayed({
                MediaController.releaseFuture(future)
                finish()
            }, 500)
        }, mainExecutor)
    }

    private fun chooseSpeed() {
        val speeds = floatArrayOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 3f)
        AlertDialog.Builder(this).setTitle("Playback speed")
            .setSingleChoiceItems(speeds.map { "${it}x" }.toTypedArray(), speeds.indexOfFirst { it == speed }) { d, i ->
                speed = speeds[i]
                player?.setPlaybackSpeed(speed)
                d.dismiss()
            }.show()
    }

    private fun chooseAudio() {
        val p = player ?: return
        val choices = mutableListOf<Pair<String, TrackSelectionOverride>>()
        var selected = -1
        p.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }.forEach { g ->
            for (i in 0 until g.length) {
                if (!g.isTrackSupported(i)) continue
                val f = g.getTrackFormat(i)
                if (g.isTrackSelected(i)) selected = choices.size
                val name = listOfNotNull(f.label, f.language).joinToString(" • ")
                choices += (name.ifEmpty { "Track ${choices.size + 1}" }) to
                    TrackSelectionOverride(g.mediaTrackGroup, i)
            }
        }
        if (choices.isEmpty()) return toast("Is video mein audio track nahi mila")
        AlertDialog.Builder(this).setTitle("Audio track")
            .setSingleChoiceItems(choices.map { it.first }.toTypedArray(), selected) { d, i ->
                p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                    .setOverrideForType(choices[i].second).build()
                d.dismiss()
            }.show()
    }

    private fun subtitleMenu() {
        val items = if (subtitle == null) arrayOf("Subtitle file chuno (.srt / .vtt)")
        else arrayOf("Dusri file chuno", "Der se dikhao (+0.5s)", "Jaldi dikhao (-0.5s)", "Subtitle file hatao")
        AlertDialog.Builder(this).setTitle("Subtitle sync: ${subtitleOffset / 1000.0}s")
            .setItems(items) { _, i ->
                val position = player?.currentPosition ?: 0
                when {
                    i == 0 -> pickSubtitle.launch(arrayOf("*/*"))
                    i == 1 -> { subtitleOffset += 500; reload(position) }
                    i == 2 -> { subtitleOffset -= 500; reload(position) }
                    else -> { subtitle = null; subtitleOffset = 0; reload(position) }
                }
            }.show()
    }

    private fun subtitleConfig(): MediaItem.SubtitleConfiguration? {
        val source = subtitle ?: return null
        return try {
            val text = contentResolver.openInputStream(source)!!.use { it.readBytes().toString(Charsets.UTF_8) }
            val vtt = text.trimStart('\uFEFF').startsWith("WEBVTT")
            val copy = File(cacheDir, if (vtt) "sub.vtt" else "sub.srt")
            copy.writeText(Logic.shiftSubtitles(text, subtitleOffset))
            MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(copy))
                .setMimeType(if (vtt) MimeTypes.TEXT_VTT else MimeTypes.APPLICATION_SUBRIP)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
        } catch (e: Exception) {
            toast("Subtitle file nahi khul paayi")
            null
        }
    }

    private fun cycleResize() {
        val (next, name) = when (view.resizeMode) {
            AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM to "Zoom"
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL to "Stretch"
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT to "Fit"
        }
        view.resizeMode = next
        prefs.set("ratio", next)
        toast(name)
    }

    // ---- lock ----

    private fun lock() {
        locked = true
        view.hideController()
        view.useController = false
        barHolder.visibility = View.GONE
        showLockIcon()
        toast("Screen lock ho gayi")
    }

    private fun showLockIcon() {
        lockIcon.visibility = View.VISIBLE
        lockIcon.removeCallbacks(hideLockIcon)
        lockIcon.postDelayed(hideLockIcon, 2500)
    }

    private val hideLockIcon = Runnable { if (locked) lockIcon.visibility = View.GONE }

    private fun unlock() {
        locked = false
        lockIcon.visibility = View.GONE
        view.useController = true
        view.showController()
    }

    // ---- screenshot ----

    private fun screenshot() {
        val surface = view.videoSurfaceView as? SurfaceView
        if (surface == null || surface.width == 0) return toast("Screenshot nahi ban paaya")
        if (android.os.Build.VERSION.SDK_INT < 29) return toast("Screenshot Android 10 ya naye par chalta hai")
        val bitmap = Bitmap.createBitmap(surface.width, surface.height, Bitmap.Config.ARGB_8888)
        PixelCopy.request(surface, bitmap, { result ->
            if (result != PixelCopy.SUCCESS) return@request toast("Screenshot nahi ban paaya")
            val target = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "NovaPlayer-${System.currentTimeMillis()}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/NovaPlayer")
            })
            if (target == null) return@request toast("Screenshot nahi ban paaya")
            contentResolver.openOutputStream(target)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            toast("Screenshot save ho gaya (Pictures/NovaPlayer)")
        }, Handler(Looper.getMainLooper()))
    }

    // ---- "More" sheet: play settings ----

    private fun moreSheet() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val radius = dp(20).toFloat()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F01C1C1F"))
                cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
            }
            setPadding(dp(12), dp(16), dp(12), dp(20))
        }
        val current = window.attributes.screenBrightness.let { if (it < 0) 0.5f else it }
        box.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(8), dp(10))
            addView(label("Brightness", 14f, MUTED))
            addView(SeekBar(context).apply {
                max = 100
                progress = (current * 100).toInt()
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                        if (fromUser) window.attributes = window.attributes.apply {
                            screenBrightness = (value / 100f).coerceIn(0.01f, 1f)
                        }
                    }
                    override fun onStartTrackingTouch(bar: SeekBar) {}
                    override fun onStopTrackingTouch(bar: SeekBar) {}
                })
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(12) })
        })
        val id = player?.currentMediaItem?.mediaId ?: intent.dataString ?: ""
        val tiles = listOf(
            Triple("Loop", R.drawable.ic_loop, loop) to { loop = !loop; player?.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF; toast(if (loop) "Loop on" else "Loop off") },
            Triple("Night mode", R.drawable.ic_moon, night.visibility == View.VISIBLE) to { night.visibility = if (night.visibility == View.VISIBLE) View.GONE else View.VISIBLE },
            Triple("Mirror", R.drawable.ic_mirror, mirror) to { mirror = !mirror; view.videoSurfaceView?.let { it.scaleX = if (mirror) -zoom else zoom } },
            Triple("Timer", R.drawable.ic_timer, sleepJob != null) to { sleepTimer() },
            Triple("Favorite", R.drawable.ic_star, store.isFavorite(id)) to { toast(if (store.toggleFavorite(id)) "Favorite mein add" else "Favorite se hataya") },
            Triple("Bookmark", R.drawable.ic_bookmark, store.bookmarks(id).isNotEmpty()) to { bookmarks() },
            Triple("Audio track", R.drawable.ic_audio, false) to { chooseAudio() },
            Triple("Equalizer", R.drawable.ic_eq, false) to { equalizer() },
            Triple("Share", R.drawable.ic_share, false) to { shareVideo() },
            Triple("File info", R.drawable.ic_info, false) to { fileInfo() },
            Triple("Tutorial", R.drawable.ic_help, false) to { tutorial() },
        )
        tiles.chunked(4).forEach { group ->
            box.addView(LinearLayout(this).apply {
                group.forEach { (tile, run) ->
                    val (name, icon, on) = tile
                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        setPadding(0, dp(12), 0, dp(12))
                        addView(ImageView(context).apply {
                            setImageResource(icon)
                            imageTintList = android.content.res.ColorStateList.valueOf(if (on) ACCENT else Color.WHITE)
                        }, LinearLayout.LayoutParams(dp(28), dp(28)))
                        addView(context.label(name, 12f, if (on) ACCENT else Color.LTGRAY).apply {
                            gravity = Gravity.CENTER
                            setPadding(0, dp(6), 0, 0)
                        })
                        setOnClickListener { dialog.dismiss(); run() }
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                }
                repeat(4 - group.size) { addView(View(context), LinearLayout.LayoutParams(0, 1, 1f)) }
            })
        }
        dialog.setContentView(ScrollView(this).apply { addView(box) })
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM)
            setLayout(-1, -2)
        }
        dialog.show()
    }

    private fun sleepTimer() {
        val labels = arrayOf("15 minute", "30 minute", "45 minute", "60 minute", "Video khatam hone par", "Timer band karo")
        AlertDialog.Builder(this).setTitle("Sleep timer").setItems(labels) { _, i ->
            sleepJob?.let { view.removeCallbacks(it) }
            sleepJob = null
            when (i) {
                in 0..3 -> {
                    val job = Runnable {
                        player?.pause()
                        sleepJob = null
                        toast("Sleep timer: video ruk gaya")
                    }
                    sleepJob = job
                    view.postDelayed(job, (i + 1) * 15 * 60_000L)
                    toast("${labels[i]} baad ruk jayega")
                }
                4 -> {
                    player?.pauseAtEndOfMediaItems = true
                    toast("Is video ke baad ruk jayega")
                }
                else -> toast("Timer band")
            }
        }.show()
    }

    private fun bookmarks() {
        val id = player?.currentMediaItem?.mediaId ?: return
        val marks = store.bookmarks(id)
        val labels = listOf("+ Yahan bookmark lagao (${Logic.time(player?.currentPosition ?: 0)})") +
            marks.map { "🔖 ${Logic.time(it)}" } + (if (marks.isNotEmpty()) listOf("Saare bookmark hatao") else emptyList())
        AlertDialog.Builder(this).setTitle("Bookmark").setItems(labels.toTypedArray()) { _, i ->
            when {
                i == 0 -> {
                    store.saveBookmarks(id, marks + (player?.currentPosition ?: 0))
                    toast("Bookmark lag gaya")
                }
                i <= marks.size -> player?.seekTo(marks[i - 1])
                else -> store.saveBookmarks(id, emptyList())
            }
        }.show()
    }

    private fun equalizer() {
        val p = player ?: return
        val open = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
            .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, p.audioSessionId)
            .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
            .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MOVIE)
        try {
            startActivity(open)
        } catch (e: android.content.ActivityNotFoundException) {
            toast("Is phone mein system equalizer nahi mila")
        }
    }

    private fun shareVideo() {
        val uri = player?.currentMediaItem?.mediaId?.let(Uri::parse) ?: return
        val send = Intent(Intent.ACTION_SEND).setType("video/*").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(send, "Share"))
    }

    private fun fileInfo() {
        val p = player ?: return
        val uri = p.currentMediaItem?.mediaId?.let(Uri::parse) ?: return
        var name = uri.lastPathSegment ?: "video"
        var size = -1L
        var path = ""
        contentResolver.query(uri, arrayOf(MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATA), null, null, null)?.use {
            if (it.moveToFirst()) {
                name = it.getString(0) ?: name
                size = it.getLong(1)
                path = it.getString(2) ?: ""
            }
        }
        val v = p.videoSize
        AlertDialog.Builder(this).setTitle(name).setMessage(
            "Size: ${if (size >= 0) Logic.size(size) else "-"}\nLambai: ${Logic.time(p.duration.coerceAtLeast(0))}\n" +
                "Resolution: ${v.width} x ${v.height}\nPath: ${path.ifEmpty { "-" }}")
            .setPositiveButton("OK", null).show()
    }

    private fun tutorial() {
        AlertDialog.Builder(this).setTitle("Gestures").setMessage(
            "• Screen par daayen-baayen swipe: aage-peeche\n" +
                "• Baayi taraf upar-neeche: brightness\n" +
                "• Daayi taraf upar-neeche: volume\n" +
                "• Do baar tap: 10 second aage ya peeche\n" +
                "• Dabaye rakho: tez speed\n" +
                "• Do ungli: zoom aur khiskao")
            .setPositiveButton("OK", null).show()
    }

    private fun pip() {
        view.hideController()
        enterPictureInPictureMode(PictureInPictureParams.Builder().build())
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    override fun onStart() {
        super.onStart()
        val p = ExoPlayer.Builder(this)
            .setSeekBackIncrementMs(prefs.number("seekSeconds", 10) * 1000L)
            .setSeekForwardIncrementMs(prefs.number("seekSeconds", 10) * 1000L)
            .build()
        p.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        p.setHandleAudioBecomingNoisy(true)
        p.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                toast("Ye video nahi chal paaya: ${error.errorCodeName}")
            }

            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                item?.let { store.watched(it.mediaId) }
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) {
                    subtitle = null
                    subtitleOffset = 0
                }
            }

            override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
                // Remember where we were in the video being left.
                if (old.mediaItemIndex != new.mediaItemIndex) {
                    old.mediaItem?.let { store.savePosition(it.mediaId, 0) }
                }
            }
        })
        p.pauseAtEndOfMediaItems = !prefs.on("continuous")
        p.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        player = p
        view.player = p
        reload(start())
        Ads.videoWatched = true
    }

    private fun start() = if (setting("resume")) store.position(intent.dataString ?: "") else 0L

    private fun reload(position: Long) {
        val p = player ?: return
        val data = intent.data ?: return finish()
        val current = p.currentMediaItem?.mediaId ?: data.toString()
        var uris = PlayQueue.videos.map { it.uri }
        if (uris.none { it.toString() == current }) uris = listOf(Uri.parse(current))
        val items = uris.map { uri ->
            val builder = MediaItem.Builder().setUri(uri).setMediaId(uri.toString())
            if (uri.toString() == current) subtitleConfig()?.let { builder.setSubtitleConfigurations(listOf(it)) }
            builder.build()
        }
        p.setMediaItems(items, uris.indexOfFirst { it.toString() == current }, position)
        p.setPlaybackSpeed(speed)
        p.prepare()
        p.play()
        store.watched(current)
    }

    private fun savePosition() {
        val p = player ?: return
        val id = p.currentMediaItem?.mediaId ?: return
        if (p.playbackState == Player.STATE_IDLE) return
        store.savePosition(id, Logic.resumePosition(p.currentPosition, p.duration))
        intent.data = Uri.parse(id)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        savePosition()
        setIntent(intent)
        subtitle = null
        subtitleOffset = 0
        player?.let {
            it.clearMediaItems()
            reload(store.position(intent.dataString ?: ""))
        }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putFloat("speed", speed)
        out.putString("subtitle", subtitle?.toString())
        out.putLong("offset", subtitleOffset)
    }

    override fun onPause() {
        super.onPause()
        savePosition()
    }

    override fun onStop() {
        super.onStop()
        sleepJob?.let { view.removeCallbacks(it) }
        sleepJob = null
        savePosition()
        view.player = null
        player?.release()
        player = null
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (player?.isPlaying == true && setting("autopip") &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) pip()
    }

    override fun onPictureInPictureModeChanged(inPip: Boolean, config: Configuration) {
        super.onPictureInPictureModeChanged(inPip, config)
        view.useController = !inPip
        if (inPip) barHolder.visibility = View.GONE
    }
}
