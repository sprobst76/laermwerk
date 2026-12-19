package de.sprobst.laermwerk.dsp.analysis

import de.sprobst.laermwerk.dsp.TestSignals
import de.sprobst.laermwerk.dsp.filter.designAWeighting
import de.sprobst.laermwerk.dsp.level.LevelAccumulator
import de.sprobst.laermwerk.dsp.spectrum.ThirdOctaveBands
import de.sprobst.laermwerk.dsp.spectrum.WelchAccumulator
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.roundToInt

class MeasurementAnalyzerTest {

    private val fs = 48000
    private val total = 120 * fs
    private val block = 4800

    private fun runFloat(x: FloatArray, floor: SystemFloorRef? = null): MeasurementResult {
        val a = MeasurementAnalyzer(fs, InputEncoding.FLOAT, floor)
        val buf = FloatArray(block)
        var i = 0
        while (i < x.size) {
            val n = minOf(block, x.size - i)
            System.arraycopy(x, i, buf, 0, n)
            a.process(buf, n)
            i += n
        }
        return a.finish()
    }

    private fun runShort(x: ShortArray, floor: SystemFloorRef? = null): MeasurementResult {
        val a = MeasurementAnalyzer(fs, InputEncoding.PCM_16BIT, floor)
        val buf = ShortArray(block)
        var i = 0
        while (i < x.size) {
            val n = minOf(block, x.size - i)
            System.arraycopy(x, i, buf, 0, n)
            a.process(buf, n)
            i += n
        }
        return a.finish()
    }

    @Test
    fun pinkNoiseMatchesSingleModulesWithoutFlags() {
        val x = pink120
        val r = runFloat(x, SystemFloorRef(-90.0))
        assertEquals(0, r.flags, "flags ${Validity.decode(r.flags)}")
        assertFalse(r.isRejected)

        // Reference: the individual modules on the same data (discarding the first second).
        val aw = designAWeighting(fs)
        val lev = LevelAccumulator(fs.toDouble())
        val xa = DoubleArray(x.size) { aw.process(x[it].toDouble()) }
        lev.push(xa)
        val welch = WelchAccumulator(fs)
        welch.push(x, fs, x.size)

        assertEquals(lev.laeq(), r.laeqDbfs, 0.2)
        assertEquals(lev.laeq(), r.laeqDbfs, 1e-9, "analyzer should match exactly")
        assertEquals(lev.lafMax(), r.lafmaxDbfs, 1e-9)
        assertEquals(lev.exceedance()!!.l95, r.l95Dbfs, 1e-9)
        assertArrayEquals(welch.bandLevelsZ(), r.spectrumZDbfs, 1e-9)
        assertEquals(119.0, r.durationS, 1e-9)
        assertEquals(11, r.blockLeqDbfs.size)
        assertEquals(1190, r.lafSeriesDbfs.size)
        assertNull(r.peakHz)
        assertTrue(r.tonalBands.isEmpty())
        assertEquals(-90.0, r.floorLaeqDbfs)
        assertEquals(r.laeqDbfs + 90.0, r.floorDeltaDb!!, 1e-9)
        // Unweighted level -40 dBFS, but the generator's pink slope extends down to ~0.02 Hz (about
        // 20 octaves of equal energy, only ~10 of them audible), so the A-weighted LAeq is ~6 dB lower.
        // Independent oracle: per-bin power of the periodic segment times |H_A|^2 of the digital filter.
        val seg = DoubleArray(1 shl 21) { x[it].toDouble() }
        val (re, im) = de.sprobst.laermwerk.dsp.fft.Fft.realForward(seg)
        val n = seg.size
        var sumA = 0.0
        for (k in 1..n / 2) {
            val c = if (k == n / 2) 1.0 else 2.0
            val h = aw.magnitude(k.toDouble() * fs / n, fs.toDouble())
            sumA += c * (re[k] * re[k] + im[k] * im[k]) * h * h
        }
        val expected = 10.0 * kotlin.math.log10(sumA / (n.toDouble() * n))
        assertEquals(expected, r.laeqDbfs, 0.1, "LAeq vs spectral oracle")
        assertTrue(r.laeqDbfs in -47.0..-45.5, "LAeq ${r.laeqDbfs}")
        // Consistent with the sum of A-weighted bands.
        val aBandSum = 10.0 * kotlin.math.log10(ThirdOctaveBands.toA(r.spectrumZDbfs).sumOf { Math.pow(10.0, it / 10) })
        assertEquals(r.laeqDbfs, aBandSum, 0.5)
    }

    @Test
    fun sineEndToEndAbsoluteLevels() {
        // 1 kHz, A = 0.1 -> 20*lg(0.1/sqrt 2) = -23.01 dBFS; A-weighting is 0 dB at 1 kHz.
        val s1k = TestSignals.sine(1000.0, fs.toDouble(), 30 * fs, 0.1)
        val r = runFloat(FloatArray(s1k.size) { s1k[it].toFloat() }, SystemFloorRef(-90.0))
        assertEquals(-23.01, r.laeqDbfs, 0.05)
        assertEquals(-23.01, r.lafmaxDbfs, 0.05)
        assertEquals(-23.01, r.l95Dbfs, 0.05)
        assertEquals(-23.01, r.spectrumZDbfs[ThirdOctaveBands.indexOf(0)], 0.1)
        val aSum = 10.0 * kotlin.math.log10(ThirdOctaveBands.toA(r.spectrumZDbfs).sumOf { Math.pow(10.0, it / 10) })
        assertEquals(r.laeqDbfs, aSum, 0.1)

        // 100 Hz through the 16-bit path: LAeq = -23.01 + A(100 Hz) (-19.15 dB).
        val s100 = TestSignals.sine(100.0, fs.toDouble(), 30 * fs, 0.1)
        val rs = runShort(ShortArray(s100.size) { (s100[it] * 32768.0).roundToInt().toShort() })
        assertEquals(-23.01 + de.sprobst.laermwerk.dsp.filter.aWeightingDb(100.0), rs.laeqDbfs, 0.05)
    }

    @Test
    fun nonFiniteSampleRejectsWithoutPoisoningResults() {
        val x = pink120.copyOf(20 * fs)
        x[fs / 2] = Float.NaN // inside the discard period
        x[5 * fs] = Float.POSITIVE_INFINITY
        val r = runFloat(x, SystemFloorRef(-90.0))
        assertTrue(r.has(ValidityFlag.CAPTURE_ERROR))
        assertTrue(r.isRejected)
        assertTrue(r.laeqDbfs.isFinite(), "LAeq ${r.laeqDbfs}")
        assertTrue(r.spectrumZDbfs.all { it.isFinite() })
    }

    @Test
    fun digitalSilenceStatisticsAreNotNaN() {
        val r = runFloat(FloatArray(5 * fs), SystemFloorRef(-90.0))
        assertEquals(Double.NEGATIVE_INFINITY, r.laeqDbfs)
        assertEquals(Double.NEGATIVE_INFINITY, r.l95Dbfs)
        assertEquals(Double.NEGATIVE_INFINITY, r.l10Dbfs)
    }

    @Test
    fun noFloorReferenceSetsWarningOnly() {
        val r = runFloat(pink120)
        assertEquals(ValidityFlag.NO_FLOOR_REFERENCE.mask, r.flags)
        assertFalse(r.isRejected)
        assertNull(r.floorDeltaDb)
        assertNull(r.bandNearFloor)
    }

    @Test
    fun clipSampleInWindowRejects() {
        val x = pink120.copyOf()
        x[60 * fs] = 1.0f
        val r = runFloat(x, SystemFloorRef(-90.0))
        assertTrue(r.has(ValidityFlag.CLIPPED))
        assertTrue(r.isRejected)
    }

    @Test
    fun clipSampleDuringDiscardIsIgnored() {
        val x = pink120.copyOf()
        x[fs / 2] = 1.0f
        val r = runFloat(x, SystemFloorRef(-90.0))
        assertFalse(r.has(ValidityFlag.CLIPPED))
    }

    @Test
    fun clipped16BitSampleRejects() {
        val s = toShorts(pink120)
        s[70 * fs] = Short.MIN_VALUE
        val r = runShort(s, SystemFloorRef(-90.0))
        assertTrue(r.isRejected)
        assertTrue(r.has(ValidityFlag.CLIPPED))
    }

    @Test
    fun levelOneDbAboveFloorIsNearFloor() {
        val laeq = runFloat(pink120, SystemFloorRef(-90.0)).laeqDbfs
        val floorSpectrum = DoubleArray(ThirdOctaveBands.COUNT) { -200.0 }
        floorSpectrum[ThirdOctaveBands.indexOf(0)] = 0.0
        val r = runFloat(pink120, SystemFloorRef(laeq - 1.0, floorSpectrum))
        assertTrue(r.has(ValidityFlag.NEAR_FLOOR))
        assertFalse(r.isRejected)
        assertEquals(1.0, r.floorDeltaDb!!, 1e-9)
        val near = r.bandNearFloor!!
        assertTrue(near[ThirdOctaveBands.indexOf(0)])
        assertEquals(1, near.count { it })

        val clear = runFloat(pink120, SystemFloorRef(laeq - 3.5))
        assertFalse(clear.has(ValidityFlag.NEAR_FLOOR))
    }

    @Test
    fun levelJumpIsUnstable() {
        val x = pink120.copyOf()
        val g = Math.pow(10.0, 10.0 / 20.0).toFloat()
        for (i in 60 * fs until x.size) x[i] *= g
        val r = runFloat(x, SystemFloorRef(-90.0))
        assertTrue(r.has(ValidityFlag.UNSTABLE))
        assertFalse(r.isRejected)
    }

    @Test
    fun shortAndFloatPathsAgree() {
        val s = toShorts(pink120)
        val f = FloatArray(s.size) { s[it] / 32768f }
        val rs = runShort(s)
        val rf = runFloat(f)
        assertEquals(rs.laeqDbfs, rf.laeqDbfs, 0.01)
        assertEquals(rs.lafmaxDbfs, rf.lafmaxDbfs, 0.01)
        assertEquals(rs.lafminDbfs, rf.lafminDbfs, 0.01)
        assertEquals(rs.l95Dbfs, rf.l95Dbfs, 0.01)
        assertArrayEquals(rs.spectrumZDbfs, rf.spectrumZDbfs, 0.01)
        assertArrayEquals(rs.blockLeqDbfs, rf.blockLeqDbfs, 0.01)
        assertEquals(rs.flags, rf.flags)
        assertEquals(16, rs.effectiveBits)
        assertEquals(16, rf.effectiveBits, "16-bit converted float")
        assertEquals(0.0, rf.nonIntegerFraction)
    }

    @Test
    fun unquantisedFloatCountsAsHighResolution() {
        val r = runFloat(pink120.copyOf(10 * fs))
        assertEquals(24, r.effectiveBits)
        assertTrue(r.nonIntegerFraction > 0.9)
    }

    @Test
    fun digitalSilenceRejects() {
        val zeros = runFloat(FloatArray(10 * fs), SystemFloorRef(-90.0))
        assertTrue(zeros.has(ValidityFlag.DIGITAL_SILENCE))
        assertTrue(zeros.isRejected)

        // 2 s of near-silence (-130 dBFS, not exact zeros) inside otherwise normal noise.
        val x = pink120.copyOf(30 * fs)
        val g = Math.pow(10.0, -90.0 / 20.0).toFloat()
        for (i in 10 * fs until 12 * fs) x[i] *= g
        val r = runFloat(x, SystemFloorRef(-90.0))
        assertTrue(r.has(ValidityFlag.DIGITAL_SILENCE))

        // 0.5 s dropout is below the 1 s minimum.
        val y = pink120.copyOf(30 * fs)
        for (i in 10 * fs until 10 * fs + fs / 2) y[i] *= g
        assertFalse(runFloat(y, SystemFloorRef(-90.0)).has(ValidityFlag.DIGITAL_SILENCE))
    }

    @Test
    fun liveLevelAndFinishContract() {
        val a = MeasurementAnalyzer(fs, InputEncoding.FLOAT)
        assertEquals(Double.NEGATIVE_INFINITY, a.liveLafDb())
        a.process(pink120.copyOf(2 * fs))
        assertTrue(a.liveLafDb() in -50.0..-35.0, "live ${a.liveLafDb()}")
        a.finish()
        assertThrows(IllegalStateException::class.java) { a.process(FloatArray(10)) }
    }

    @Test
    fun tooShortInputGivesNaN() {
        val r = runFloat(pink120.copyOf(fs / 2))
        assertTrue(r.laeqDbfs.isNaN())
        assertTrue(r.l95Dbfs.isNaN())
        assertEquals(0.0, r.durationS)
    }

    @Test
    fun realTimeFactor() {
        val x = pink120
        runFloat(x.copyOf(5 * fs)) // warm-up
        // Best of three: wall-clock on shared CI runners is noisy (JIT, neighbours);
        // the minimum filters scheduling spikes. Limit = 10x real time for 120 s audio.
        val times = List(3) {
            val t0 = System.nanoTime()
            runFloat(x)
            (System.nanoTime() - t0) / 1e9
        }
        val best = times.min()
        assertTrue(best < 12.0, "120 s audio took $times s (best $best)")
    }

    @Test
    fun validityMasks() {
        assertTrue(Validity.isRejected(ValidityFlag.ABORTED.mask))
        assertFalse(Validity.isRejected(Validity.WARNING_MASK))
        assertEquals(0, Validity.REJECTION_MASK and Validity.WARNING_MASK)
        val m = Validity.maskOf(ValidityFlag.OVERRUN, ValidityFlag.UNCALIBRATED)
        assertEquals(setOf(ValidityFlag.OVERRUN, ValidityFlag.UNCALIBRATED), Validity.decode(m))
        assertEquals(ValidityFlag.entries.size, ValidityFlag.entries.map { it.bitIndex }.toSet().size)
    }

    private fun toShorts(x: FloatArray) = ShortArray(x.size) {
        (x[it] * 32768f).roundToInt().coerceIn(-32767, 32766).toShort()
    }

    companion object {
        /** 120 s of pink noise at -40 dBFS RMS: a circularly synthesised 2^21 segment repeated seamlessly. */
        val pink120: FloatArray by lazy {
            val seg = TestSignals.pink(1 shl 21, seed = 11, rms = 0.01)
            check(seg.all { abs(it) < 0.9 })
            FloatArray(120 * 48000) { seg[it % seg.size].toFloat() }
        }
    }
}
