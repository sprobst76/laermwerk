package de.sprobst.laermwerk.ui.measure

import de.sprobst.laermwerk.data.Measurement
import de.sprobst.laermwerk.data.MeasurementPurpose
import de.sprobst.laermwerk.data.MeasurementStatus
import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.dsp.analysis.Audibility
import de.sprobst.laermwerk.dsp.analysis.ValidityFlag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeltaModelTest {
    private val hour = 3_600_000L
    private var nextId = 1L

    private fun m(
        level: NoiseLevel,
        laeq: Double,
        placeId: Long = 1,
        atMs: Long = 0,
        flags: Int = 0,
        purpose: MeasurementPurpose = MeasurementPurpose.NORMAL,
        status: MeasurementStatus = MeasurementStatus.SAVED,
        calibrationOffsetDb: Double? = null,
    ): Measurement = TestMeasurements.measurement(
        flags = flags,
        status = status,
        laeqDbfs = laeq,
        placeId = placeId,
        calibrationOffsetDb = calibrationOffsetDb,
    ).copy(id = nextId++, levelChosen = level, startedAt = 1_800_000_000_000L + atMs, purpose = purpose)

    @Test
    fun differenceToOffUsesRawLevels() {
        val off = m(NoiseLevel.OFF, -60.0)
        val normal = m(NoiseLevel.NORMAL, -54.0, atMs = hour)
        val delta = DeltaModel.deltaToOff(normal, listOf(off, normal))
        assertNotNull(delta)
        assertEquals(6.0, delta!!.deltaDb, 1e-9)
        assertEquals(Audibility.CLEARLY, delta.audibility)
        assertEquals(1, delta.offCount)
        assertFalse(delta.atLeast)
    }

    @Test
    fun calibrationOffsetDoesNotChangeTheDifference() {
        val off = m(NoiseLevel.OFF, -60.0, calibrationOffsetDb = 90.0)
        val normal = m(NoiseLevel.NORMAL, -54.0, atMs = hour, calibrationOffsetDb = 95.0)
        assertEquals(6.0, DeltaModel.deltaToOff(normal, listOf(off, normal))!!.deltaDb, 1e-9)
    }

    @Test
    fun offItselfHasNoDifference() {
        val off = m(NoiseLevel.OFF, -60.0)
        assertNull(DeltaModel.deltaToOff(off, listOf(off)))
    }

    @Test
    fun noReferenceAtOtherPlaceOrTooOld() {
        val offOtherPlace = m(NoiseLevel.OFF, -60.0, placeId = 2)
        val offStale = m(NoiseLevel.OFF, -60.0, atMs = -25 * hour)
        val normal = m(NoiseLevel.NORMAL, -54.0)
        assertNull(DeltaModel.deltaToOff(normal, listOf(offOtherPlace, offStale, normal)))
    }

    @Test
    fun ignoresDraftsRejectedAndNonNormalReferences() {
        val normal = m(NoiseLevel.NORMAL, -54.0, atMs = hour)
        val refs = listOf(
            m(NoiseLevel.OFF, -70.0, status = MeasurementStatus.DRAFT),
            m(NoiseLevel.OFF, -70.0, flags = TestMeasurements.flags(ValidityFlag.CLIPPED)),
            m(NoiseLevel.OFF, -70.0, purpose = MeasurementPurpose.CALIBRATION),
        )
        assertNull(DeltaModel.deltaToOff(normal, refs + normal))
    }

    @Test
    fun usesEnergeticMeanOfTheThreeClosestOffs() {
        val offs = listOf(-60.0, -60.0, -60.0).mapIndexed { i, l -> m(NoiseLevel.OFF, l, atMs = i * 10 * 60_000L) } +
            m(NoiseLevel.OFF, -30.0, atMs = 20 * hour)
        val normal = m(NoiseLevel.NORMAL, -50.0, atMs = hour)
        val delta = DeltaModel.deltaToOff(normal, offs + normal)!!
        assertEquals(3, delta.offCount)
        assertEquals(10.0, delta.deltaDb, 1e-9)
        assertEquals(Audibility.DOMINANT, delta.audibility)
    }

    @Test
    fun offAtTheDeviceFloorMakesItALowerBound() {
        val off = m(NoiseLevel.OFF, -60.0, flags = TestMeasurements.flags(ValidityFlag.NEAR_FLOOR))
        val normal = m(NoiseLevel.NORMAL, -54.0, atMs = hour)
        assertTrue(DeltaModel.deltaToOff(normal, listOf(off, normal))!!.atLeast)
    }

    /** The result screen shows a fresh DRAFT: it still gets its difference to a SAVED "Aus". */
    @Test
    fun aDraftMeasurementGetsADifferenceButADraftReferenceDoesNotCount() {
        val off = m(NoiseLevel.OFF, -60.0)
        val draftOff = m(NoiseLevel.OFF, -70.0, status = MeasurementStatus.DRAFT)
        val draftNormal = m(NoiseLevel.NORMAL, -54.0, atMs = hour, status = MeasurementStatus.DRAFT)
        val delta = DeltaModel.deltaToOff(draftNormal, listOf(off, draftOff, draftNormal))
        assertEquals(6.0, delta!!.deltaDb, 1e-9)
        assertEquals(1, delta.offCount)
    }
}
