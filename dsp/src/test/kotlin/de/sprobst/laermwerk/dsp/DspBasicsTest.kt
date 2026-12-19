package de.sprobst.laermwerk.dsp

import de.sprobst.laermwerk.dsp.fft.Fft
import de.sprobst.laermwerk.dsp.filter.Biquad
import de.sprobst.laermwerk.dsp.filter.SosCascade
import de.sprobst.laermwerk.dsp.util.rmsDb
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin

class DspBasicsTest {

    @Test
    fun fftMatchesNaiveDft() {
        val n = 1024
        val x = TestSignals.white(n, seed = 7, rms = 0.5)
        val (re, im) = Fft.realForward(x)
        var maxErr = 0.0
        for (k in 0 until n) {
            var sr = 0.0; var si = 0.0
            for (t in 0 until n) {
                val a = -2.0 * PI * ((k.toLong() * t) % n) / n
                sr += x[t] * cos(a); si += x[t] * sin(a)
            }
            maxErr = maxOf(maxErr, abs(sr - re[k]), abs(si - im[k]))
        }
        assertTrue(maxErr < 1e-9, "max error $maxErr")
    }

    @Test
    fun parseval() {
        val n = 4096
        val x = TestSignals.white(n, seed = 3, rms = 0.3)
        val (re, im) = Fft.realForward(x)
        val et = x.sumOf { it * it }
        val ef = (0 until n).sumOf { re[it] * re[it] + im[it] * im[it] } / n
        assertTrue(abs(et - ef) / et < 1e-12, "rel ${abs(et - ef) / et}")
    }

    @Test
    fun inverseRoundTrip() {
        val x = TestSignals.white(256, seed = 5)
        val (re, im) = Fft.realForward(x)
        Fft.inverse(re, im)
        for (i in x.indices) assertEquals(x[i], re[i], 1e-12)
    }

    @Test
    fun biquadIdentity() {
        val x = TestSignals.white(1000, seed = 2)
        val y = SosCascade(Biquad(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)).process(x)
        for (i in x.indices) assertEquals(x[i], y[i], 0.0)
    }

    @Test
    fun fullScaleSineIsMinus3dB() {
        val x = TestSignals.sine(1000.0, 48000.0, 48000)
        assertEquals(-3.010, rmsDb(x), 0.001)
    }

    @Test
    fun pinkNoiseSlopeIsMinus10DbPerDecade() {
        val fs = 48000.0
        val seg = 4096
        val total = 1 shl 20
        val x = TestSignals.pink(total, seed = 11)
        val psd = DoubleArray(seg / 2)
        val segs = total / seg
        for (s in 0 until segs) {
            val w = DoubleArray(seg) { x[s * seg + it] * (0.5 - 0.5 * cos(2 * PI * it / seg)) }
            val (re, im) = Fft.realForward(w)
            for (k in 1 until seg / 2) psd[k] += re[k] * re[k] + im[k] * im[k]
        }
        // log-spaced band averages from 100 Hz to 10 kHz, then least-squares slope
        val xs = ArrayList<Double>(); val ys = ArrayList<Double>()
        var lo = 100.0
        while (lo * 1.26 <= 10000.0) {
            val hi = lo * 1.26
            val k0 = Math.ceil(lo / fs * seg).toInt(); val k1 = Math.floor(hi / fs * seg).toInt()
            if (k1 >= k0) {
                val p = (k0..k1).sumOf { psd[it] } / (k1 - k0 + 1)
                xs.add(log10(sqrt2(lo * hi))); ys.add(10 * log10(p))
            }
            lo = hi
        }
        val mx = xs.average(); val my = ys.average()
        val slope = xs.indices.sumOf { (xs[it] - mx) * (ys[it] - my) } / xs.sumOf { (it - mx) * (it - mx) }
        assertEquals(-10.0, slope, 0.5)
    }

    private fun sqrt2(v: Double) = kotlin.math.sqrt(v)
}
