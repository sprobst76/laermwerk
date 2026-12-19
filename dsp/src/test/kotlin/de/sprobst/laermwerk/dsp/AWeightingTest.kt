package de.sprobst.laermwerk.dsp

import de.sprobst.laermwerk.dsp.filter.aWeightingDb
import de.sprobst.laermwerk.dsp.filter.designAWeighting
import de.sprobst.laermwerk.dsp.util.rmsDb
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.log10

class AWeightingTest {

    private val ref48 = arrayOf(
        doubleArrayOf(2.3430179229951345e-01, 4.6860358459902690e-01, 2.3430179229951345e-01, 1.0, -2.2455845805977914e-01, 1.2606625271546396e-02),
        doubleArrayOf(1.0, -2.0, 1.0, 1.0, -1.8938704947230707e+00, 8.9515976909466166e-01),
        doubleArrayOf(1.0, -2.0, 1.0, 1.0, -1.9946144559930215e+00, 9.9462170701408426e-01),
    )
    private val ref441 = arrayOf(
        doubleArrayOf(2.5574112520425774e-01, 5.1148225040851547e-01, 2.5574112520425774e-01, 1.0, -1.4053608242071078e-01, 4.9375976155402032e-03),
        doubleArrayOf(1.0, -2.0, 1.0, 1.0, -1.8849012174287920e+00, 8.8642147181616737e-01),
        doubleArrayOf(1.0, -2.0, 1.0, 1.0, -1.9941388812663283e+00, 9.9414746944453092e-01),
    )

    private fun rel(a: Double, b: Double) = abs(a - b) / abs(b)

    private fun checkCoeffs(fs: Int, ref: Array<DoubleArray>) {
        val c = designAWeighting(fs)
        for (i in ref.indices) {
            val s = c.sections[i]
            val r = ref[i]
            val got = doubleArrayOf(s.b0, s.b1, s.b2, 1.0, s.a1, s.a2)
            for (j in r.indices) {
                assertTrue(rel(got[j], r[j]) < 1e-9, "fs=$fs section $i coef $j: ${got[j]} vs ${r[j]}")
            }
        }
    }

    @Test fun coefficients48k() = checkCoeffs(48000, ref48)

    @Test fun coefficients44k() = checkCoeffs(44100, ref441)

    @Test fun frequencyResponseWithinLimits() {
        for (fs in intArrayOf(48000, 44100)) {
            val c = designAWeighting(fs)
            val limits = mapOf(
                31.5 to 0.05, 63.0 to 0.05, 100.0 to 0.05, 1000.0 to 0.05, 4000.0 to 0.05,
                6300.0 to 0.3, 8000.0 to if (fs == 48000) 0.6 else 0.7,
            )
            for ((f, lim) in limits) {
                val db = 20 * log10(c.magnitude(f, fs.toDouble()))
                val err = abs(db - aWeightingDb(f))
                assertTrue(err <= lim, "fs=$fs f=$f err=$err > $lim")
            }
        }
    }

    @Test fun analyticReferenceValues() {
        assertEquals(0.0, aWeightingDb(1000.0), 0.01)
        assertEquals(-19.14, aWeightingDb(100.0), 0.02)
        assertEquals(-44.70, aWeightingDb(25.118864315095802), 0.02)
        assertEquals(-39.44, aWeightingDb(31.622776601683793), 0.02)
    }

    @Test fun sine1kHzUnchanged() {
        val fs = 48000
        val c = designAWeighting(fs)
        val x = TestSignals.sine(1000.0, fs.toDouble(), fs * 2, 0.1)
        val y = c.process(x)
        val from = fs / 2
        assertEquals(rmsDb(x, from, x.size), rmsDb(y, from, y.size), 0.02)
    }
}
