package de.sprobst.laermwerk.dsp.level

import kotlin.math.exp

/**
 * Exponential "Fast" time weighting on the squared A-weighted signal:
 * `y[n] = y[n-1] + alpha * (xA[n]^2 - y[n-1])`, `alpha = 1 - exp(-1 / (fs * tau))`, tau = 0.125 s.
 */
class FastDetector(fs: Double, tau: Double = TAU_FAST) {

    private val alpha = 1.0 - exp(-1.0 / (fs * tau))

    /** Current smoothed mean-square value. */
    var power: Double = 0.0
        private set

    fun process(xA: Double): Double {
        power += alpha * (xA * xA - power)
        return power
    }

    fun reset() {
        power = 0.0
    }

    companion object {
        const val TAU_FAST = 0.125
    }
}
