package de.sprobst.laermwerk.dsp

import de.sprobst.laermwerk.dsp.fft.Fft
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

/** Test signal generators; all return samples normalised to +-1.0 scale (RMS set by caller). */
object TestSignals {

    fun sine(freq: Double, fs: Double, n: Int, amplitude: Double = 1.0): DoubleArray =
        DoubleArray(n) { amplitude * sin(2.0 * PI * freq * it / fs) }

    /** Gaussian white noise, seeded, scaled to [rms]. */
    fun white(n: Int, seed: Long = 1L, rms: Double = 0.1): DoubleArray {
        val r = java.util.Random(seed)
        return scaleToRms(DoubleArray(n) { r.nextGaussian() }, rms)
    }

    /** Pink noise by 1/sqrt(f) amplitude shaping in the frequency domain; n must be a power of two. */
    fun pink(n: Int, seed: Long = 1L, rms: Double = 0.1): DoubleArray {
        val white = white(n, seed, 1.0)
        val (re, im) = Fft.realForward(white)
        for (k in 1 until n / 2) {
            val g = 1.0 / sqrt(k.toDouble())
            re[k] *= g; im[k] *= g
            re[n - k] *= g; im[n - k] *= g
        }
        re[0] = 0.0; im[0] = 0.0
        re[n / 2] *= 1.0 / sqrt(n / 2.0)
        im[n / 2] = 0.0
        Fft.inverse(re, im)
        return scaleToRms(re, rms)
    }

    fun scaleToRms(x: DoubleArray, rms: Double): DoubleArray {
        var s = 0.0
        for (v in x) s += v * v
        val g = rms / sqrt(s / x.size)
        return DoubleArray(x.size) { x[it] * g }
    }
}
