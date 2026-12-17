package com.dsnox.aurix

import android.app.AlertDialog
import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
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
        button("Background") { background() }
        button("Speed") { chooseSpeed() }
        button("Audio") { chooseAudio() }
        button("Subtitle") { subtitleMenu() }
        button("Fit") { cycleResize() }
        button("Rotate") { rotate() }
        if (packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) button("PiP") { pip() }
        applyOrientation()
        if (prefs.on("fixedRatio", false)) view.resizeMode = prefs.number("ratio", AspectRatioFrameLayout.RESIZE_MODE_FIT)
        view.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { bar.visibility = it })
        setContentView(FrameLayout(this).apply {
            addView(view)
            addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        })
        view.findViewById<DefaultTimeBar>(androidx.media3.ui.R.id.exo_progress)?.apply {
            setPlayedColor(ACCENT)
            setScrubberColor(ACCENT)
        }
        addGestures()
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
            surface.scaleX = zoom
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
        if (inPip) bar.visibility = View.GONE
    }
}
