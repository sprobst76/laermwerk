package de.sprobst.laermwerk.dsp

import de.sprobst.laermwerk.dsp.level.FastDetector
import de.sprobst.laermwerk.dsp.level.LevelAccumulator
import de.sprobst.laermwerk.dsp.level.SignalGuards
import de.sprobst.laermwerk.dsp.level.percentile
import de.sprobst.laermwerk.dsp.util.powerToDb
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.ln
import kotlin.math.log10

class LevelTest {
    private val fs = 48000.0

    @Test
    fun laeqOfSine() {
        val acc = LevelAccumulator(fs)
        acc.push(TestSignals.sine(1000.0, fs, 48000 * 5, 0.1))
        assertEquals(-23.01, acc.laeq(), 0.05)
    }

    @Test
    fun laeqOfTwoLevels() {
        val acc = LevelAccumulator(fs, discardSeconds = 0.0)
        val n = 48000 * 60
        acc.push(TestSignals.sine(1000.0, fs, n, Math.sqrt(2.0) * 0.1))   // -20 dB
        acc.push(TestSignals.sine(1000.0, fs, n, Math.sqrt(2.0) * 0.01))  // -40 dB
        val expected = 10 * log10((1e-2 + 1e-4) / 2)
        assertEquals(expected, acc.laeq(), 0.05)
        val blocks = acc.blockLaeq()
        assertEquals(12, blocks.size)
        assertTrue(acc.unstable())
    }

    @Test
    fun fastDecayRate() {
        val d = FastDetector(fs)
        repeat(48000 * 2) { d.process(0.5) }
        val p0 = powerToDb(d.power)
        repeat(48000) { d.process(0.0) }
        val rate = p0 - powerToDb(d.power)
        assertEquals(34.7, rate, 1.0)
    }

    @Test
    fun fastRiseTime() {
        val d = FastDetector(fs)
        val target = 1.0
        var n = 0
        while (powerToDb(d.process(1.0) / target) < -1.0) n++
        val t = (n + 1) / fs
        val expected = 0.125 * ln(1.0 / (1.0 - Math.pow(10.0, -0.1)))
        assertEquals(expected, t, 0.01)
        assertEquals(0.197, expected, 0.001)
    }

    @Test
    fun l95OfRamp() {
        // 0..100 dB in steps of 1 -> 101 values; 5th percentile = 5.0
        val ramp = DoubleArray(101) { it.toDouble() }
        assertEquals(5.0, percentile(ramp, 5.0), 1e-12)
        assertEquals(50.0, percentile(ramp, 50.0), 1e-12)
        assertEquals(0.5, percentile(doubleArrayOf(0.0, 1.0), 50.0), 1e-12)
        // -Infinity (LAF of digital silence) must not yield NaN
        val inf = Double.NEGATIVE_INFINITY
        assertEquals(inf, percentile(doubleArrayOf(inf, inf, inf), 5.0))
        assertEquals(inf, percentile(doubleArrayOf(inf, -50.0, -40.0), 5.0))
        assertEquals(-50.0, percentile(doubleArrayOf(inf, -50.0, -40.0), 50.0))
    }

    @Test
    fun lafSeriesAndExceedance() {
        val acc = LevelAccumulator(fs)
        acc.push(TestSignals.sine(1000.0, fs, 48000 * 11, 0.1))
        // 10 s after 1 s discard at 10 Hz
        assertEquals(100, acc.lafSeries().size)
        assertEquals(1, acc.blockLaeq().size)
        val ex = acc.exceedance()!!
        assertEquals(-23.01, ex.l95, 0.1)
        assertFalse(acc.unstable())
    }

    @Test
    fun clipping() {
        val s = ShortArray(1000) { 100 }
        assertFalse(SignalGuards.isClipped16(s))
        s[500] = 32767
        assertTrue(SignalGuards.isClipped16(s))
        s[500] = -32768
        assertTrue(SignalGuards.isClipped16(s))
        val f = FloatArray(100) { 0.5f }
        assertFalse(SignalGuards.isClippedFloat(f))
        f[3] = -0.9995f
        assertTrue(SignalGuards.isClippedFloat(f))
    }

    @Test
    fun digitalSilence() {
        assertTrue(SignalGuards.isDigitalSilence(DoubleArray(96000), fs))
        assertFalse(SignalGuards.isDigitalSilence(TestSignals.sine(1000.0, fs, 48000, 0.1), fs))
        // tiny non-zero noise below -120 dBFS over 1 s
        val tiny = DoubleArray(48000) { if (it % 2 == 0) 1e-7 else -1e-7 }
        assertTrue(SignalGuards.isDigitalSilence(tiny, fs))
        // short window, low level, not mostly zeros -> not silence
        assertFalse(SignalGuards.isDigitalSilence(DoubleArray(4800) { 1e-7 }, fs))
    }
}
