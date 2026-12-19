package de.sprobst.laermwerk.ui.measure

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpectrogramModelTest {
    @Test
    fun fractionIsRelativeToPeakWithSixtyDbRange() {
        assertEquals(1f, SpectrogramModel.fraction(-20f, -20f), 1e-6f)
        assertEquals(0.5f, SpectrogramModel.fraction(-50f, -20f), 1e-6f)
        assertEquals(0f, SpectrogramModel.fraction(-80f, -20f), 1e-6f)
        assertEquals(0f, SpectrogramModel.fraction(-120f, -20f), 1e-6f)
        assertEquals(1f, SpectrogramModel.fraction(-10f, -20f), 1e-6f)
        assertEquals(0f, SpectrogramModel.fraction(Float.NEGATIVE_INFINITY, -20f), 1e-6f)
        assertEquals(0f, SpectrogramModel.fraction(Float.NaN, -20f), 1e-6f)
    }

    @Test
    fun peakIgnoresNonFiniteValuesAndBandsOutsideTheRange() {
        val a = floatArrayOf(0f, -40f, Float.NEGATIVE_INFINITY, -30f, -5f)
        val b = floatArrayOf(0f, -35f, Float.NaN, -50f, -2f)
        assertEquals(-30f, SpectrogramModel.peak(listOf(a, b), 1..3)!!, 0f)
        assertNull(SpectrogramModel.peak(emptyList(), 1..3))
        assertNull(SpectrogramModel.peak(listOf(floatArrayOf(Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY)), 0..1))
    }

    @Test
    fun colourScaleRunsFromDarkToBrightAndClamps() {
        val quiet = SpectrogramModel.color(0f)
        val loud = SpectrogramModel.color(1f)
        assertEquals(Color(0xFF0A0A28), quiet)
        assertEquals(Color(0xFFFFF082), loud)
        assertEquals(quiet, SpectrogramModel.color(-3f))
        assertEquals(loud, SpectrogramModel.color(7f))
        assertTrue(SpectrogramModel.color(0.5f).red > quiet.red)
    }
}
