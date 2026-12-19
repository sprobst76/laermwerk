package de.sprobst.laermwerk.dsp.spectrum

import de.sprobst.laermwerk.dsp.TestSignals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class ToneDetectorTest {

    private val fs = 48000
    private val n = 1 shl 22 // ~87 s, power of two for the pink generator
    private val band125 = ThirdOctaveBands.indexOf(-9)

    private val pink: DoubleArray by lazy { TestSignals.pink(n, seed = 5, rms = 0.05) }

    /** Linear power of the pink noise in the 125 Hz band. */
    private val noiseBand125: Double by lazy {
        WelchAccumulator(fs).also { it.push(pink) }.bandPowersZ()[band125]
    }

    private fun withTone(x: DoubleArray, f: Double, amp: Double): DoubleArray =
        DoubleArray(x.size) { x[it] + amp * sin(2.0 * PI * f * it / fs) }

    /** Amplitude whose tone power is [db] above the noise power of the 125 Hz band. */
    private fun ampForBandExcess(db: Double): Double = sqrt(2.0 * noiseBand125 * 10.0.pow(db / 10.0))

    private fun detect(x: DoubleArray) = ToneDetector.detect(WelchAccumulator(fs).also { it.push(x) })

    @Test
    fun purePinkHasNoPeakAndNoFlag() {
        val r = detect(pink)
        assertNull(r.peak, "unexpected peak ${r.peaks}")
        assertTrue(r.tonalBands.isEmpty(), "unexpected flags ${r.tonalBands}")
    }

    @Test
    fun strongToneIsFoundAndFlagged() {
        val r = detect(withTone(pink, 120.0, ampForBandExcess(20.0)))
        val p = r.peak!!
        assertEquals(120.0, p.freqHz, 0.5)
        assertTrue(p.prominenceDb >= 15.0, "prominence ${p.prominenceDb}")
        assertTrue(r.tonalBands.any { it.bandIndex == band125 }, "flags ${r.tonalBands}")
    }

    @Test
    fun weakToneGivesPeakButNoBandFlag() {
        // Band-level excess ~ +10 dB < 15 dB threshold for 25-125 Hz.
        val r = detect(withTone(pink, 120.0, ampForBandExcess(10.0)))
        assertEquals(120.0, r.peak!!.freqHz, 0.5)
        assertTrue(r.tonalBands.none { it.bandIndex == band125 }, "flags ${r.tonalBands}")
    }

    @Test
    fun twoTonesStrongerReportedFirstBothListed() {
        val a1 = ampForBandExcess(15.0)
        val x = withTone(withTone(pink, 120.0, a1), 1000.0, a1 * 3.0)
        val r = detect(x)
        assertEquals(1000.0, r.peak!!.freqHz, 0.5)
        assertTrue(r.peaks.size >= 2, "peaks ${r.peaks}")
        assertTrue(r.peaks.any { abs(it.freqHz - 120.0) <= 0.5 }, "peaks ${r.peaks}")
        assertTrue(r.peaks.any { abs(it.freqHz - 1000.0) <= 0.5 }, "peaks ${r.peaks}")
    }

    @Test
    fun bandThresholdsFollowFrequencyRanges() {
        fun th(nominal: Double) = ToneDetector.bandThresholdDb(ThirdOctaveBands.nominalHz.toList().indexOf(nominal))
        assertEquals(15.0, th(25.0))
        assertEquals(15.0, th(125.0))
        assertEquals(8.0, th(160.0))
        assertEquals(8.0, th(400.0))
        assertEquals(5.0, th(500.0))
        assertEquals(5.0, th(10000.0))
    }
}
