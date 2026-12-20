package de.sprobst.laermwerk.service

import de.sprobst.laermwerk.data.MeasurementStatus
import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.dsp.analysis.Validity
import de.sprobst.laermwerk.dsp.analysis.ValidityFlag
import de.sprobst.laermwerk.ui.measure.TestMeasurements
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeriesPlanTest {
    private fun run(step: Int, status: MeasurementStatus = MeasurementStatus.SAVED, flags: Int = 0) =
        TestMeasurements.measurement(status = status, flags = flags).copy(seriesId = 1, seriesStep = step)

    @Test
    fun standardPlanIsOffReducedNormalPartyOffThreeTimesSixtySeconds() {
        val plan = SeriesPlan.standard()
        assertEquals(
            listOf(NoiseLevel.OFF, NoiseLevel.REDUCED, NoiseLevel.NORMAL, NoiseLevel.PARTY, NoiseLevel.OFF),
            plan.steps.map { it.level },
        )
        assertEquals(15, plan.runs.size)
        assertEquals(15 * 60, plan.totalDurationS)
        assertEquals((0..14).toList(), plan.runs.map { it.index })
        assertEquals(listOf(1, 2, 3, 1), plan.runs.take(4).map { it.repeatNo })
    }

    @Test
    fun reversedPlanRunsPartyBeforeReduced() {
        val levels = SeriesPlan.standard(reversed = true).steps.map { it.level }
        assertEquals(
            listOf(NoiseLevel.OFF, NoiseLevel.PARTY, NoiseLevel.NORMAL, NoiseLevel.REDUCED, NoiseLevel.OFF),
            levels,
        )
    }

    @Test
    fun planSurvivesJsonRoundTrip() {
        val plan = SeriesPlan.standard(repeats = 2, durationS = 45)
        assertEquals(plan, SeriesPlan.fromJson(plan.toJson()))
    }

    @Test
    fun progressStartsAtFirstRunAndNeedsALevelChange() {
        val p = SeriesProgress.of(SeriesPlan.standard(), emptyList())
        assertEquals(0, p.next?.index)
        assertEquals(0, p.completed)
        assertTrue(p.needsLevelChange)
        assertEquals(3, p.remainingAtCurrentLevel)
        assertFalse(p.isComplete)
    }

    @Test
    fun savedRunsAdvanceTheSeriesAndKeepTheLevelUntilRepeatsAreDone() {
        val p = SeriesProgress.of(SeriesPlan.standard(), listOf(run(0), run(1)))
        assertEquals(2, p.next?.index)
        assertEquals(NoiseLevel.OFF, p.next?.level)
        assertFalse(p.needsLevelChange)
        assertEquals(1, p.remainingAtCurrentLevel)

        val q = SeriesProgress.of(SeriesPlan.standard(), listOf(run(0), run(1), run(2)))
        assertEquals(NoiseLevel.REDUCED, q.next?.level)
        assertTrue(q.needsLevelChange)
    }

    @Test
    fun draftsAndRejectedRunsAreRepeated() {
        val rejectedFlags = ValidityFlag.CLIPPED.mask
        // Guard: the flag used must actually be a rejecting one, otherwise this test proves nothing.
        assertTrue(Validity.isRejected(rejectedFlags))
        val p = SeriesProgress.of(
            SeriesPlan.standard(),
            listOf(run(0), run(1, status = MeasurementStatus.DRAFT), run(2, flags = rejectedFlags)),
        )
        assertEquals(1, p.next?.index)
        assertEquals(1, p.completed)
    }

    @Test
    fun completeSeriesHasNoNextRun() {
        val plan = SeriesPlan.standard()
        val p = SeriesProgress.of(plan, plan.runs.map { run(it.index) })
        assertTrue(p.isComplete)
        assertNull(p.next)
        assertFalse(p.needsLevelChange)
        assertEquals(0, p.remainingAtCurrentLevel)
    }
}
