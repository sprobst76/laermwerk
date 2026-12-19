package de.sprobst.laermwerk.dsp.spectrum

import de.sprobst.laermwerk.dsp.fft.Fft
import de.sprobst.laermwerk.dsp.util.powerToDb
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Streaming Welch power-spectral-density estimator (plan 2.4.5).
 *
 * Frame length [n] (default 65536), periodic Hann window, hop n/2, no detrending.
 * Feed samples (normalised to +-1.0) with [push]; incomplete trailing frames are ignored.
 *
 * One-sided PSD (power per Hz, bins 0..n/2):
 *   P_k = c * mean_frames(|X_k|^2) / (fs * sum(w^2)),  c = 2 except k = 0 and k = n/2.
 * With this scaling sum_k(P_k * df) equals the mean square of the signal (Parseval), and a sine of
 * amplitude A yields A^2/2 when its main lobe is summed.
 */
class WelchAccumulator(val fs: Int, val n: Int = DEFAULT_N) {

    init {
        require(fs > 0) { "fs must be positive" }
        require(Fft.isPowerOfTwo(n) && n >= 4) { "n must be a power of two >= 4: $n" }
    }

    val hop: Int = n / 2

    /** Bin spacing in Hz. */
    val binHz: Double = fs.toDouble() / n

    /** Number of completed frames averaged so far. */
    var frameCount: Int = 0
        private set

    private val window = DoubleArray(n) { 0.5 - 0.5 * cos(2.0 * PI * it / n) }
    private val windowPower = window.sumOf { it * it }

    private val buffer = DoubleArray(n)
    private var fill = 0

    private val re = DoubleArray(n)
    private val im = DoubleArray(n)
    private val powerSum = DoubleArray(n / 2 + 1)

    /** Pushes samples [from, to) of a normalised double signal. */
    fun push(samples: DoubleArray, from: Int = 0, to: Int = samples.size) {
        checkRange(samples.size, from, to)
        for (i in from until to) add(samples[i])
    }

    /** Pushes samples [from, to) of a normalised float signal. */
    fun push(samples: FloatArray, from: Int = 0, to: Int = samples.size) {
        checkRange(samples.size, from, to)
        for (i in from until to) add(samples[i].toDouble())
    }

    /** Pushes samples [from, to) of a 16-bit PCM signal (scaled by 1/32768). */
    fun push(samples: ShortArray, from: Int = 0, to: Int = samples.size) {
        checkRange(samples.size, from, to)
        for (i in from until to) add(samples[i] / 32768.0)
    }

    private fun checkRange(size: Int, from: Int, to: Int) {
        require(from in 0..size && to in from..size) { "invalid range [$from, $to) for size $size" }
    }

    private fun add(v: Double) {
        buffer[fill++] = v
        if (fill == n) {
            processFrame()
            System.arraycopy(buffer, hop, buffer, 0, n - hop)
            fill = n - hop
        }
    }

    private fun processFrame() {
        for (i in 0 until n) {
            re[i] = buffer[i] * window[i]
            im[i] = 0.0
        }
        Fft.forward(re, im)
        for (k in powerSum.indices) powerSum[k] += re[k] * re[k] + im[k] * im[k]
        frameCount++
    }

    /**
     * One-sided averaged PSD in power/Hz (length n/2 + 1). All zeros if no frame is complete yet.
     */
    fun psd(): DoubleArray {
        val out = DoubleArray(powerSum.size)
        if (frameCount == 0) return out
        val scale = 1.0 / (frameCount * fs.toDouble() * windowPower)
        for (k in out.indices) {
            val c = if (k == 0 || k == n / 2) 1.0 else 2.0
            out[k] = c * powerSum[k] * scale
        }
        return out
    }

    /** Linear power per third-octave band (length [ThirdOctaveBands.COUNT]). */
    fun bandPowersZ(): DoubleArray = bandPowers(psd(), binHz)

    /**
     * Unweighted third-octave band levels in dBFS (length [ThirdOctaveBands.COUNT]).
     * -Infinity for bands without power (e.g. before the first complete frame).
     */
    fun bandLevelsZ(): DoubleArray = bandPowersZ().let { p -> DoubleArray(p.size) { powerToDb(p[it]) } }

    companion object {
        const val DEFAULT_N = 65536

        /**
         * Integrates a one-sided PSD into third-octave band powers. Bin k represents
         * [(k - 1/2) * df, (k + 1/2) * df]; each bin contributes P_k times the width of its
         * overlap with the band edges.
         */
        fun bandPowers(psd: DoubleArray, binHz: Double): DoubleArray {
            val maxBin = psd.size - 1
            return DoubleArray(ThirdOctaveBands.COUNT) { b ->
                val fl = ThirdOctaveBands.lowerHz[b]
                val fu = ThirdOctaveBands.upperHz[b]
                val k0 = max(0, floor(fl / binHz - 0.5).toInt())
                val k1 = min(maxBin, ceil(fu / binHz + 0.5).toInt())
                var sum = 0.0
                for (k in k0..k1) {
                    val lo = max(fl, (k - 0.5) * binHz)
                    val hi = min(fu, (k + 0.5) * binHz)
                    if (hi > lo) sum += psd[k] * (hi - lo)
                }
                sum
            }
        }
    }
}
