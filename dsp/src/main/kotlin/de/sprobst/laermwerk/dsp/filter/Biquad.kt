package de.sprobst.laermwerk.dsp.filter

/**
 * Second-order section, transposed direct form II, Double precision.
 * Coefficients are normalised by a0 on construction.
 */
class Biquad(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double) {
    val b0 = b0 / a0
    val b1 = b1 / a0
    val b2 = b2 / a0
    val a1 = a1 / a0
    val a2 = a2 / a0

    private var z1 = 0.0
    private var z2 = 0.0

    fun process(x: Double): Double {
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y
    }

    fun process(input: DoubleArray, output: DoubleArray = DoubleArray(input.size)): DoubleArray {
        for (i in input.indices) output[i] = process(input[i])
        return output
    }

    fun reset() {
        z1 = 0.0
        z2 = 0.0
    }

    /** Copy with the same coefficients and fresh state. */
    fun copyFresh(): Biquad = Biquad(b0, b1, b2, 1.0, a1, a2)

    companion object {
        /** Build from an SOS row `[b0,b1,b2,a0,a1,a2]`. */
        fun fromSos(row: DoubleArray): Biquad {
            require(row.size == 6) { "SOS row needs 6 entries" }
            return Biquad(row[0], row[1], row[2], row[3], row[4], row[5])
        }
    }
}
