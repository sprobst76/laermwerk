package de.sprobst.laermwerk.dsp.spectrum

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.sin

class SpectrogramAccumulatorTest {
    private val fs = 48_000

    private fun sine(freq: Double, amp: Double, seconds: Double, from: Int = 0): FloatArray =
        FloatArray((seconds * fs).toInt()) { (amp * sin(2 * PI * freq * (from + it) / fs)).toFloat() }

    private fun run(x: FloatArray, block: Int = 4800): List<DoubleArray> {
        val cols = mutableListOf<DoubleArray>()
        val acc = SpectrogramAccumulator(fs) { cols += it }
        var i = 0
        while (i < x.size) {
            val len = minOf(block, x.size - i)
            acc.push(x.copyOfRange(i, i + len), len)
            i += len
        }
        return cols
    }

    @Test
    fun sineLandsInItsThirdOctaveBandWithExpectedLevel() {
        val cols = run(sine(1000.0, 0.5, 3.0))
        val last = cols.last()
        val band = ThirdOctaveBands.indexOf(0) // 1 kHz
        // A sine of amplitude A has mean square A^2/2 -> 10*log10(0.125) = -9.03 dBFS (Hann scalloping < 0.2 dB).
        assertEquals(-9.03, last[band], 0.3)
        val peak = last.indices.maxBy { last[it] }
        assertEquals(band, peak)
        // neighbours are at least 20 dB lower
        assertTrue(last[band - 2] < last[band] - 20)
        assertTrue(last[band + 2] < last[band] - 20)
    }

    @Test
    fun lowestDisplayBandsAreResolved() {
        val cols = run(sine(31.5, 0.5, 3.0))
        val last = cols.last()
        assertEquals(ThirdOctaveBands.indexOf(-15), last.indices.maxBy { last[it] }) // 31.5 Hz
        assertEquals(-9.03, last[ThirdOctaveBands.indexOf(-15)], 0.6)
    }

    @Test
    fun columnCadenceIsOnePerSliceAfterFirstFullFrame() {
        val cols = run(sine(1000.0, 0.1, 5.0))
        // first column once 16384 samples exist (0.341 s), then one per 250 ms: 1 + floor((5 - 0.341) / 0.25) = 19
        assertEquals(19, cols.size)
        assertEquals(ThirdOctaveBands.COUNT, cols[0].size)
    }

    @Test
    fun blockSizeDoesNotChangeTheResult() {
        val x = sine(2000.0, 0.3, 2.0)
        val a = run(x, 4800)
        val b = run(x, 997)
        assertEquals(a.size, b.size)
        for (i in a.indices) for (k in a[i].indices) assertEquals(a[i][k], b[i][k], 1e-9)
    }

    @Test
    fun followsAChangingSignal() {
        val quiet = sine(500.0, 0.01, 2.0)
        val loud = sine(500.0, 0.5, 2.0, from = quiet.size)
        val cols = run(quiet + loud)
        val band = ThirdOctaveBands.indexOf(-3) // 500 Hz
        assertTrue(cols.first()[band] < -40)
        assertTrue(cols.last()[band] > -12)
    }

    @Test
    fun silenceGivesMinusInfinityAndShortInputGivesNoColumn() {
        assertTrue(run(FloatArray(fs)).all { c -> c.all { it == Double.NEGATIVE_INFINITY } })
        assertEquals(0, run(FloatArray(10_000)).size)
    }

    @Test
    fun shortPcmIsScaledLikeFloat() {
        val x = sine(1000.0, 0.5, 2.0)
        val cols = mutableListOf<DoubleArray>()
        val acc = SpectrogramAccumulator(fs) { cols += it }
        acc.push(ShortArray(x.size) { (x[it] * 32768f).toInt().toShort() })
        assertEquals(-9.03, cols.last()[ThirdOctaveBands.indexOf(0)], 0.3)
    }
}
