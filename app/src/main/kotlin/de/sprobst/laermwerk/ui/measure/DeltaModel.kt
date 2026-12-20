package de.sprobst.laermwerk.ui.measure

import de.sprobst.laermwerk.data.Measurement
import de.sprobst.laermwerk.data.MeasurementPurpose
import de.sprobst.laermwerk.data.MeasurementStatus
import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.dsp.analysis.Audibility
import de.sprobst.laermwerk.dsp.analysis.Validity
import de.sprobst.laermwerk.dsp.analysis.ValidityFlag
import de.sprobst.laermwerk.dsp.analysis.audibility
import de.sprobst.laermwerk.dsp.analysis.energeticMean
import kotlin.math.abs

/** The headline of a measurement: how far it is above "Aus" at the same place (APP-CONCEPT 2.3). */
data class Delta(
    /** Raw level difference in dB (no calibration offset involved, D1 A). */
    val deltaDb: Double,
    /** Audibility rule of thumb for [deltaDb] (not a statement about a person's hearing). */
    val audibility: Audibility,
    /** Number of "Aus" measurements the reference is made of. */
    val offCount: Int,
    /** True if an "Aus" measurement sits at the device floor: the real difference is at least this large. */
    val atLeast: Boolean,
)

/** Pure logic (no Android dependencies, unit-testable): difference to "Aus" at the same place. */
object DeltaModel {
    /** An "Aus" reference older than this (relative to the measurement) is not used. */
    const val OFF_MAX_AGE_MS: Long = 24L * 60 * 60 * 1000

    /** At most this many "Aus" measurements (the closest in time) form the reference. */
    const val OFF_MAX_COUNT: Int = 3

    /** Value-level checks shared by the measurement and its references. */
    private fun valid(m: Measurement): Boolean =
        m.purpose == MeasurementPurpose.NORMAL &&
            !Validity.isRejected(m.flags) &&
            !Validity.has(m.flags, ValidityFlag.HA_LEVEL_CHANGED) &&
            m.laeqDbfs.isFinite()

    /** References must be confirmed (SAVED); the measurement itself may still be a DRAFT on the result screen. */
    private fun usableReference(m: Measurement): Boolean = m.status == MeasurementStatus.SAVED && valid(m)

    /**
     * Difference of [m] to the "Aus" measurements of [all] at the same place, or null if [m] itself is "Aus",
     * is unusable, or no fitting reference exists. Uses the raw dBFS values: the difference does not depend
     * on a calibration offset (D1 A).
     */
    fun deltaToOff(m: Measurement, all: List<Measurement>): Delta? {
        if (!valid(m) || m.levelChosen == NoiseLevel.OFF) return null
        val offs = all
            .filter { it.id != m.id && it.placeId == m.placeId && it.levelChosen == NoiseLevel.OFF && usableReference(it) }
            .filter { abs(it.startedAt - m.startedAt) <= OFF_MAX_AGE_MS }
            .sortedBy { abs(it.startedAt - m.startedAt) }
            .take(OFF_MAX_COUNT)
        if (offs.isEmpty()) return null
        val delta = m.laeqDbfs - energeticMean(offs.map { it.laeqDbfs })
        return Delta(
            deltaDb = delta,
            audibility = audibility(delta),
            offCount = offs.size,
            atLeast = offs.any { Validity.has(it.flags, ValidityFlag.NEAR_FLOOR) },
        )
    }
}
