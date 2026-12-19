package de.sprobst.laermwerk.dsp.analysis

import de.sprobst.laermwerk.dsp.util.dbToPower
import de.sprobst.laermwerk.dsp.util.powerToDb
import kotlin.math.abs
import kotlin.math.sqrt

/** Result of subtracting the background level from a total level (spec 2.4.7). */
sealed interface Correction {
    /** ΔL < 3 dB: device share cannot be determined. [upperBound] = L_tot − 3 dB. */
    data class NotDeterminable(val upperBound: Double) : Correction

    /** 3 dB ≤ ΔL ≤ 10 dB: device level after energetic subtraction. */
    data class Corrected(val lDev: Double) : Correction

    /** ΔL > 10 dB: background is negligible, device level ≈ total level. */
    data class Negligible(val lTot: Double) : Correction
}

/** Audibility of the device share ΔL (spec 2.4.7). [NOT_PERCEPTIBLE] for ΔL < 3 dB. */
enum class Audibility {
    NOT_PERCEPTIBLE,
    PERCEPTIBLE,
    CLEARLY,
    DOMINANT,
}

/** Energetic mean of levels in dB: L̄ = 10·lg((1/n)·Σ 10^(Li/10)). Requires at least one level. */
fun energeticMean(levels: List<Double>): Double {
    require(levels.isNotEmpty()) { "no levels" }
    val meanPower = levels.sumOf { dbToPower(it) } / levels.size
    return powerToDb(meanPower)
}

/**
 * Sample standard deviation (n − 1) of the levels in dB. Returns 0.0 for a single value;
 * callers must show n and warn for n < 3 (see spec 2.4.7).
 */
fun stdDev(levels: List<Double>): Double {
    require(levels.isNotEmpty()) { "no levels" }
    if (levels.size == 1) return 0.0
    val mean = levels.sum() / levels.size
    val sumSq = levels.sumOf { (it - mean) * (it - mean) }
    return sqrt(sumSq / (levels.size - 1))
}

/** Background subtraction: ΔL = L_tot − L_bg with the three regimes of spec 2.4.7. */
fun backgroundCorrection(lTot: Double, lBg: Double): Correction {
    val deltaL = lTot - lBg
    return when {
        deltaL < 3.0 -> Correction.NotDeterminable(lTot - 3.0)
        deltaL <= 10.0 -> Correction.Corrected(powerToDb(dbToPower(lTot) - dbToPower(lBg)))
        else -> Correction.Negligible(lTot)
    }
}

/** Audibility stage for ΔL: ≥ 3 "wahrnehmbar", ≥ 5 "deutlich", ≥ 10 "dominant". */
fun audibility(deltaL: Double): Audibility = when {
    deltaL >= 10.0 -> Audibility.DOMINANT
    deltaL >= 5.0 -> Audibility.CLEARLY
    deltaL >= 3.0 -> Audibility.PERCEPTIBLE
    else -> Audibility.NOT_PERCEPTIBLE
}

/**
 * Difference of two group means is "belastbar" only if |m1 − m2| ≥ 2·sqrt(s1²/n1 + s2²/n2) (≈ 95 %).
 * Requires n1, n2 ≥ 1. A group with n = 1 has no spread estimate ([stdDev] returns 0), so the result
 * is then always false; a zero difference is never robust.
 */
fun isRobust(m1: Double, s1: Double, n1: Int, m2: Double, s2: Double, n2: Int): Boolean {
    require(n1 >= 1 && n2 >= 1) { "n must be >= 1" }
    if (n1 < 2 || n2 < 2) return false
    val diff = abs(m1 - m2)
    if (!(diff > 0.0)) return false
    val threshold = 2.0 * sqrt(s1 * s1 / n1 + s2 * s2 / n2)
    return diff >= threshold
}
