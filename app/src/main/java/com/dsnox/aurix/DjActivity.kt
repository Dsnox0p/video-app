package com.dsnox.aurix

import android.content.ComponentName
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Finds out whether the sound is going to a Bluetooth speaker or headset. */
object Bluetooth {
    /** True for the output types that mean Bluetooth; the newer ones only exist on newer Android. */
    fun isBluetoothType(type: Int, sdk: Int = Build.VERSION.SDK_INT): Boolean = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_HEARING_AID -> true
        26, 27 -> sdk >= 31   // TYPE_BLE_HEADSET, TYPE_BLE_SPEAKER
        30 -> sdk >= 33       // TYPE_BLE_BROADCAST
        else -> false
    }

    fun device(context: Context): AudioDeviceInfo? =
        context.getSystemService(AudioManager::class.java)
            .getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { isBluetoothType(it.type) }

    fun connected(context: Context) = device(context) != null
}

private val PINK = Color.parseColor("#FF5CA8")
private val PURPLE = Color.parseColor("#B24BF3")
private val FACE = Color.parseColor("#2B2B2F")
private val BACK = Color.parseColor("#1E1E21")

/** A raised dark panel with a thin light edge, like soft plastic. */
private fun Context.neo(radius: Int): GradientDrawable = GradientDrawable(GradientDrawable.Orientation.TL_BR,
    intArrayOf(Color.parseColor("#303035"), Color.parseColor("#212125"))).apply {
    cornerRadius = dp(radius).toFloat()
    setStroke(dp(1), Color.parseColor("#3B3B41"))
}

/** A round knob you turn with your finger; the pink ring fills as it turns. */
class Knob(context: Context, initial: Float, private val changed: (Float) -> Unit) : View(context) {
    var value = initial.coerceIn(0f, 1f)
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val start = 135f
    private val sweep = 270f

    override fun onDraw(c: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f - context.dp(8)
        p.style = Paint.Style.FILL
        p.color = Color.parseColor("#151517")
        c.drawCircle(cx + context.dp(3), cy + context.dp(4), r, p)
        p.color = Color.parseColor("#37373D")
        c.drawCircle(cx - context.dp(2), cy - context.dp(2), r, p)
        p.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r, Color.parseColor("#2E2E33"), Color.parseColor("#1B1B1E"), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, p)
        p.shader = null
        val ring = RectF(cx - r * 0.88f, cy - r * 0.88f, cx + r * 0.88f, cy + r * 0.88f)
        p.style = Paint.Style.STROKE
        p.strokeWidth = context.dp(7).toFloat()
        p.strokeCap = Paint.Cap.ROUND
        p.color = Color.parseColor("#3A2540")
        c.drawArc(ring, start, sweep, false, p)
        if (value > 0.001f) {
            p.color = Color.argb(70, 255, 92, 168)
            p.strokeWidth = context.dp(13).toFloat()
            c.drawArc(ring, start, sweep * value, false, p)
            p.strokeWidth = context.dp(7).toFloat()
            p.shader = LinearGradient(cx - r, cy, cx + r, cy, PURPLE, PINK, Shader.TileMode.CLAMP)
            c.drawArc(ring, start, sweep * value, false, p)
            p.shader = null
        }
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(cx - r * 0.2f, cy - r * 0.25f, r * 0.8f, Color.parseColor("#2F2F34"), Color.parseColor("#141416"), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r * 0.64f, p)
        p.shader = null
        val a = Math.toRadians((start + sweep * value).toDouble())
        p.color = PINK
        c.drawCircle(cx + cos(a).toFloat() * r * 0.44f, cy + sin(a).toFloat() * r * 0.44f, context.dp(6).toFloat(), p)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN || e.actionMasked == MotionEvent.ACTION_MOVE) {
            parent?.requestDisallowInterceptTouchEvent(true)
            val angle = Math.toDegrees(atan2((e.y - height / 2f).toDouble(), (e.x - width / 2f).toDouble())).toFloat()
            val along = ((angle - start) % 360f + 360f) % 360f
            // The gap at the bottom snaps to the nearer end.
            val next = if (along <= sweep) along / sweep else if (along < sweep + (360f - sweep) / 2f) 1f else 0f
            value = next
            changed(next)
        }
        return true
    }
}

/** An ON / OFF pill with a sliding thumb. */
class NeoSwitch(context: Context, initial: Boolean, private val changed: (Boolean) -> Unit) : View(context) {
    var on = initial
        set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        setOnClickListener { on = !on; changed(on) }
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = h / 2f
        p.style = Paint.Style.FILL
        p.shader = if (on) LinearGradient(0f, 0f, w, 0f, PURPLE, PINK, Shader.TileMode.CLAMP) else null
        p.color = Color.parseColor("#17171A")
        c.drawRoundRect(RectF(0f, 0f, w, h), r, r, p)
        p.shader = null
        val tx = if (on) w - r else r
        p.color = Color.parseColor("#2C2C31")
        c.drawCircle(tx, r, r - context.dp(5), p)
        p.color = if (on) PINK else Color.parseColor("#6B6B72")
        c.drawCircle(tx, r, context.dp(5).toFloat(), p)
        p.color = if (on) Color.WHITE else Color.parseColor("#9E9EA4")
        p.textSize = context.dp(15).toFloat()
        p.typeface = Typeface.DEFAULT_BOLD
        p.textAlign = Paint.Align.CENTER
        c.drawText(if (on) "ON" else "OFF", if (on) w * 0.36f else w * 0.64f, r + context.dp(5), p)
    }
}

/** Pink bars that follow the music, mirrored around the middle. */
class Waveform(context: Context) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }

    override fun onDraw(c: Canvas) {
        val fresh = android.os.SystemClock.uptimeMillis() - Spectrum.updated < 400
        val n = Spectrum.BANDS
        val gap = width / n.toFloat()
        p.strokeWidth = gap * 0.5f
        for (i in 0 until n) {
            val level = if (fresh) Spectrum.levels[i] else 0.04f
            val half = (0.06f + level * 0.94f) * height / 2f
            p.color = lerp(PURPLE, PINK, i / (n - 1f))
            val x = gap * (i + 0.5f)
            c.drawLine(x, height / 2f - half, x, height / 2f + half, p)
        }
        postInvalidateOnAnimation()
    }

    private fun lerp(a: Int, b: Int, t: Float) = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt())
}

/** DJ mode: sound shapes, bass knob, boost, treble, echo and speed. It only works while Bluetooth is connected. */
class DjActivity : ComponentActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private var controller: MediaController? = null
    private var future: ListenableFuture<MediaController>? = null
    private val preview get() = intent.getBooleanExtra("preview", false)
    private lateinit var device: TextView
    private lateinit var play: ImageView
    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = checkBluetooth()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = checkBluetooth()
    }

    private fun checkBluetooth() {
        val d = Bluetooth.device(this)
        if (d == null && !preview) {
            Toast.makeText(this, I18n.tr("Bluetooth disconnected, DJ mode closed"), Toast.LENGTH_SHORT).show()
            finish()
        } else if (::device.isInitialized) {
            device.text = "\u25CF  " + (d?.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Bluetooth speaker")
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val service = MusicService.instance
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(28))
        }

        // Header: back, title, the connected speaker.
        box.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(iconButton(R.drawable.ic_back, "Back") { finish() })
            addView(label("DJ MODE", 26f).apply {
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC)
                gravity = Gravity.CENTER
                post { paint.shader = LinearGradient(0f, 0f, width.toFloat(), 0f, PURPLE, PINK, Shader.TileMode.CLAMP); invalidate() }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(View(context), LinearLayout.LayoutParams(dp(48), dp(48)))
        })
        device = label("\u25CF  Bluetooth speaker", 13f, Color.parseColor("#6BE08F")).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, dp(10))
        }
        box.addView(device)

        // The four sound shapes.
        val modes = listOf("VOCALS", "BASS", "SMOOTH", "LOW END")
        val pills = mutableListOf<TextView>()
        var chosen = service?.djMode() ?: -1
        fun paintPills() = pills.forEachIndexed { i, t ->
            t.setTextColor(if (i == chosen) Color.parseColor("#2A0E1E") else Color.parseColor("#C9C9CF"))
            t.background = if (i == chosen) GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.parseColor("#FFD3E6"), Color.parseColor("#FF8FC0")))
                .apply { cornerRadius = dp(18).toFloat() } else rounded(Color.parseColor("#26262A"), 18)
        }
        box.addView(LinearLayout(this).apply {
            background = neo(24)
            setPadding(dp(6), dp(6), dp(6), dp(6))
            modes.forEachIndexed { i, name ->
                val t = label(name, 12f).apply {
                    gravity = Gravity.CENTER
                    typeface = Typeface.DEFAULT_BOLD
                    setPadding(0, dp(9), 0, dp(9))
                    setOnClickListener { chosen = i; service?.setDjMode(i); paintPills() }
                }
                pills += t
                addView(t, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(2), 0, dp(2), 0) })
            }
        })
        paintPills()

        // Bass knob on the left; switches and speed on the right.
        val knobValue = (service?.bassLevel() ?: 0) / 1000f
        val knobLabel = label("BASS  ${(knobValue * 100).toInt()}%", 13f, MUTED).apply { gravity = Gravity.CENTER }
        val knob = Knob(this, knobValue) { v ->
            service?.setBass((v * 1000).toInt())
            knobLabel.text = I18n.tr("BASS") + "  ${(v * 100).toInt()}%"
        }
        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(knob, LinearLayout.LayoutParams(dp(170), dp(170)))
            addView(knobLabel, LinearLayout.LayoutParams(dp(170), -2))
        }
        fun switchRow(name: String, on: Boolean, change: (Boolean) -> Unit) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = neo(26)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            addView(label(name, 12f, Color.parseColor("#C9C9CF")).apply { typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER })
            addView(NeoSwitch(context, on, change), LinearLayout.LayoutParams(dp(86), dp(36)).apply { topMargin = dp(6) })
        }
        val speedText = label("SPEED  1.00x", 12f, MUTED).apply { gravity = Gravity.CENTER }
        val speed = SeekBar(this).apply {
            max = 40
            progress = 20
            progressTintList = android.content.res.ColorStateList.valueOf(PINK)
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                    val rate = 0.8f + value * 0.01f
                    speedText.text = I18n.tr("SPEED") + String.format(java.util.Locale.US, "  %.2fx", rate)
                    if (fromUser) controller?.setPlaybackSpeed(rate)
                }
                override fun onStartTrackingTouch(bar: SeekBar) {}
                override fun onStopTrackingTouch(bar: SeekBar) {}
            })
        }
        val right = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(switchRow("SURROUND", (service?.virtualLevel() ?: 0) > 0) { on -> service?.setVirtual(if (on) 800 else 0) })
            addView(switchRow("EQUALIZER", service?.eqState()?.on == true) { on -> service?.setEqOn(on) },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
            addView(speedText, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
            addView(speed)
        }
        box.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(left)
            addView(right, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(14) })
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })

        // The live waveform.
        box.addView(Waveform(this).apply { background = neo(16) }, LinearLayout.LayoutParams(-1, dp(64)).apply { topMargin = dp(14) })

        // Three sliders: boost, treble, echo.
        fun column(name: String, slider: View, value: TextView) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(value)
            addView(slider, LinearLayout.LayoutParams(dp(56), dp(170)))
            addView(label(name, 12f, MUTED).apply { gravity = Gravity.CENTER })
        }
        val boostText = label(Logic.boostMillibels(service?.boostLevel() ?: 0).let { "+%.1f dB".format(java.util.Locale.US, it / 100f) }, 12f, MUTED)
        val trebleText = label("%+d%%".format(service?.trebleLevel() ?: 0), 12f, MUTED)
        val echoText = label(MusicService.reverbNames.getOrElse(service?.reverbIndex() ?: 0) { "None" }, 12f, MUTED)
        val sliders = LinearLayout(this).apply {
            background = neo(26)
            setPadding(dp(10), dp(12), dp(10), dp(12))
            addView(column("BOOST", VerticalSlider(this@DjActivity, 0, 100, service?.boostLevel() ?: 0) { v ->
                service?.setBoost(v)
                boostText.text = "+%.1f dB".format(java.util.Locale.US, Logic.boostMillibels(v) / 100f)
            }, boostText), LinearLayout.LayoutParams(0, -2, 1f))
            addView(column("TREBLE", VerticalSlider(this@DjActivity, -100, 100, service?.trebleLevel() ?: 0) { v ->
                service?.setTreble(v)
                trebleText.text = "%+d%%".format(v)
            }, trebleText), LinearLayout.LayoutParams(0, -2, 1f))
            addView(column("ECHO", VerticalSlider(this@DjActivity, 0, 6, service?.reverbIndex() ?: 0) { v ->
                service?.setReverb(v)
                echoText.text = MusicService.reverbNames.getOrElse(v) { "None" }
            }, echoText), LinearLayout.LayoutParams(0, -2, 1f))
        }
        box.addView(sliders, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        box.addView(label("A high boost can make the sound crack. Start with the speaker's own volume low, then raise BOOST slowly.", 11f, MUTED).apply {
            setPadding(dp(6), dp(8), dp(6), 0)
        })

        // Play controls.
        play = iconButton(R.drawable.ic_play, "Play or pause") { controller?.let { if (it.isPlaying) it.pause() else it.play() } }
            .apply { background = rounded(Color.parseColor("#3A2540"), 30) }
        box.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER
            addView(iconButton(R.drawable.ic_prev, "Previous") { controller?.seekToPrevious() })
            addView(play, LinearLayout.LayoutParams(dp(60), dp(60)).apply { setMargins(dp(16), 0, dp(16), 0) })
            addView(iconButton(R.drawable.ic_next, "Next") { controller?.seekToNext() })
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })

        setContentView(ScrollView(this).apply {
            setBackgroundColor(BACK)
            fitsSystemWindows = true
            isVerticalScrollBarEnabled = false
            addView(box)
        })
    }

    override fun onStart() {
        super.onStart()
        getSystemService(AudioManager::class.java).registerAudioDeviceCallback(callback, handler)
        checkBluetooth()
        val pending = MediaController.Builder(this, SessionToken(this, ComponentName(this, MusicService::class.java))).buildAsync()
        future = pending
        pending.addListener({
            if (pending.isCancelled) return@addListener
            controller = pending.get().also { c ->
                c.addListener(object : androidx.media3.common.Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) = refresh()
                })
            }
            refresh()
        }, mainExecutor)
    }

    private fun refresh() {
        play.setImageResource(if (controller?.isPlaying == true) R.drawable.ic_pause else R.drawable.ic_play)
    }

    override fun onStop() {
        super.onStop()
        getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(callback)
        controller = null
        future?.let { MediaController.releaseFuture(it) }
        future = null
    }
}
