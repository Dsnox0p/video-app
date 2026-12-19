package com.dsnox.aurix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class SpectrumTest {
    private fun sine(hz: Double, amplitude: Double, rate: Int) =
        FloatArray(SpectrumMath.SIZE) { (amplitude * sin(2 * PI * hz * it / rate)).toFloat() }

    private fun bandOf(hz: Double, rate: Int, count: Int): Int {
        val high = minOf(16000.0, rate / 2.0 * 0.95)
        return (count * Math.log(hz / 40.0) / Math.log(high / 40.0)).toInt()
    }

    @Test
    fun silenceShowsNothing() {
        val bands = SpectrumMath.bands(FloatArray(SpectrumMath.SIZE), 44_100, 48)
        assertTrue(bands.all { it == 0f })
    }

    @Test
    fun aToneLightsItsOwnBand() {
        val rate = 44_100
        val bands = SpectrumMath.bands(sine(1000.0, 0.5, rate), rate, 48)
        val loudest = bands.indices.maxByOrNull { bands[it] }!!
        assertTrue("loudest was $loudest", Math.abs(loudest - bandOf(1000.0, rate, 48)) <= 1)
        assertTrue(bands[loudest] > 0.8f)
        assertTrue(bands[bandOf(10_000.0, rate, 48)] < 0.2f)
        assertTrue(bands[bandOf(80.0, rate, 48)] < 0.2f)
    }

    @Test
    fun louderToneGivesLongerBar() {
        val rate = 48_000
        val quiet = SpectrumMath.bands(sine(440.0, 0.02, rate), rate, 48).max()
        val loud = SpectrumMath.bands(sine(440.0, 0.8, rate), rate, 48).max()
        assertTrue(loud > quiet)
    }

    @Test
    fun fftFindsTheRightBin() {
        val re = FloatArray(SpectrumMath.SIZE) { sin(2 * PI * 16 * it / SpectrumMath.SIZE).toFloat() }
        val im = FloatArray(SpectrumMath.SIZE)
        SpectrumMath.fft(re, im)
        val mags = FloatArray(SpectrumMath.SIZE / 2) { Math.hypot(re[it].toDouble(), im[it].toDouble()).toFloat() }
        assertEquals(16, mags.indices.maxByOrNull { mags[it] })
    }
}
