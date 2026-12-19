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
import android.graphics.Typeface
import android.os.SystemClock
import com.google.android.gms.ads.AdSize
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
    private lateinit var controls: FrameLayout
    private lateinit var seek: SeekBar
    private lateinit var position: TextView
    private lateinit var length: TextView
    private lateinit var playPause: ImageView
    private lateinit var titleView: TextView
    private var scrubbing = false
    private val handler = Handler(Looper.getMainLooper())
    private val autoHide = Runnable { if (!scrubbing && player?.isPlaying == true) hideControls() }
    private val ticker = object : Runnable {
        override fun run() {
            refreshControls()
            handler.postDelayed(this, 500)
        }
    }
    private lateinit var store: Store
    private lateinit var prefs: Prefs
    private var zoom = 1f
    private var player: ExoPlayer? = null
    private var speed = 1f
    private var subtitle: Uri? = null
    private var subtitleOffset = 0L
    private lateinit var lockIcon: ImageView
    private lateinit var night: View
    private var locked = false
    private var mirror = false
    private var loopMode = 2 // 0 shuffle, 1 repeat one, 2 play in order, 3 stop after this one
    private var sleepJob: Runnable? = null
    private lateinit var speedLayer: FrameLayout
    private lateinit var speedText: TextView
    private lateinit var ruler: SpeedRuler
    private lateinit var pauseAd: LinearLayout
    private lateinit var pauseHolder: FrameLayout
    private val showPauseAd = Runnable {
        val p = player
        if (Ads.enabled && !locked && p != null && !p.playWhenReady && !isInPictureInPictureMode) {
            pauseAd.visibility = View.VISIBLE
            Ads.banner(this, pauseHolder,
                if (resources.displayMetrics.heightPixels > resources.displayMetrics.widthPixels) AdSize.MEDIUM_RECTANGLE else AdSize.LARGE_BANNER)
        }
    }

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
        view = PlayerView(this).apply { useController = false }
        applyOrientation()
        if (prefs.on("fixedRatio", false)) view.resizeMode = prefs.number("ratio", AspectRatioFrameLayout.RESIZE_MODE_FIT)
        controls = buildControls()
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(view)
            addView(controls)
        })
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
        addContentView(buildPauseAd(), FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
            .apply { topMargin = dp(84) })
        speedLayer = buildSpeedPanel()
        addContentView(speedLayer, FrameLayout.LayoutParams(-1, -1))
        dragHint = label("", 34f, ACCENT).apply {
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(14), dp(28), dp(14))
            background = rounded(Color.parseColor("#CC101312"), 18)
            visibility = View.GONE
        }
        addContentView(dragHint, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        if (prefs.on("clock", false)) addClock()
    }

    /** The speed box: minus and plus buttons, the current speed, a reset button and a ruler to drag. */
    private fun buildSpeedPanel(): FrameLayout {
        ruler = SpeedRuler(this) { applySpeed(it) }
        speedText = label("", 28f, ACCENT).apply {
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        fun round(text: String, description: String, click: () -> Unit) = label(text, 22f).apply {
            gravity = Gravity.CENTER
            contentDescription = description
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#55FFFFFF")) }
            setOnClickListener { click() }
        }
        val top = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(round("\u2212", "Slower") { ruler.nudge(-1) }, LinearLayout.LayoutParams(dp(38), dp(38)))
            addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
            addView(speedText)
            addView(round("\u21BA", "Reset speed") { applySpeed(1f) },
                LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginStart = dp(12) })
            addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
            addView(round("+", "Faster") { ruler.nudge(1) }, LinearLayout.LayoutParams(dp(38), dp(38)))
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.parseColor("#E6262629"), 16)
            setPadding(dp(14), dp(12), dp(14), dp(8))
            isClickable = true
            addView(top)
            addView(ruler, LinearLayout.LayoutParams(-1, dp(56)).apply { topMargin = dp(8) })
        }
        return FrameLayout(this).apply {
            visibility = View.GONE
            addView(View(context).apply { setOnClickListener { visibility = View.GONE } }, FrameLayout.LayoutParams(-1, -1))
            addView(panel, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
                setMargins(dp(16), 0, dp(16), dp(120))
            })
        }
    }

    private fun applySpeed(value: Float) {
        speed = value
        player?.setPlaybackSpeed(value)
        ruler.setSpeed(value)
        speedText.text = String.format(java.util.Locale.US, "%.2f X", value)
    }

    /** A small ad card shown while the video is paused. It sits clear of the controls and has its own close button. */
    private fun buildPauseAd(): LinearLayout {
        pauseHolder = FrameLayout(this)
        pauseAd = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.parseColor("#CC1C1C1F"), 10)
            setPadding(dp(6), dp(4), dp(6), dp(6))
            visibility = View.GONE
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(label("Advertisement", 11f, MUTED), LinearLayout.LayoutParams(0, -2, 1f))
                addView(label("\u2715", 14f).apply {
                    gravity = Gravity.CENTER
                    contentDescription = "Close ad"
                    setOnClickListener { pauseAd.visibility = View.GONE }
                }, LinearLayout.LayoutParams(dp(32), dp(26)))
            })
            addView(pauseHolder, LinearLayout.LayoutParams(-2, -2))
        }
        return pauseAd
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

    // ---- controls: icons only, laid out like a typical full-screen player ----

    private fun icon(res: Int, description: String, size: Int = 48, click: () -> Unit) = ImageView(this).apply {
        setImageResource(res)
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = description
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
        setOnClickListener {
            click()
            keepControls()
        }
    }

    private lateinit var dragHint: TextView
    private var tapSeconds = 10
    private var tapLeft = false
    private var tapAt = 0L
    private var ripple: (Boolean, Float, Float) -> Unit = { _, _, _ -> }

    /**
     * Press and hold the speed button, then slide the finger right/up for faster and left/down for slower.
     * A short tap still opens the speed box.
     */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun speedDrag(button: ImageView): ImageView {
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        var dragging = false
        var moved = false
        var originX = 0f
        var originY = 0f
        var originSpeed = 1f
        val slop = android.view.ViewConfiguration.get(this).scaledTouchSlop
        val begin = Runnable {
            dragging = true
            originSpeed = speed
            button.parent?.requestDisallowInterceptTouchEvent(true)
            button.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            dragHint.text = String.format(java.util.Locale.US, "%.2f X", speed)
            dragHint.animate().cancel()
            dragHint.alpha = 1f
            dragHint.visibility = View.VISIBLE
        }
        button.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragging = false
                    moved = false
                    originX = e.rawX
                    originY = e.rawY
                    handler.postDelayed(begin, 350)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging) {
                        if (abs(e.rawX - originX) > slop || abs(e.rawY - originY) > slop) {
                            moved = true
                            handler.removeCallbacks(begin)
                        }
                    } else {
                        // About 12 dp of sliding is one step of 0.05.
                        val steps = ((e.rawX - originX) - (e.rawY - originY)) / dp(12)
                        val value = (originSpeed + Math.round(steps) * 0.05f).coerceIn(0.25f, 4f)
                        val rounded = Math.round(value * 20) / 20f
                        if (rounded != speed) {
                            applySpeed(rounded)
                            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                        dragHint.text = String.format(java.util.Locale.US, "%.2f X", rounded)
                        keepControls()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(begin)
                    if (dragging) {
                        dragging = false
                        dragHint.animate().alpha(0f).setStartDelay(500).setDuration(250)
                            .withEndAction { dragHint.visibility = View.GONE }.start()
                    } else if (e.actionMasked == MotionEvent.ACTION_UP && !moved) {
                        v.performClick()
                    }
                }
            }
            true
        }
        return button
    }

    private fun roundIcon(res: Int, description: String, click: () -> Unit) = icon(res, description, 44, click).apply {
        background = rounded(Color.parseColor("#66000000"), 22)
    }

    private fun buildControls(): FrameLayout {
        val top = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xCC000000.toInt(), 0))
            setPadding(dp(4), dp(10), dp(4), dp(22))
            addView(icon(R.drawable.ic_back, "Back") { finish() })
            titleView = label("", 16f).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
            addView(titleView, LinearLayout.LayoutParams(0, -2, 1f))
            addView(icon(R.drawable.ic_cc, "Subtitles") { subtitleMenu() })
            addView(icon(R.drawable.ic_audio, "Play as audio") { background() })
            addView(icon(R.drawable.ic_list, "Playlist") { queue() })
            addView(icon(R.drawable.ic_more, "More") { moreSheet() })
        }
        seek = SeekBar(this).apply {
            progressTintList = android.content.res.ColorStateList.valueOf(ACCENT)
            thumbTintList = android.content.res.ColorStateList.valueOf(ACCENT)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                    if (fromUser) position.text = Logic.time(value.toLong())
                }
                override fun onStartTrackingTouch(bar: SeekBar) { scrubbing = true }
                override fun onStopTrackingTouch(bar: SeekBar) {
                    scrubbing = false
                    player?.seekTo(bar.progress.toLong())
                    keepControls()
                }
            })
        }
        position = label("00:00", 12f)
        length = label("00:00", 12f)
        playPause = icon(R.drawable.ic_play, "Play or pause", 56) {
            player?.let { if (it.isPlaying) it.pause() else it.play() }
        }
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(playPause)
            addView(icon(R.drawable.ic_prev, "Previous") { player?.seekToPreviousMediaItem() })
            addView(icon(R.drawable.ic_next, "Next") { player?.seekToNextMediaItem() })
            addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
            addView(speedDrag(icon(R.drawable.ic_speed, "Speed (hold and slide to change)") { chooseSpeed() }))
            addView(icon(R.drawable.ic_aspect, "Screen size") { cycleResize() })
            addView(icon(R.drawable.ic_rotate, "Rotate") { rotate() })
            if (packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
                addView(icon(R.drawable.ic_popup, "Popup window") { pip() })
            }
        }
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xCC000000.toInt(), 0))
            setPadding(dp(12), dp(24), dp(12), dp(8))
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(position)
                addView(seek, LinearLayout.LayoutParams(0, -2, 1f))
                addView(length)
            })
            addView(row)
        }
        return FrameLayout(this).apply {
            addView(top, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
            addView(bottom, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
            addView(roundIcon(R.drawable.ic_lock, "Lock") { lock() },
                FrameLayout.LayoutParams(dp(44), dp(44), Gravity.CENTER_VERTICAL or Gravity.START).apply { marginStart = dp(20) })
            addView(roundIcon(R.drawable.ic_shot, "Screenshot") { screenshot() },
                FrameLayout.LayoutParams(dp(44), dp(44), Gravity.CENTER_VERTICAL or Gravity.END).apply { marginEnd = dp(20) })
        }
    }

    private val controlsVisible get() = controls.visibility == View.VISIBLE

    private fun showControls() {
        if (locked) return
        controls.visibility = View.VISIBLE
        keepControls()
    }

    private fun hideControls() {
        controls.visibility = View.GONE
    }

    private fun keepControls() {
        handler.removeCallbacks(autoHide)
        handler.postDelayed(autoHide, 4000)
    }

    private fun currentName(): String {
        val id = player?.currentMediaItem?.mediaId ?: intent.dataString ?: return ""
        PlayQueue.videos.firstOrNull { it.uri.toString() == id }?.let { return it.name }
        return contentResolver.query(Uri.parse(id), arrayOf(MediaStore.Video.Media.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: ""
    }

    private fun refreshControls() {
        val p = player ?: return
        val duration = p.duration.coerceAtLeast(0)
        if (!scrubbing) {
            seek.max = duration.toInt().coerceAtLeast(1)
            seek.progress = p.currentPosition.toInt()
            position.text = Logic.time(p.currentPosition)
        }
        length.text = Logic.time(duration)
        playPause.setImageResource(if (p.isPlaying) R.drawable.ic_pause else R.drawable.ic_play)
        val name = currentName()
        if (titleView.text != name) titleView.text = name
    }

    private fun queue() {
        val p = player ?: return
        val videos = PlayQueue.videos
        if (videos.size < 2) return toast("Is list mein sirf ek video hai")
        AlertDialog.Builder(this).setTitle("Playlist")
            .setItems(videos.map { it.name }.toTypedArray()) { _, i -> p.seekTo(i, 0) }.show()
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

        val rippleBox = FrameLayout(this).apply { visibility = View.GONE }
        val rippleBackground = View(this)
        val rippleText = label("", 20f).apply {
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            setShadowLayer(8f, 0f, 2f, Color.BLACK)
        }
        rippleBox.addView(rippleBackground, FrameLayout.LayoutParams(-1, -1))
        rippleBox.addView(rippleText, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        addContentView(rippleBox, FrameLayout.LayoutParams(1, 1))
        ripple = { left, x, y ->
            val w = view.width / 2
            val params = FrameLayout.LayoutParams(w, view.height, if (left) Gravity.START else Gravity.END)
            rippleBox.layoutParams = params
            // A soft glow that is round on the screen's inner edge.
            val r = view.height / 2f
            rippleBackground.background = GradientDrawable().apply {
                setColor(Color.parseColor("#33FFFFFF"))
                cornerRadii = if (left) floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f) else floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
            }
            rippleText.text = (if (left) "\u25C0\u25C0\n-" else "\u25B6\u25B6\n+") + "${tapSeconds}s"
            rippleBox.animate().cancel()
            rippleBox.alpha = 1f
            rippleBox.visibility = View.VISIBLE
            rippleBox.animate().alpha(0f).setStartDelay(450).setDuration(300)
                .withEndAction { rippleBox.visibility = View.GONE }.start()
        }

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
                if (controlsVisible) hideControls() else showControls()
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
                val p = player ?: return true
                val left = e.x < view.width / 2f
                val now = SystemClock.elapsedRealtime()
                // Quick repeated taps on the same side add up: 10, 20, 30 seconds.
                tapSeconds = if (left == tapLeft && now - tapAt < 1200) tapSeconds + 10 else 10
                tapLeft = left
                tapAt = now
                val target = p.currentPosition + (if (left) -10_000L else 10_000L)
                p.seekTo(target.coerceIn(0, if (p.duration > 0) p.duration else target))
                if (prefs.on("vibrate")) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                ripple(left, e.x, e.y)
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

    internal fun chooseSpeed() {
        applySpeed(speed)
        speedLayer.visibility = View.VISIBLE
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
        hideControls()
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
        showControls()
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

    // ---- "More" panel: play settings ----

    private fun applyLoop(p: ExoPlayer) {
        p.shuffleModeEnabled = loopMode == 0
        p.repeatMode = when (loopMode) {
            0 -> Player.REPEAT_MODE_ALL
            1 -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        p.pauseAtEndOfMediaItems = loopMode == 3 || (loopMode == 2 && !prefs.on("continuous"))
    }

    private fun section(box: LinearLayout, text: String) {
        box.addView(View(this).apply { setBackgroundColor(Color.parseColor("#33FFFFFF")) },
            LinearLayout.LayoutParams(-1, 1).apply { setMargins(0, dp(10), 0, dp(10)) })
        box.addView(label(text, 14f, MUTED).apply { setPadding(dp(4), 0, 0, dp(6)) })
    }

    private fun moreSheet() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val radius = dp(20).toFloat()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F21C1C1F"))
                cornerRadii = if (landscape) floatArrayOf(radius, radius, 0f, 0f, 0f, 0f, radius, radius)
                else floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
            }
            setPadding(dp(16), dp(16), dp(16), dp(20))
        }
        // Loop: four modes in one pill
        box.addView(label("Loop", 14f, MUTED).apply { setPadding(dp(4), 0, 0, dp(6)) })
        val modes = listOf(R.drawable.ic_shuffle to "Shuffle", R.drawable.ic_repeat1 to "Repeat one",
            R.drawable.ic_order to "Play in order", R.drawable.ic_noloop to "Stop after this one")
        box.addView(LinearLayout(this).apply {
            background = rounded(Color.parseColor("#33FFFFFF"), 24)
            modes.forEachIndexed { i, (res, name) ->
                addView(ImageView(context).apply {
                    setImageResource(res)
                    scaleType = ImageView.ScaleType.CENTER
                    contentDescription = name
                    if (i == loopMode) background = rounded(ACCENT, 24)
                    imageTintList = android.content.res.ColorStateList.valueOf(if (i == loopMode) Color.BLACK else Color.WHITE)
                    setOnClickListener {
                        loopMode = i
                        player?.let { applyLoop(it) }
                        dialog.dismiss()
                        toast(name)
                    }
                }, LinearLayout.LayoutParams(0, dp(48), 1f))
            }
        })
        section(box, "Brightness")
        val current = window.attributes.screenBrightness.let { if (it < 0) 0.5f else it }
        box.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_sun); alpha = 0.6f }, LinearLayout.LayoutParams(dp(18), dp(18)))
            addView(SeekBar(context).apply {
                max = 100
                progress = (current * 100).toInt()
                progressTintList = android.content.res.ColorStateList.valueOf(ACCENT)
                thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                        if (fromUser) window.attributes = window.attributes.apply {
                            screenBrightness = (value / 100f).coerceIn(0.01f, 1f)
                        }
                    }
                    override fun onStartTrackingTouch(bar: SeekBar) {}
                    override fun onStopTrackingTouch(bar: SeekBar) {}
                })
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(10), 0, dp(10), 0) })
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_sun) }, LinearLayout.LayoutParams(dp(26), dp(26)))
        })
        val id = player?.currentMediaItem?.mediaId ?: intent.dataString ?: ""
        fun grid(title: String, tiles: List<Pair<Triple<String, Int, Boolean>, () -> Unit>>) {
            section(box, title)
            tiles.chunked(4).forEach { group ->
                box.addView(LinearLayout(this).apply {
                    group.forEach { (tile, run) ->
                        val (name, icon, on) = tile
                        addView(LinearLayout(context).apply {
                            orientation = LinearLayout.VERTICAL
                            gravity = Gravity.CENTER
                            setPadding(0, dp(8), 0, dp(8))
                            addView(ImageView(context).apply {
                                setImageResource(icon)
                                scaleType = ImageView.ScaleType.CENTER
                                background = GradientDrawable().apply {
                                    shape = GradientDrawable.OVAL
                                    setColor(Color.TRANSPARENT)
                                    setStroke(dp(1), if (on) ACCENT else Color.parseColor("#66FFFFFF"))
                                }
                                imageTintList = android.content.res.ColorStateList.valueOf(if (on) ACCENT else Color.WHITE)
                            }, LinearLayout.LayoutParams(dp(52), dp(52)))
                            addView(context.label(name, 12f, if (on) ACCENT else Color.LTGRAY).apply {
                                gravity = Gravity.CENTER
                                maxLines = 2
                                setPadding(dp(2), dp(6), dp(2), 0)
                            })
                            setOnClickListener { dialog.dismiss(); run() }
                        }, LinearLayout.LayoutParams(0, -2, 1f))
                    }
                    repeat(4 - group.size) { addView(View(context), LinearLayout.LayoutParams(0, 1, 1f)) }
                })
            }
        }
        grid("Play settings", listOf(
            Triple("Night mode", R.drawable.ic_moon, night.visibility == View.VISIBLE) to { night.visibility = if (night.visibility == View.VISIBLE) View.GONE else View.VISIBLE },
            Triple("Mirror", R.drawable.ic_mirror, mirror) to { mirror = !mirror; view.videoSurfaceView?.let { it.scaleX = if (mirror) -zoom else zoom } },
            Triple("Timer", R.drawable.ic_timer, sleepJob != null) to { sleepTimer() },
            Triple("Favorite", R.drawable.ic_star, store.isFavorite(id)) to { toast(if (store.toggleFavorite(id)) "Added to favorites" else "Removed from favorites") },
            Triple("Bookmark", R.drawable.ic_bookmark, store.bookmarks(id).isNotEmpty()) to { bookmarks() },
            Triple("Audio track", R.drawable.ic_audio, false) to { chooseAudio() },
            Triple("Equalizer", R.drawable.ic_eq, false) to { equalizer() },
            Triple("Share", R.drawable.ic_share, false) to { shareVideo() },
        ))
        grid("More", listOf(
            Triple("Tutorials", R.drawable.ic_help, false) to { tutorial() },
            Triple("File info", R.drawable.ic_info, false) to { fileInfo() },
        ))
        dialog.setContentView(ScrollView(this).apply { addView(box) })
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            if (landscape) {
                setGravity(Gravity.END)
                setLayout(resources.displayMetrics.widthPixels * 55 / 100, -1)
            } else {
                setGravity(Gravity.BOTTOM)
                setLayout(-1, -2)
            }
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
        hideControls()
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
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                handler.removeCallbacks(showPauseAd)
                if (playWhenReady) pauseAd.visibility = View.GONE
                else if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) handler.postDelayed(showPauseAd, 700)
            }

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
        applyLoop(p)
        player = p
        view.player = p
        reload(start())
        Ads.videoWatched = true
        handler.post(ticker)
        showControls()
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
        handler.removeCallbacks(ticker)
        handler.removeCallbacks(autoHide)
        handler.removeCallbacks(showPauseAd)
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
        if (inPip) {
            pauseAd.visibility = View.GONE
            speedLayer.visibility = View.GONE
            hideControls()
        } else showControls()
    }
}
