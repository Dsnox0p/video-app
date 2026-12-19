package com.dsnox.aurix

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** The loudness of each pitch band in the sound that is playing now (0 to 1). Written by the audio thread. */
object Spectrum {
    const val BANDS = 48
    val levels = FloatArray(BANDS)

    @Volatile var updated = 0L
}

/** Turns a short piece of sound into the loudness of [count] pitch bands. */
object SpectrumMath {
    const val SIZE = 512
    private val window = FloatArray(SIZE) { (0.5 - 0.5 * cos(2 * PI * it / (SIZE - 1))).toFloat() }

    /** Fast Fourier transform in place; the size must be a power of two. */
    fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val a = re[i]; re[i] = re[j]; re[j] = a
                val b = im[i]; im[i] = im[j]; im[j] = b
            }
        }
        var len = 2
        while (len <= n) {
            val angle = -2 * PI / len
            val wr = cos(angle).toFloat()
            val wi = sin(angle).toFloat()
            var i = 0
            while (i < n) {
                var cr = 1f
                var ci = 0f
                for (k in 0 until len / 2) {
                    val ur = re[i + k]; val ui = im[i + k]
                    val vr = re[i + k + len / 2] * cr - im[i + k + len / 2] * ci
                    val vi = re[i + k + len / 2] * ci + im[i + k + len / 2] * cr
                    re[i + k] = ur + vr; im[i + k] = ui + vi
                    re[i + k + len / 2] = ur - vr; im[i + k + len / 2] = ui - vi
                    val nr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = nr
                }
                i += len
            }
            len = len shl 1
        }
    }

    /** [samples] holds [SIZE] values between -1 and 1. Each result is 0 (quiet) to 1 (very loud). */
    fun bands(samples: FloatArray, sampleRate: Int, count: Int): FloatArray {
        val re = FloatArray(SIZE) { samples[it] * window[it] }
        val im = FloatArray(SIZE)
        fft(re, im)
        val out = FloatArray(count)
        val low = 40f
        val high = min(16_000f, sampleRate / 2f * 0.95f)
        val binHz = sampleRate.toFloat() / SIZE
        for (b in 0 until count) {
            val f0 = low * (high / low).pow(b.toFloat() / count)
            val f1 = low * (high / low).pow((b + 1f) / count)
            val k0 = max(1, floor(f0 / binHz).toInt())
            val k1 = min(SIZE / 2 - 1, max(k0, ceil(f1 / binHz).toInt() - 1))
            var peak = 0f
            for (k in k0..k1) peak = max(peak, hypot(re[k], im[k]))
            val db = 20f * log10(peak / (SIZE / 4f) + 1e-6f)
            out[b] = ((db + 60f) / 55f).coerceIn(0f, 1f)
        }
        return out
    }
}

/** Lets the sound pass unchanged and measures it, so that the music screen can show a real spectrum. */
@OptIn(UnstableApi::class)
class SpectrumProcessor : BaseAudioProcessor() {
    private var channels = 2
    private var rate = 44_100
    private val buffer = FloatArray(SpectrumMath.SIZE)
    private var filled = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) return AudioProcessor.AudioFormat.NOT_SET
        channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        rate = inputAudioFormat.sampleRate
        filled = 0
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val copy = inputBuffer.duplicate().order(inputBuffer.order())
        val frames = size / (2 * channels)
        for (f in 0 until frames) {
            var sum = 0f
            for (c in 0 until channels) sum += copy.short / 32768f
            buffer[filled++] = sum / channels
            if (filled == SpectrumMath.SIZE) {
                val bands = SpectrumMath.bands(buffer, rate, Spectrum.BANDS)
                for (i in bands.indices) Spectrum.levels[i] = bands[i]
                Spectrum.updated = System.nanoTime() / 1_000_000
                // Half of the window is kept, so that the picture moves smoothly.
                System.arraycopy(buffer, SpectrumMath.SIZE / 2, buffer, 0, SpectrumMath.SIZE / 2)
                filled = SpectrumMath.SIZE / 2
            }
        }
        val out = replaceOutputBuffer(size)
        out.put(inputBuffer)
        out.flip()
    }

    override fun onFlush() {
        filled = 0
    }
}
