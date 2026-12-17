package com.dsnox.aurix

import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView

/** Feeds the player decrypted bytes from memory only; no plain file is created. */
class VaultDataSource(private val vault: Vault, private val item: VaultItem) : BaseDataSource(false) {
    private var reader: VaultCrypto.Reader? = null
    private var position = 0L
    private var left = 0L
    private var uri: Uri? = null

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        val r = vault.reader(item)
        reader = r
        position = dataSpec.position
        left = if (dataSpec.length == C.LENGTH_UNSET.toLong()) r.length - position else dataSpec.length
        transferStarted(dataSpec)
        return left
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (left <= 0) return C.RESULT_END_OF_INPUT
        val n = reader!!.read(position, buffer, offset, minOf(length.toLong(), left).toInt())
        if (n < 0) return C.RESULT_END_OF_INPUT
        position += n
        left -= n
        bytesTransferred(n)
        return n
    }

    override fun getUri() = uri

    override fun close() {
        uri = null
        reader?.close()
        if (reader != null) transferEnded()
        reader = null
    }
}

class VaultPlayerActivity : ComponentActivity() {
    private var player: ExoPlayer? = null
    private var position = 0L

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onStart() {
        super.onStart()
        val vault = Vault(this)
        val item = intent.getStringExtra("id")?.let(vault::item) ?: return finish()
        val view = PlayerView(this)
        setContentView(view)
        val p = ExoPlayer.Builder(this).build()
        p.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                Toast.makeText(this@VaultPlayerActivity, "Nahi chal paaya: ${error.errorCodeName}", Toast.LENGTH_LONG).show()
            }
        })
        val factory = DataSource.Factory { VaultDataSource(vault, item) }
        p.setMediaSource(ProgressiveMediaSource.Factory(factory)
            .createMediaSource(MediaItem.fromUri("vault://${item.id}")), position)
        p.prepare()
        p.play()
        view.player = p
        player = p
    }

    override fun onStop() {
        super.onStop()
        position = player?.currentPosition ?: 0
        player?.release()
        player = null
    }
}
