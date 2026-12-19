package de.sprobst.laermwerk.dsp.spectrum

import de.sprobst.laermwerk.dsp.fft.Fft
import de.sprobst.laermwerk.dsp.util.powerToDb
import kotlin.math.PI
import kotlin.math.cos

/**
 * Streaming third-octave spectrogram ("Soundteppich") for live display only; it never feeds the result.
 *
 * Every [sliceMs] one column is emitted: the last [n] samples (Hann window) are transformed once and the
 * one-sided PSD is integrated into [ThirdOctaveBands.COUNT] unweighted band levels in dBFS
 * (same scaling as [WelchAccumulator], so a full-scale sine reads about -3 dBFS in its band).
 * Bands without power are -Infinity. Columns start once [n] samples have been seen.
 *
 * Not thread-safe; call from one thread (the capture thread).
 */
class SpectrogramAccumulator(
    val fs: Int,
    private val n: Int = DEFAULT_N,
    sliceMs: Int = DEFAULT_SLICE_MS,
    private val onColumn: (DoubleArray) -> Unit,
) {
    init {
        require(fs > 0) { "fs must be positive" }
        require(Fft.isPowerOfTwo(n) && n >= 4) { "n must be a power of two >= 4: $n" }
        require(sliceMs > 0) { "sliceMs must be positive" }
    }

    /** Samples between two columns. */
    val hop: Int = maxOf(1, (fs.toLong() * sliceMs / 1000).toInt())

    private val binHz = fs.toDouble() / n
    private val window = DoubleArray(n) { 0.5 - 0.5 * cos(2.0 * PI * it / n) }
    private val windowPower = window.sumOf { it * it }
    private val ring = DoubleArray(n)
    private var written = 0L
    private var sinceColumn = 0
    private val re = DoubleArray(n)
    private val im = DoubleArray(n)

    fun push(samples: FloatArray, count: Int = samples.size) {
        require(count in 0..samples.size) { "invalid count $count" }
        for (i in 0 until count) add(samples[i].toDouble())
    }

    fun push(samples: ShortArray, count: Int = samples.size) {
        require(count in 0..samples.size) { "invalid count $count" }
        for (i in 0 until count) add(samples[i] / 32768.0)
    }

    private fun add(v: Double) {
        ring[(written % n).toInt()] = v
        written++
        if (written < n) return
        if (++sinceColumn >= hop || written == n.toLong()) {
            sinceColumn = 0
            emit()
        }
    }

    private fun emit() {
        val start = (written % n).toInt() // oldest sample of the last n
        for (i in 0 until n) {
            re[i] = ring[(start + i) % n] * window[i]
            im[i] = 0.0
        }
        Fft.forward(re, im)
        val psd = DoubleArray(n / 2 + 1)
        val scale = 1.0 / (fs.toDouble() * windowPower)
        for (k in psd.indices) {
            val c = if (k == 0 || k == n / 2) 1.0 else 2.0
            psd[k] = c * (re[k] * re[k] + im[k] * im[k]) * scale
        }
        val p = WelchAccumulator.bandPowers(psd, binHz)
        onColumn(DoubleArray(p.size) { powerToDb(p[it]) })
    }

    companion object {
        /** 16384 samples = 341 ms at 48 kHz, 2.9 Hz bins: resolves the 25 Hz third-octave band. */
        const val DEFAULT_N = 16384
        const val DEFAULT_SLICE_MS = 250
    }
}
