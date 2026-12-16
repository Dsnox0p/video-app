package com.dsnox.aurix

import android.app.PendingIntent
import android.content.Intent
import android.media.audiofx.Equalizer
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

/** Keeps audio playing in the background and drives the notification and lock-screen controls. */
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
        val player = ExoPlayer.Builder(this).build()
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
        val open = PendingIntent.getActivity(this, 0, Intent(this, MusicActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        session = MediaSession.Builder(this, player).setSessionActivity(open).setCallback(object : MediaSession.Callback {
            override fun onAddMediaItems(
                mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: List<MediaItem>,
            ): ListenableFuture<List<MediaItem>> = Futures.immediateFuture(
                // Only items from the phone's media library are accepted.
                mediaItems.filter { it.mediaId.startsWith("content://media/") }
                    .map { it.buildUpon().setUri(it.mediaId).build() })
        }).build()
        instance = this
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    /** Minutes until playback pauses; 0 turns the timer off. */
    fun setSleep(minutes: Int) {
        handler.removeCallbacks(sleep)
        sleepAt = if (minutes == 0) 0 else SystemClock.elapsedRealtime() + minutes * 60_000L
        if (minutes > 0) handler.postDelayed(sleep, minutes * 60_000L)
    }

    /** Preset names of the phone's equalizer, or an empty list if the phone does not offer one. */
    fun presets(): List<String> = try {
        val eq = equalizer()
        (0 until eq.numberOfPresets).map { eq.getPresetName(it.toShort()) }
    } catch (e: RuntimeException) {
        emptyList()
    }

    fun usePreset(index: Int) {
        try {
            val eq = equalizer()
            if (index < 0) eq.enabled = false else {
                eq.usePreset(index.toShort())
                eq.enabled = true
            }
        } catch (_: RuntimeException) {
        }
    }

    private fun equalizer(): Equalizer = equalizer
        ?: Equalizer(0, (session!!.player as ExoPlayer).audioSessionId).also { equalizer = it }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(sleep)
        sleepAt = 0
        instance = null
        equalizer?.release()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    companion object {
        var instance: MusicService? = null
            private set
        var sleepAt = 0L
            private set
    }
}
