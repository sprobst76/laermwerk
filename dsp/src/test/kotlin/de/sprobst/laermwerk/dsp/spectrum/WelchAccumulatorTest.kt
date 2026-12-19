package de.sprobst.laermwerk.dsp.spectrum

import de.sprobst.laermwerk.dsp.TestSignals
import de.sprobst.laermwerk.dsp.fft.Fft
import de.sprobst.laermwerk.dsp.filter.designAWeighting
import de.sprobst.laermwerk.dsp.level.LevelAccumulator
import de.sprobst.laermwerk.dsp.util.dbToPower
import de.sprobst.laermwerk.dsp.util.powerToDb
import de.sprobst.laermwerk.dsp.util.rmsDb
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

class WelchAccumulatorTest {

    private val fs = 48000

    private fun welch(x: DoubleArray, fs: Int = this.fs) = WelchAccumulator(fs).also { it.push(x) }

    @Test
    fun bandTableIsConsistent() {
        val b = ThirdOctaveBands
        assertEquals(27, b.COUNT)
        assertEquals(1000.0, b.centerHz[b.indexOf(0)], 1e-9)
        for (i in 0 until b.COUNT) {
            // exact centre within 2 % of nominal, edges contiguous
            assertTrue(abs(b.centerHz[i] / b.nominalHz[i] - 1.0) < 0.02, "band $i")
            if (i > 0) assertEquals(b.upperHz[i - 1], b.lowerHz[i], 1e-9 * b.lowerHz[i])
            // A-correction table matches the analytic IEC 61672-1 curve (2-decimal rounding)
            assertEquals(aWeightingDb(b.centerHz[i]), b.aCorrectionDb[i], 0.006, "A at band $i")
        }
        assertEquals(b.nominalNames.size, b.COUNT)
    }

    @Test
    fun parsevalWhiteNoise30s() {
        val x = TestSignals.white(30 * fs, seed = 11, rms = 0.1)
        val w = welch(x)
        val total = w.psd().sum() * w.binHz
        val diff = powerToDb(total) - rmsDb(x)
        assertTrue(abs(diff) <= 0.1, "Parseval diff $diff dB")
    }

    @Test
    fun whiteNoiseBandLevelsMatchBandwidth() {
        val sigma = 0.1
        val x = TestSignals.white(120 * fs, seed = 21, rms = sigma)
        val levels = welch(x).bandLevelsZ()
        for (i in 0 until ThirdOctaveBands.COUNT) {
            val bw = ThirdOctaveBands.upperHz[i] - ThirdOctaveBands.lowerHz[i]
            val expected = 10.0 * log10(bw * 2.0 * sigma * sigma / fs)
            assertEquals(expected, levels[i], 0.5, "band ${ThirdOctaveBands.nominalNames[i]}")
        }
    }

    @Test
    fun pinkNoiseIsFlatAndASumMatchesAWeightedLevel() {
        // 2^23 samples = 174.8 s periodic pink noise (>= 120 s required by the plan).
        val x = TestSignals.pink(1 shl 23, seed = 5, rms = 0.05)
        val levels = welch(x).bandLevelsZ()
        val from = ThirdOctaveBands.indexOf(-15) // 31.5 Hz
        val to = ThirdOctaveBands.indexOf(9) // 8 kHz
        val sub = levels.copyOfRange(from, to + 1)
        val mean = sub.average()
        for (i in sub.indices) {
            assertEquals(mean, sub[i], 1.0, "pink band ${ThirdOctaveBands.nominalNames[from + i]}")
        }

        // Reference A-weighted level: ideal analytic A-weighting applied per FFT bin of the whole
        // signal (Parseval), independent of Welch and of band-centre A corrections.
        val (re, im) = Fft.realForward(x)
        val n = x.size
        var sumA = 0.0
        for (k in 1 until n / 2) {
            val f = k.toDouble() * fs / n
            sumA += 2.0 * (re[k] * re[k] + im[k] * im[k]) * dbToPower(aWeightingDb(f))
        }
        val laeqRef = powerToDb(sumA / (n.toDouble() * n))
        val aBands = ThirdOctaveBands.toA(levels)
        val laeqBands = powerToDb(aBands.sumOf { dbToPower(it) })
        assertTrue(abs(laeqBands - laeqRef) <= 0.5, "A-band sum $laeqBands vs analytic $laeqRef")

        // Plan acceptance: A-band sum vs. the real LAeq of T02 filter + T03 accumulator.
        val aw = designAWeighting(fs)
        val acc = LevelAccumulator(fs.toDouble())
        acc.push(aw.process(x))
        val laeq = acc.laeq()
        assertTrue(abs(laeqBands - laeq) <= 0.5, "A-band sum $laeqBands vs LAeq $laeq")
    }

    @Test
    fun sine1kHzLandsInItsBand() {
        val x = TestSignals.sine(1000.0, fs.toDouble(), 30 * fs, amplitude = 0.1)
        val levels = welch(x).bandLevelsZ()
        val i = ThirdOctaveBands.indexOf(0)
        assertEquals(-23.01, levels[i], 0.1)
        assertTrue(levels[i] - levels[i - 1] >= 25.0, "lower neighbour ${levels[i - 1]}")
        assertTrue(levels[i] - levels[i + 1] >= 25.0, "upper neighbour ${levels[i + 1]}")
    }

    @Test
    fun sine31_5HzLandsInItsBand() {
        val x = TestSignals.sine(31.5, fs.toDouble(), 30 * fs, amplitude = 0.1)
        val levels = welch(x).bandLevelsZ()
        assertEquals(-23.01, levels[ThirdOctaveBands.indexOf(-15)], 0.2)
    }

    @Test
    fun sineAt44100() {
        val x = TestSignals.sine(1000.0, 44100.0, 30 * 44100, amplitude = 0.1)
        val levels = welch(x, 44100).bandLevelsZ()
        assertEquals(-23.01, levels[ThirdOctaveBands.indexOf(0)], 0.1)
    }

    @Test
    fun streamingIsIndependentOfBlockSizes() {
        val x = TestSignals.white(5 * 65536 + 123, seed = 9)
        val whole = welch(x)
        val chunked = WelchAccumulator(fs)
        var pos = 0
        var step = 1
        while (pos < x.size) {
            val end = minOf(x.size, pos + step)
            chunked.push(x, pos, end)
            pos = end
            step = step * 7 % 9973 + 1
        }
        assertEquals(whole.frameCount, chunked.frameCount)
        assertEquals(9, whole.frameCount) // (5*65536+123 - 65536) / 32768 + 1
        assertArrayEquals(whole.psd(), chunked.psd(), 0.0)
    }

    @Test
    fun shortAndFloatInputsMatchDouble() {
        val shorts = ShortArray(3 * 65536) { ((it * 7919L) % 20000 - 10000).toShort() }
        val asDouble = DoubleArray(shorts.size) { shorts[it] / 32768.0 }
        val asFloat = FloatArray(shorts.size) { asDouble[it].toFloat() }
        val ref = welch(asDouble).psd()
        assertArrayEquals(ref, WelchAccumulator(fs).also { it.push(shorts) }.psd(), 0.0)
        val fl = WelchAccumulator(fs).also { it.push(asFloat) }.psd()
        for (k in ref.indices) assertEquals(ref[k], fl[k], 1e-6 * ref[k] + 1e-30)
    }

    @Test
    fun noCompleteFrameGivesSilence() {
        val w = WelchAccumulator(fs)
        w.push(DoubleArray(1000) { 0.1 })
        assertEquals(0, w.frameCount)
        assertTrue(w.bandLevelsZ().all { it == Double.NEGATIVE_INFINITY })
    }

    @Test
    fun processes120sFasterThan5s() {
        val x = TestSignals.white(120 * fs, seed = 3)
        val t0 = System.nanoTime()
        val w = WelchAccumulator(fs)
        var pos = 0
        while (pos < x.size) {
            val end = minOf(x.size, pos + 4800)
            w.push(x, pos, end)
            pos = end
        }
        w.bandLevelsZ()
        val seconds = (System.nanoTime() - t0) / 1e9
        assertTrue(seconds < 5.0, "took $seconds s")
    }

    companion object {
        /** Analytic A-weighting (IEC 61672-1, plan 2.4.3); test oracle independent of T02. */
        fun aWeightingDb(f: Double): Double {
            val f1 = 20.598997; val f2 = 107.65265; val f3 = 737.86223; val f4 = 12194.217
            val f2sq = f * f
            val num = f4 * f4 * f2sq * f2sq
            val den = (f2sq + f1 * f1) * sqrt((f2sq + f2 * f2) * (f2sq + f3 * f3)) * (f2sq + f4 * f4)
            return 20.0 * log10(num / den) + 1.9997
        }
    }
}
