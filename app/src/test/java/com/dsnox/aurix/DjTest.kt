package com.dsnox.aurix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DjTest {
    @Test fun bluetoothTypesAreRecognised() {
        assertTrue(Bluetooth.isBluetoothType(8, 30))    // A2DP speaker or headphones
        assertTrue(Bluetooth.isBluetoothType(7, 30))    // SCO
        assertFalse(Bluetooth.isBluetoothType(2, 30))   // the phone's own speaker
        assertFalse(Bluetooth.isBluetoothType(3, 30))   // wired headset
    }

    @Test fun newBluetoothTypesNeedNewAndroid() {
        assertFalse(Bluetooth.isBluetoothType(26, 30))
        assertTrue(Bluetooth.isBluetoothType(26, 31))
        assertTrue(Bluetooth.isBluetoothType(27, 31))
        assertFalse(Bluetooth.isBluetoothType(30, 32))
        assertTrue(Bluetooth.isBluetoothType(30, 33))
    }

    @Test fun boostGrowsToAboutTwelveDecibels() {
        assertEquals(0, Logic.boostMillibels(0))
        assertEquals(600, Logic.boostMillibels(50))
        assertEquals(1200, Logic.boostMillibels(100))
        assertEquals(1200, Logic.boostMillibels(500))
        assertEquals(0, Logic.boostMillibels(-5))
    }

    @Test fun bandLevelsStayInsideTheRange() {
        assertEquals(1500, Logic.bandLevel(1f, -1500, 1500))
        assertEquals(-1500, Logic.bandLevel(-1f, -1500, 1500))
        assertEquals(750, Logic.bandLevel(0.5f, -1500, 1500))
        assertEquals(1500, Logic.bandLevel(9f, -1500, 1500))
    }

    @Test fun curvesRunSmoothlyAcrossAnyNumberOfBands() {
        val bass = Logic.DJ_CURVES[1]
        assertEquals(bass.first(), Logic.curveAt(bass, 0, 5), 0.0001f)
        assertEquals(bass.last(), Logic.curveAt(bass, 4, 5), 0.0001f)
        assertEquals(bass.first(), Logic.curveAt(bass, 0, 7), 0.0001f)
        assertEquals(bass.last(), Logic.curveAt(bass, 6, 7), 0.0001f)
        // Halfway between the first two points of the curve.
        assertEquals((bass[0] + bass[1]) / 2f, Logic.curveAt(bass, 1, 9), 0.0001f)
        assertEquals(bass[0], Logic.curveAt(bass, 0, 1), 0.0001f)
        assertEquals(4, Logic.DJ_CURVES.size)
    }
}
