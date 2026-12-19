package de.sprobst.laermwerk.dsp.util

import kotlin.math.log10
import kotlin.math.pow

/** Level helpers. Levels are dBFS(RMS) for signals normalised to +-1.0. */
fun powerToDb(power: Double): Double = 10.0 * log10(power)

fun dbToPower(db: Double): Double = 10.0.pow(db / 10.0)

/** RMS level in dB of [x] over [from, to). Returns -Infinity for all-zero input. */
fun rmsDb(x: DoubleArray, from: Int = 0, to: Int = x.size): Double {
    require(to > from) { "empty range" }
    var sum = 0.0
    for (i in from until to) sum += x[i] * x[i]
    return powerToDb(sum / (to - from))
}
