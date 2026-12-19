package de.sprobst.laermwerk.ui.compare

import de.sprobst.laermwerk.data.Measurement
import de.sprobst.laermwerk.data.MeasurementStatus
import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.data.Place
import de.sprobst.laermwerk.dsp.analysis.Audibility
import de.sprobst.laermwerk.dsp.analysis.ValidityFlag
import de.sprobst.laermwerk.ui.measure.TestMeasurements
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompareModelTest {
    private val places = listOf(Place(1, "Gerät", 0, true), Place(2, "Schlafzimmer", 1, true))
    private val minute = 60_000L

    private fun m(
        level: NoiseLevel,
        laeq: Double,
        placeId: Long = 1,
        atMin: Long = 0,
        flags: Int = 0,
        status: MeasurementStatus = MeasurementStatus.SAVED,
    ): Measurement = TestMeasurements.measurement(
        flags = flags,
        status = status,
        laeqDbfs = laeq,
        placeId = placeId,
        calibrationOffsetDb = 0.0,
    ).copy(levelChosen = level, startedAt = 1_800_000_000_000L + atMin * minute)

    private fun row(rows: List<CompareRow>, place: Long, level: NoiseLevel) =
        rows.single { it.placeId == place && it.level == level }

    @Test
    fun excludesDraftsRejectedAndHaLevelChanged() {
        val rows = CompareModel.rows(
            listOf(
                m(NoiseLevel.NORMAL, -40.0),
                m(NoiseLevel.NORMAL, -10.0, status = MeasurementStatus.DRAFT),
                m(NoiseLevel.NORMAL, -10.0, flags = TestMeasurements.flags(ValidityFlag.CLIPPED)),
                m(NoiseLevel.NORMAL, -10.0, flags = TestMeasurements.flags(ValidityFlag.HA_LEVEL_CHANGED)),
            ),
            places,
        )
        assertEquals(1, rows.size)
        assertEquals(1, rows[0].n)
        assertEquals(-40.0, rows[0].mean, 1e-9)
    }

    @Test
    fun groupsByPlaceAndLevelWithEnergeticMean() {
        val rows = CompareModel.rows(
            listOf(
                m(NoiseLevel.NORMAL, -40.0), m(NoiseLevel.NORMAL, -40.0), m(NoiseLevel.NORMAL, -40.0),
                m(NoiseLevel.PARTY, -30.0, placeId = 2),
                m(NoiseLevel.OFF, -50.0),
            ),
            places,
        )
        assertEquals(listOf(NoiseLevel.OFF, NoiseLevel.NORMAL, NoiseLevel.PARTY), rows.map { it.level })
        val normal = row(rows, 1, NoiseLevel.NORMAL)
        assertEquals(3, normal.n)
        assertEquals(-40.0, normal.mean, 1e-9)
        assertEquals(0.0, normal.stdDev, 1e-9)
        assertFalse(normal.fewRepetitions)
        assertTrue(row(rows, 2, NoiseLevel.PARTY).fewRepetitions)
        assertEquals(1, CompareModel.forLevel(rows, NoiseLevel.PARTY).size)
    }

    @Test
    fun backgroundWithin60MinutesIsUsedAndFresh() {
        val rows = CompareModel.rows(
            listOf(
                m(NoiseLevel.OFF, -50.0, atMin = 0),
                m(NoiseLevel.OFF, -50.0, atMin = 20),
                m(NoiseLevel.NORMAL, -40.0, atMin = 10),
            ),
            places,
        )
        val normal = row(rows, 1, NoiseLevel.NORMAL)
        assertEquals(2, normal.background!!.n)
        assertFalse(normal.background!!.stale)
        assertEquals(10.0, normal.comparison!!.deltaL, 1e-9)
        assertEquals(Audibility.DOMINANT, normal.comparison!!.audibility)
    }

    @Test
    fun backgroundOlderThan60MinutesIsStaleAndNearestOne() {
        val rows = CompareModel.rows(
            listOf(
                m(NoiseLevel.OFF, -60.0, atMin = 0),
                m(NoiseLevel.OFF, -50.0, atMin = 180),
                m(NoiseLevel.NORMAL, -40.0, atMin = 100),
            ),
            places,
        )
        val bg = row(rows, 1, NoiseLevel.NORMAL).background!!
        assertTrue(bg.stale)
        assertEquals(1, bg.n)
        assertEquals(-50.0, bg.mean, 1e-9)
    }

    @Test
    fun calibratedAndUncalibratedAreNeverMixed() {
        val uncal = { level: NoiseLevel, laeq: Double ->
            m(level, laeq).copy(calibrationOffsetDb = null)
        }
        val rows = CompareModel.rows(
            listOf(
                uncal(NoiseLevel.OFF, -80.0), m(NoiseLevel.OFF, -50.0),
                uncal(NoiseLevel.NORMAL, -70.0), m(NoiseLevel.NORMAL, -40.0),
            ),
            places,
        )
        val normal = rows.filter { it.level == NoiseLevel.NORMAL }
        assertEquals(2, normal.size)
        val (rel, cal) = normal
        assertFalse(rel.calibrated)
        assertTrue(cal.calibrated)
        assertEquals(-70.0, rel.mean, 1e-9)
        assertEquals(-40.0, cal.mean, 1e-9)
        // each group is compared only with the background of its own calibration status
        assertEquals(10.0, rel.comparison!!.deltaL, 1e-9)
        assertEquals(10.0, cal.comparison!!.deltaL, 1e-9)
        assertEquals(-80.0, rel.background!!.mean, 1e-9)
        assertEquals(-50.0, cal.background!!.mean, 1e-9)
    }

    @Test
    fun backgroundFromOtherPlaceIsNotUsed() {
        val rows = CompareModel.rows(
            listOf(m(NoiseLevel.OFF, -50.0, placeId = 2), m(NoiseLevel.NORMAL, -40.0)),
            places,
        )
        val normal = row(rows, 1, NoiseLevel.NORMAL)
        assertNull(normal.background)
        assertNull(normal.comparison)
    }

    @Test
    fun nearFloorMakesUpperBoundAndNeverRobust() {
        val near = TestMeasurements.flags(ValidityFlag.NEAR_FLOOR)
        val rows = CompareModel.rows(
            listOf(
                m(NoiseLevel.OFF, -50.0, atMin = 0), m(NoiseLevel.OFF, -50.5, atMin = 1),
                m(NoiseLevel.NORMAL, -45.0, atMin = 5, flags = near),
                m(NoiseLevel.NORMAL, -45.5, atMin = 6, flags = near),
            ),
            places,
        )
        val normal = row(rows, 1, NoiseLevel.NORMAL)
        assertTrue(normal.upperBound)
        assertEquals(Bound.AT_MOST, normal.comparison!!.bound)
        assertFalse(normal.comparison!!.robust)
    }

    @Test
    fun robustOnlyWhenDifferenceExceedsSpread() {
        val rows = CompareModel.rows(
            listOf(
                m(NoiseLevel.OFF, -50.0), m(NoiseLevel.OFF, -50.2), m(NoiseLevel.OFF, -49.8),
                m(NoiseLevel.NORMAL, -40.0), m(NoiseLevel.NORMAL, -40.2), m(NoiseLevel.NORMAL, -39.8),
                m(NoiseLevel.REDUCED, -50.0), m(NoiseLevel.REDUCED, -45.0), m(NoiseLevel.REDUCED, -55.0),
            ),
            places,
        )
        assertTrue(row(rows, 1, NoiseLevel.NORMAL).comparison!!.robust)
        assertFalse(row(rows, 1, NoiseLevel.REDUCED).comparison!!.robust)
        assertNotNull(row(rows, 1, NoiseLevel.REDUCED).comparison)
    }

    @Test
    fun barFractionsStretchNegativeRelativeValuesWithMinimumLength() {
        val f = CompareModel.barFractions(listOf(-79.0, -78.8, -60.0))
        assertEquals(CompareModel.MIN_BAR_FRACTION, f[0], 1e-6f)
        assertEquals(1f, f[2], 1e-6f)
        assertTrue(f[0] < f[1] && f[1] < f[2])
        assertTrue("range is used, not just a tiny sliver", f[2] - f[0] > 0.8f)
    }

    @Test
    fun barFractionsEqualValuesAndEmpty() {
        assertEquals(listOf(1f, 1f), CompareModel.barFractions(listOf(-50.0, -50.0)))
        assertTrue(CompareModel.barFractions(emptyList()).isEmpty())
    }
}
