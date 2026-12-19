package de.sprobst.laermwerk.dsp.analysis

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class ComparisonTest {

    @Test
    fun energeticMeanOfTwoLevels() {
        // (10^3 + 10^4) / 2 = 5500 -> 37.40 dB
        assertEquals(37.40, energeticMean(listOf(30.0, 40.0)), 0.01)
    }

    @Test
    fun energeticMeanOfSingleLevelIsIdentity() {
        assertEquals(42.5, energeticMean(listOf(42.5)), 1e-9)
    }

    @Test
    fun energeticMeanOfEqualLevelsIsThatLevel() {
        assertEquals(33.0, energeticMean(listOf(33.0, 33.0, 33.0)), 1e-9)
    }

    @Test
    fun energeticMeanRejectsEmpty() {
        assertThrows<IllegalArgumentException> { energeticMean(emptyList()) }
    }

    @Test
    fun stdDevIsSampleStdDev() {
        // mean 5, squared deviations 9+1+1+9 = 20, / (4-1) -> sqrt(6.667)
        assertEquals(Math.sqrt(20.0 / 3.0), stdDev(listOf(2.0, 4.0, 6.0, 8.0)), 1e-9)
    }

    @Test
    fun stdDevOfSingleValueIsZero() {
        assertEquals(0.0, stdDev(listOf(40.0)), 0.0)
    }

    @Test
    fun backgroundNotDeterminableBelow3dB() {
        val c = backgroundCorrection(35.0, 33.0) // ΔL = 2
        assertTrue(c is Correction.NotDeterminable)
        assertEquals(32.0, (c as Correction.NotDeterminable).upperBound, 1e-9)
    }

    @Test
    fun backgroundCorrectedBetween3And10dB() {
        val c = backgroundCorrection(40.0, 35.0) // ΔL = 5
        assertTrue(c is Correction.Corrected)
        // 10·lg(10^4 − 10^3.5) = 38.35
        assertEquals(38.35, (c as Correction.Corrected).lDev, 0.01)
    }

    @Test
    fun backgroundNegligibleAbove10dB() {
        val c = backgroundCorrection(50.0, 35.0) // ΔL = 15
        assertEquals(Correction.Negligible(50.0), c)
    }

    @Test
    fun backgroundBoundaryAt3dBIsCorrected() {
        assertTrue(backgroundCorrection(38.0, 35.0) is Correction.Corrected) // ΔL = 3
    }

    @Test
    fun backgroundBoundaryAt10dBIsCorrected() {
        assertTrue(backgroundCorrection(45.0, 35.0) is Correction.Corrected) // ΔL = 10
    }

    @Test
    fun audibilityBoundaries() {
        assertEquals(Audibility.NOT_PERCEPTIBLE, audibility(2.99))
        assertEquals(Audibility.PERCEPTIBLE, audibility(3.0))
        assertEquals(Audibility.PERCEPTIBLE, audibility(4.99))
        assertEquals(Audibility.CLEARLY, audibility(5.0))
        assertEquals(Audibility.CLEARLY, audibility(9.99))
        assertEquals(Audibility.DOMINANT, audibility(10.0))
    }

    @Test
    fun robustWhenDifferenceExceedsThreshold() {
        // threshold = 2·sqrt(2²/10 + 2²/10) = 2·sqrt(0.8) ≈ 1.79
        assertTrue(isRobust(40.0, 2.0, 10, 37.0, 2.0, 10))
        assertFalse(isRobust(40.0, 2.0, 10, 39.0, 2.0, 10))
    }

    @Test
    fun zeroStdDevMakesAnyDifferenceRobust() {
        assertTrue(isRobust(40.0, 0.0, 3, 39.9, 0.0, 3))
        // equal means are never a robust difference, even with s = 0
        assertFalse(isRobust(40.0, 0.0, 3, 40.0, 0.0, 3))
    }

    @Test
    fun singleMeasurementGroupIsNeverRobust() {
        // n = 1 has no spread estimate (stdDev = 0); must not count as "belastbar"
        assertFalse(isRobust(50.0, stdDev(listOf(50.0)), 1, 40.0, stdDev(listOf(40.0)), 1))
        assertFalse(isRobust(50.0, 0.0, 1, 40.0, 1.0, 5))
    }

    @Test
    fun zeroDifferenceWithStdDevIsNotRobust() {
        assertFalse(isRobust(40.0, 2.0, 5, 40.0, 2.0, 5))
    }

    @Test
    fun isRobustRejectsZeroCount() {
        assertThrows<IllegalArgumentException> { isRobust(40.0, 1.0, 0, 40.0, 1.0, 5) }
    }
}
