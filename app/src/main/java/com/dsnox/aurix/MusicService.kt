package com.dsnox.aurix

import android.app.PendingIntent
import android.content.Intent
import android.content.Context
import android.media.audiofx.BassBoost
import kotlin.math.max
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** One equalizer slider: its pitch in Hz and its level in millibels. */
class Band(val hz: Int, val level: Int)

/** What the equalizer screen needs to draw itself. */
class EqState(val on: Boolean, val bands: List<Band>, val presets: List<String>, val preset: Int, val min: Int, val max: Int)

/** Keeps audio playing in the background and drives the notification and lock-screen controls. */
@OptIn(UnstableApi::class)
class MusicService : MediaSessionService() {
    private var session: MediaSession? = null
    private var equalizer: Equalizer? = null
    private val handler = Handler(Looper.getMainLooper())
    private val sleep = Runnable {
        session?.player?.pause()
        sleepAt = 0
    }

    override fun onCreate() {
        super.onCreate()
        val factory = object : DefaultRenderersFactory(this) {
            // The sound passes through a meter that feeds the music screen's spectrum.
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean,
                                        enableAudioTrackPlaybackParams: Boolean): AudioSink =
                DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(SpectrumProcessor()))
                    .build()
        }
        val player = ExoPlayer.Builder(this, factory).build()
        player.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
        player.setHandleAudioBecomingNoisy(true)
        player.setWakeMode(C.WAKE_MODE_LOCAL)
        // Videos sent to the background only need their sound.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build()
        val store = MusicStore(this)
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                item?.let { store.played(it.mediaId) }
            }
        })
        val open = PendingIntent.getActivity(this, 0, Intent(this, NowPlayingActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        session = MediaSession.Builder(this, player).setSessionActivity(open).setCallback(object : MediaSession.Callback {
            override fun onAddMediaItems(
                mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: List<MediaItem>,
            ): ListenableFuture<List<MediaItem>> = Futures.immediateFuture(
                // Only items from the phone's media library are accepted.
                mediaItems.filter { it.mediaId.startsWith("content://media/") }
                    .map {
                        it.buildUpon().setUri(it.mediaId)
                            // The lock screen and notification show a turntable picture.
                            .setMediaMetadata(it.mediaMetadata.buildUpon()
                                .setArtworkData(TurntableArt.png, androidx.media3.common.MediaMetadata.PICTURE_TYPE_FRONT_COVER).build())
                            .build()
                    })
        }).build()
        instance = this
        runCatching { applySaved() }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    /** Minutes until playback pauses; 0 turns the timer off. */
    fun setSleep(minutes: Int) {
        handler.removeCallbacks(sleep)
        sleepAt = if (minutes == 0) 0 else SystemClock.elapsedRealtime() + minutes * 60_000L
        if (minutes > 0) handler.postDelayed(sleep, minutes * 60_000L)
    }

    // ---- Sound effects (equalizer, bass, surround, reverb) ----------------------------------------

    private val fx by lazy { getSharedPreferences("effects", MODE_PRIVATE) }
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var reverb: PresetReverb? = null
    private var loudness: LoudnessEnhancer? = null

    private fun sessionId() = (session!!.player as ExoPlayer).audioSessionId

    private fun equalizer(): Equalizer = equalizer ?: Equalizer(0, sessionId()).also {
        equalizer = it
        val saved = fx.getString("levels", null)?.split(',')?.mapNotNull { v -> v.toIntOrNull() }
        if (saved != null && saved.size == it.numberOfBands.toInt()) {
            saved.forEachIndexed { i, v -> it.setBandLevel(i.toShort(), v.toShort()) }
        }
        it.enabled = fx.getBoolean("on", false)
    }

    /** Puts back what the listener chose last time. */
    private fun applySaved() {
        if (fx.getBoolean("on", false)) equalizer()
        if (fx.getInt("bass", 0) > 0) setBass(fx.getInt("bass", 0))
        if (fx.getInt("virtual", 0) > 0) setVirtual(fx.getInt("virtual", 0))
        if (fx.getInt("reverb", 0) > 0) setReverb(fx.getInt("reverb", 0))
        if (fx.getInt("boost", 0) > 0) setBoost(fx.getInt("boost", 0))
    }

    /** The equalizer's bands and presets, or null if this phone has no equalizer. */
    fun eqState(): EqState? = try {
        val eq = equalizer()
        val range = eq.bandLevelRange
        EqState(eq.enabled,
            (0 until eq.numberOfBands.toInt()).map { Band(eq.getCenterFreq(it.toShort()) / 1000, eq.getBandLevel(it.toShort()).toInt()) },
            (0 until eq.numberOfPresets.toInt()).map { eq.getPresetName(it.toShort()) },
            fx.getInt("preset", -1), range[0].toInt(), range[1].toInt())
    } catch (e: RuntimeException) {
        null
    }

    fun setEqOn(on: Boolean) {
        try {
            equalizer().enabled = on
            fx.edit().putBoolean("on", on).apply()
        } catch (_: RuntimeException) {
        }
    }

    fun setBand(index: Int, level: Int) {
        try {
            val eq = equalizer()
            eq.setBandLevel(index.toShort(), level.toShort())
            fx.edit().putInt("preset", -1).putString("levels", levels(eq)).apply()
        } catch (_: RuntimeException) {
        }
    }

    fun usePreset(index: Int) {
        try {
            val eq = equalizer()
            eq.usePreset(index.toShort())
            eq.enabled = true
            fx.edit().putBoolean("on", true).putInt("preset", index).putString("levels", levels(eq)).apply()
        } catch (_: RuntimeException) {
        }
    }

    private fun levels(eq: Equalizer) = (0 until eq.numberOfBands.toInt()).joinToString(",") { eq.getBandLevel(it.toShort()).toString() }

    fun bassLevel() = fx.getInt("bass", 0)
    fun virtualLevel() = fx.getInt("virtual", 0)
    fun reverbIndex() = fx.getInt("reverb", 0)

    fun boostLevel() = fx.getInt("boost", 0)
    fun trebleLevel() = fx.getInt("treble", 0)
    fun djMode() = fx.getInt("djMode", -1)

    /** Software volume boost, 0 to 100 percent. 100 percent is [BOOST_MAX_MB] millibels, about 12 dB. */
    fun setBoost(percent: Int) {
        try {
            val p = percent.coerceIn(0, 100)
            val l = loudness ?: LoudnessEnhancer(sessionId()).also { loudness = it }
            l.setTargetGain(Logic.boostMillibels(p))
            l.enabled = p > 0
            fx.edit().putInt("boost", p).apply()
        } catch (_: RuntimeException) {
        }
    }

    /** Raises or lowers the two highest bands, -100 to 100 percent of what this phone allows. */
    fun setTreble(percent: Int) {
        try {
            val eq = equalizer()
            val range = eq.bandLevelRange
            val level = Logic.bandLevel(percent / 100f, range[0].toInt(), range[1].toInt())
            val n = eq.numberOfBands.toInt()
            for (i in max(0, n - 2) until n) eq.setBandLevel(i.toShort(), level.toShort())
            eq.enabled = true
            fx.edit().putBoolean("on", true).putInt("treble", percent).putInt("preset", -1).putString("levels", levels(eq)).apply()
        } catch (_: RuntimeException) {
        }
    }

    /** One of the DJ sound shapes: 0 Vocals, 1 Bass, 2 Smooth, 3 Low end. */
    fun setDjMode(index: Int) {
        try {
            val eq = equalizer()
            val range = eq.bandLevelRange
            val n = eq.numberOfBands.toInt()
            for (i in 0 until n) {
                val fraction = Logic.curveAt(Logic.DJ_CURVES[index.coerceIn(0, Logic.DJ_CURVES.lastIndex)], i, n)
                eq.setBandLevel(i.toShort(), Logic.bandLevel(fraction, range[0].toInt(), range[1].toInt()).toShort())
            }
            eq.enabled = true
            fx.edit().putBoolean("on", true).putInt("djMode", index).putInt("preset", -1).putString("levels", levels(eq)).apply()
        } catch (_: RuntimeException) {
        }
    }

    fun setBass(strength: Int) {
        try {
            val b = bassBoost ?: BassBoost(0, sessionId()).also { bassBoost = it }
            if (b.strengthSupported) b.setStrength(strength.toShort())
            b.enabled = strength > 0
            fx.edit().putInt("bass", strength).apply()
        } catch (_: RuntimeException) {
        }
    }

    fun setVirtual(strength: Int) {
        try {
            val v = virtualizer ?: Virtualizer(0, sessionId()).also { virtualizer = it }
            if (v.strengthSupported) v.setStrength(strength.toShort())
            v.enabled = strength > 0
            fx.edit().putInt("virtual", strength).apply()
        } catch (_: RuntimeException) {
        }
    }

    fun setReverb(index: Int) {
        try {
            val r = reverb ?: PresetReverb(0, sessionId()).also { reverb = it }
            r.preset = index.toShort()
            r.enabled = index > 0
            fx.edit().putInt("reverb", index).apply()
        } catch (_: RuntimeException) {
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(sleep)
        sleepAt = 0
        instance = null
        equalizer?.release()
        bassBoost?.release()
        virtualizer?.release()
        reverb?.release()
        loudness?.release()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    companion object {
        val reverbNames = listOf("None", "Small room", "Medium room", "Large room", "Medium hall", "Large hall", "Plate")

        var instance: MusicService? = null
            private set
        var sleepAt = 0L
            private set
    }
}
