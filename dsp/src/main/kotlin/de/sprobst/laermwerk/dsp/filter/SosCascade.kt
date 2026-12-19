package de.sprobst.laermwerk.dsp.filter

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Cascade of biquad sections. */
class SosCascade(val sections: List<Biquad>) {

    constructor(vararg sections: Biquad) : this(sections.toList())

    fun process(x: Double): Double {
        var y = x
        for (s in sections) y = s.process(y)
        return y
    }

    fun process(input: DoubleArray): DoubleArray {
        val out = DoubleArray(input.size)
        for (i in input.indices) out[i] = process(input[i])
        return out
    }

    fun reset() = sections.forEach { it.reset() }

    /** Magnitude response |H(e^{jw})| at frequency [f] for sample rate [fs]. */
    fun magnitude(f: Double, fs: Double): Double {
        val w = 2.0 * PI * f / fs
        val c1 = cos(w); val s1 = sin(w)
        val c2 = cos(2 * w); val s2 = sin(2 * w)
        var mag = 1.0
        for (s in sections) {
            val nr = s.b0 + s.b1 * c1 + s.b2 * c2
            val ni = -(s.b1 * s1 + s.b2 * s2)
            val dr = 1.0 + s.a1 * c1 + s.a2 * c2
            val di = -(s.a1 * s1 + s.a2 * s2)
            mag *= hypot(nr, ni) / hypot(dr, di)
        }
        return mag
    }

    companion object {
        fun fromSos(rows: List<DoubleArray>): SosCascade = SosCascade(rows.map { Biquad.fromSos(it) })
    }
}
