package de.sprobst.laermwerk.dsp.fft

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Iterative radix-2 complex FFT (forward, unnormalised). */
object Fft {

    fun isPowerOfTwo(n: Int): Boolean = n > 0 && (n and (n - 1)) == 0

    /** In-place forward FFT on separate real/imaginary arrays; size must be a power of two. */
    fun forward(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        require(im.size == n) { "re/im size mismatch" }
        require(isPowerOfTwo(n)) { "FFT size must be a power of two: $n" }
        if (n == 1) return

        // bit-reversal permutation
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }

        var len = 2
        while (len <= n) {
            val half = len / 2
            val step = -2.0 * PI / len
            for (k in 0 until half) {
                val wr = cos(step * k)
                val wi = sin(step * k)
                var i = k
                while (i < n) {
                    val a = i + half
                    val xr = re[a] * wr - im[a] * wi
                    val xi = re[a] * wi + im[a] * wr
                    re[a] = re[i] - xr
                    im[a] = im[i] - xi
                    re[i] += xr
                    im[i] += xi
                    i += len
                }
            }
            len = len shl 1
        }
    }

    /** In-place inverse FFT (normalised by 1/N). */
    fun inverse(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        for (i in 0 until n) im[i] = -im[i]
        forward(re, im)
        val s = 1.0 / n
        for (i in 0 until n) {
            re[i] *= s
            im[i] = -im[i] * s
        }
    }

    /** FFT of a real signal; returns (re, im) of full length N. Input is not modified. */
    fun realForward(x: DoubleArray): Pair<DoubleArray, DoubleArray> {
        val re = x.copyOf()
        val im = DoubleArray(x.size)
        forward(re, im)
        return re to im
    }
}
