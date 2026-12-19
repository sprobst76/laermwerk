package de.sprobst.laermwerk.dsp.level

import kotlin.math.floor

/**
 * Percentile [p] (0..100) of [values] with linear interpolation between order statistics
 * (position = p/100 * (n-1)). Input need not be sorted.
 */
fun percentile(values: DoubleArray, p: Double): Double {
    require(values.isNotEmpty()) { "empty input" }
    require(p in 0.0..100.0) { "p out of range" }
    val sorted = values.sortedArray()
    val pos = p / 100.0 * (sorted.size - 1)
    val lo = floor(pos).toInt()
    val hi = minOf(lo + 1, sorted.size - 1)
    val frac = pos - lo
    // Avoid NaN from -Inf - -Inf or 0 * Inf (LAF of digital silence is -Infinity).
    if (frac == 0.0 || sorted[lo] == sorted[hi]) return sorted[lo]
    if (sorted[lo].isInfinite() || sorted[hi].isInfinite()) return if (frac < 0.5) sorted[lo] else sorted[hi]
    return sorted[lo] + frac * (sorted[hi] - sorted[lo])
}

/** Statistical levels of a LAF series: Ln is the level exceeded n % of the time (= (100-n)-th percentile). */
class ExceedanceLevels(val l10: Double, val l90: Double, val l95: Double)

fun exceedanceLevels(lafDb: DoubleArray): ExceedanceLevels = ExceedanceLevels(
    l10 = percentile(lafDb, 90.0),
    l90 = percentile(lafDb, 10.0),
    l95 = percentile(lafDb, 5.0),
)
