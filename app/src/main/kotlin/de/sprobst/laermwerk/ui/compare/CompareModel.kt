package de.sprobst.laermwerk.ui.compare

import de.sprobst.laermwerk.data.Measurement
import de.sprobst.laermwerk.data.MeasurementPurpose
import de.sprobst.laermwerk.data.MeasurementStatus
import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.data.Place
import de.sprobst.laermwerk.dsp.analysis.Audibility
import de.sprobst.laermwerk.dsp.analysis.Correction
import de.sprobst.laermwerk.dsp.analysis.Validity
import de.sprobst.laermwerk.dsp.analysis.ValidityFlag
import de.sprobst.laermwerk.dsp.analysis.audibility
import de.sprobst.laermwerk.dsp.analysis.backgroundCorrection
import de.sprobst.laermwerk.dsp.analysis.energeticMean
import de.sprobst.laermwerk.dsp.analysis.isRobust
import de.sprobst.laermwerk.dsp.analysis.stdDev
import kotlin.math.abs

/** One group (place x level) of the comparison table. */
data class CompareRow(
    val placeId: Long,
    val placeName: String,
    val level: NoiseLevel,
    /** Energetic mean in dB(A) (calibrated) or dB(A) relative. */
    val mean: Double,
    val stdDev: Double,
    val n: Int,
    /** True if any member is NEAR_FLOOR: [mean] is then only an upper bound. */
    val upperBound: Boolean,
    val calibrated: Boolean,
    val background: Background?,
    /** Background used for ΔL; null for the "Aus" rows and when there is no background. */
    val comparison: Comparison?,
) {
    /** "n<3" hint: spread is shown but based on too few repetitions. */
    val fewRepetitions: Boolean get() = n < 3
}

/** Background group ("Aus" at the same place) belonging to a row. */
data class Background(val mean: Double, val stdDev: Double, val n: Int, val upperBound: Boolean, val stale: Boolean)

/** Whether a value is exact or only a bound (NEAR_FLOOR members make the total an upper bound). */
enum class Bound { EXACT, AT_MOST, AT_LEAST }

/** Result of the background comparison of a row (plan 2.4.7). */
data class Comparison(
    val deltaL: Double,
    val bound: Bound,
    val correction: Correction,
    val audibility: Audibility,
    /** True only if the difference exceeds the spread (|ΔL| >= 2·sqrt(s1²/n1 + s2²/n2)). */
    val robust: Boolean,
)

/** Pure comparison logic (no Android dependencies, unit-testable). */
object CompareModel {
    /** Background measurements further away in time than this count as stale (plan C1). */
    const val BACKGROUND_MAX_AGE_MS = 60L * 60 * 1000

    /**
     * Only SAVED, not rejected measurements without HA_LEVEL_CHANGED take part (T19). Spot, floor and calibration
     * measurements never do (K2): their position or purpose is not comparable.
     */
    fun isEligible(m: Measurement): Boolean =
        m.status == MeasurementStatus.SAVED &&
            m.purpose == MeasurementPurpose.NORMAL &&
            !Validity.isRejected(m.flags) &&
            !Validity.has(m.flags, ValidityFlag.HA_LEVEL_CHANGED) &&
            level(m).isFinite()

    private fun level(m: Measurement): Double = m.laeqDbfs + (m.calibrationOffsetDb ?: 0.0)

    private fun isUpperBound(m: Measurement): Boolean = Validity.has(m.flags, ValidityFlag.NEAR_FLOOR)

    private class Stats(val mean: Double, val s: Double, val n: Int, val upper: Boolean, val calibrated: Boolean) {
        constructor(ms: List<Measurement>) : this(
            mean = energeticMean(ms.map(::level)),
            s = stdDev(ms.map(::level)),
            n = ms.size,
            upper = ms.any(::isUpperBound),
            calibrated = ms.all { it.calibrationOffsetDb != null },
        )
    }

    /** Builds rows ordered by place sort order, then level (Aus first). */
    fun rows(measurements: List<Measurement>, places: List<Place>): List<CompareRow> {
        val eligible = measurements.filter(::isEligible)
        val orderedPlaces = places.sortedWith(compareBy({ it.sortOrder }, { it.id }))
        val rows = mutableListOf<CompareRow>()
        for (place in orderedPlaces) {
            val atPlace = eligible.filter { it.placeId == place.id }
            for (level in NoiseLevel.entries) {
                // Calibrated (dB(A)) and uncalibrated (relative dBFS) values must never be averaged
                // or subtracted together (R2 L7): one row per calibration status, uncalibrated first.
                val atLevel = atPlace.filter { it.levelChosen == level }
                for (calibrated in listOf(false, true)) {
                    val group = atLevel.filter { (it.calibrationOffsetDb != null) == calibrated }
                    if (group.isEmpty()) continue
                    val offs = atPlace.filter {
                        it.levelChosen == NoiseLevel.OFF && (it.calibrationOffsetDb != null) == calibrated
                    }
                    rows += buildRow(place, level, group, offs)
                }
            }
        }
        return rows
    }

    private fun buildRow(place: Place, level: NoiseLevel, group: List<Measurement>, offs: List<Measurement>): CompareRow {
        val stats = Stats(group)
        val background = if (level == NoiseLevel.OFF) null else backgroundFor(group, offs)
        return CompareRow(
            placeId = place.id,
            placeName = place.name,
            level = level,
            mean = stats.mean,
            stdDev = stats.s,
            n = stats.n,
            upperBound = stats.upper,
            calibrated = stats.calibrated,
            background = background?.first,
            comparison = background?.let { compare(stats, it.second) },
        )
    }

    /**
     * Background for a group: all "Aus" measurements within 60 min of any group member; if none is that close,
     * the temporally nearest "Aus" measurement, marked stale. Null without any "Aus" at the place.
     */
    private fun backgroundFor(group: List<Measurement>, offs: List<Measurement>): Pair<Background, Stats>? {
        if (offs.isEmpty()) return null
        fun distance(off: Measurement) = group.minOf { abs(it.startedAt - off.startedAt) }
        val near = offs.filter { distance(it) <= BACKGROUND_MAX_AGE_MS }
        val chosen = near.ifEmpty { listOf(offs.minBy(::distance)) }
        val stats = Stats(chosen)
        return Background(stats.mean, stats.s, stats.n, stats.upper, stale = near.isEmpty()) to stats
    }

    private fun compare(total: Stats, bg: Stats): Comparison {
        val delta = total.mean - bg.mean
        return Comparison(
            deltaL = delta,
            bound = when {
                total.upper -> Bound.AT_MOST
                bg.upper -> Bound.AT_LEAST
                else -> Bound.EXACT
            },
            correction = backgroundCorrection(total.mean, bg.mean),
            audibility = audibility(delta),
            robust = !total.upper && !bg.upper &&
                isRobust(total.mean, total.s, total.n, bg.mean, bg.s, bg.n),
        )
    }

    /** Shortest bar (fraction of the full width) so that even the lowest group stays visible. */
    const val MIN_BAR_FRACTION = 0.15f

    /**
     * Bar lengths (0..1) for the group means, normalised to the shown min..max range, so negative
     * relative dBFS values (no calibration) still differ visibly. The lowest bar gets
     * [MIN_BAR_FRACTION], the highest 1.0; identical values give equal full-length bars.
     */
    fun barFractions(means: List<Double>): List<Float> {
        if (means.isEmpty()) return emptyList()
        val lo = means.min()
        val hi = means.max()
        if (hi - lo < 1e-9) return means.map { 1f }
        return means.map { MIN_BAR_FRACTION + (1f - MIN_BAR_FRACTION) * ((it - lo) / (hi - lo)).toFloat() }
    }

    /** Rows of one level across places (quick view "Stufe X: Orte im Vergleich"). */
    fun forLevel(rows: List<CompareRow>, level: NoiseLevel): List<CompareRow> = rows.filter { it.level == level }
}
