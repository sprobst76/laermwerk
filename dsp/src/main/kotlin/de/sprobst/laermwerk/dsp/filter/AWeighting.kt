package de.sprobst.laermwerk.dsp.filter

import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

private const val F1 = 20.598997
private const val F2 = 107.65265
private const val F3 = 737.86223
private const val F4 = 12194.217
private const val A1000_DB = 1.9997

/** Analytic A-weighting (IEC 61672-1) in dB at frequency [f] Hz, 0 dB-normalised via A1000. */
fun aWeightingDb(f: Double): Double {
    val f2 = f * f
    val num = F4 * F4 * f2 * f2
    val den = (f2 + F1 * F1) * sqrt((f2 + F2 * F2) * (f2 + F3 * F3)) * (f2 + F4 * F4)
    return 20.0 * log10(num / den) + A1000_DB
}

/**
 * Digital A-weighting filter via bilinear transform (no prewarping), three biquads in Double.
 * Section order: w4 double pole (zeros at z=-1, carries the gain), w2/w3 pole pair, w1 double pole.
 */
fun designAWeighting(fs: Int): SosCascade {
    val k2 = 2.0 * fs
    val w1 = 2 * PI * F1
    val w2 = 2 * PI * F2
    val w3 = 2 * PI * F3
    val w4 = 2 * PI * F4
    val k = w4 * w4 * 10.0.pow(A1000_DB / 20.0)

    // Analog poles are -w; bilinear: z = (2fs - w) / (2fs + w), factor gain 1/(2fs + w).
    fun zp(w: Double) = (k2 - w) / (k2 + w)
    val gain = k * k2.pow(4) / ((k2 + w1).pow(2) * (k2 + w4).pow(2) * (k2 + w2) * (k2 + w3))

    val p4 = zp(w4)
    val p2 = zp(w2)
    val p3 = zp(w3)
    val p1 = zp(w1)

    return SosCascade(
        Biquad(gain, 2 * gain, gain, 1.0, -2 * p4, p4 * p4),
        Biquad(1.0, -2.0, 1.0, 1.0, -(p2 + p3), p2 * p3),
        Biquad(1.0, -2.0, 1.0, 1.0, -2 * p1, p1 * p1),
    )
}
