package de.sprobst.laermwerk.dsp.spectrum

import kotlin.math.pow

/**
 * Base-10 one-third-octave bands (IEC 61260-1), band index n = -16..10 relative to 1 kHz.
 * Exact mid-band frequency fm = 1000 * 10^(n/10), edges fm * 10^(+-1/20).
 * Array index i corresponds to n = N_MIN + i.
 */
object ThirdOctaveBands {
    const val N_MIN = -16
    const val N_MAX = 10
    const val COUNT = N_MAX - N_MIN + 1

    /** Exact mid-band frequencies in Hz. */
    val centerHz: DoubleArray = DoubleArray(COUNT) { 1000.0 * 10.0.pow((N_MIN + it) / 10.0) }

    /** Lower band-edge frequencies in Hz. */
    val lowerHz: DoubleArray = DoubleArray(COUNT) { centerHz[it] * 10.0.pow(-1.0 / 20.0) }

    /** Upper band-edge frequencies in Hz. */
    val upperHz: DoubleArray = DoubleArray(COUNT) { centerHz[it] * 10.0.pow(1.0 / 20.0) }

    /** Nominal mid-band frequencies in Hz (for display/labels). */
    val nominalHz: DoubleArray = doubleArrayOf(
        25.0, 31.5, 40.0, 50.0, 63.0, 80.0, 100.0, 125.0, 160.0, 200.0, 250.0, 315.0, 400.0,
        500.0, 630.0, 800.0, 1000.0, 1250.0, 1600.0, 2000.0, 2500.0, 3150.0, 4000.0, 5000.0,
        6300.0, 8000.0, 10000.0,
    )

    /** Nominal labels. */
    val nominalNames: List<String> = listOf(
        "25", "31.5", "40", "50", "63", "80", "100", "125", "160", "200", "250", "315", "400",
        "500", "630", "800", "1k", "1.25k", "1.6k", "2k", "2.5k", "3.15k", "4k", "5k",
        "6.3k", "8k", "10k",
    )

    /**
     * A-weighting corrections in dB at the exact mid-band frequencies (2-decimal table, plan 2.4.5).
     * A-band level = Z-band level + correction.
     */
    val aCorrectionDb: DoubleArray = doubleArrayOf(
        -44.70, -39.44, -34.63, -30.23, -26.19, -22.50, -19.14, -16.10, -13.35, -10.87,
        -8.63, -6.61, -4.81, -3.23, -1.90, -0.82, 0.00, 0.59, 0.98, 1.20,
        1.27, 1.20, 0.97, 0.55, -0.12, -1.11, -2.49,
    )

    /** Array index for band number n. */
    fun indexOf(n: Int): Int {
        require(n in N_MIN..N_MAX) { "band number out of range: $n" }
        return n - N_MIN
    }

    /** Converts Z-band levels (dB, length [COUNT]) to A-weighted band levels. */
    fun toA(levelsZ: DoubleArray): DoubleArray {
        require(levelsZ.size == COUNT) { "expected $COUNT band levels" }
        return DoubleArray(COUNT) { levelsZ[it] + aCorrectionDb[it] }
    }
}
