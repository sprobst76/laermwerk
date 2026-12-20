package de.sprobst.laermwerk.service

import de.sprobst.laermwerk.data.Measurement
import de.sprobst.laermwerk.data.MeasurementStatus
import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.dsp.analysis.Validity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One level of a series: [repeats] measurements of [durationS] seconds each (D1 B.2: 3 x 60 s). */
@Serializable
data class SeriesStep(val level: NoiseLevel, val repeats: Int = 3, val durationS: Int = 60)

/** One planned measurement; [index] is stored as `measurement.seriesStep`. */
data class PlannedRun(val index: Int, val level: NoiseLevel, val durationS: Int, val repeatNo: Int, val repeats: Int)

/**
 * Plan of a guided measurement series (K2). The plan lives as JSON in `series.planJson`; progress is derived from the
 * measurements carrying `seriesId` and `seriesStep`, so it survives process death without extra state.
 */
@Serializable
data class SeriesPlan(val steps: List<SeriesStep>) {
    val runs: List<PlannedRun> by lazy {
        var i = 0
        steps.flatMap { s ->
            (1..s.repeats).map { r -> PlannedRun(i++, s.level, s.durationS, r, s.repeats) }
        }
    }

    val totalDurationS: Int get() = steps.sumOf { it.repeats * it.durationS }

    fun toJson(): String = JSON.encodeToString(serializer(), this)

    companion object {
        private val JSON = Json { ignoreUnknownKeys = true }

        fun fromJson(json: String): SeriesPlan = JSON.decodeFromString(serializer(), json)

        private val FORWARD = listOf(NoiseLevel.OFF, NoiseLevel.REDUCED, NoiseLevel.NORMAL, NoiseLevel.PARTY, NoiseLevel.OFF)

        /** Off -> Reduced -> Normal -> Party -> Off; the second series of a report runs [reversed] on another day. */
        fun standard(reversed: Boolean = false, repeats: Int = 3, durationS: Int = 60): SeriesPlan {
            val order = if (reversed) {
                listOf(NoiseLevel.OFF, NoiseLevel.PARTY, NoiseLevel.NORMAL, NoiseLevel.REDUCED, NoiseLevel.OFF)
            } else {
                FORWARD
            }
            return SeriesPlan(order.map { SeriesStep(it, repeats, durationS) })
        }
    }
}

/** Where a series stands, derived from its plan and its stored measurements. */
data class SeriesProgress(val plan: SeriesPlan, val done: Set<Int>) {
    /** The first planned run without a usable saved measurement, or null when the series is complete. */
    val next: PlannedRun? get() = plan.runs.firstOrNull { it.index !in done }

    val completed: Int get() = plan.runs.count { it.index in done }
    val total: Int get() = plan.runs.size
    val isComplete: Boolean get() = next == null

    /** Runs left until the level changes (the user must operate the ventilation unit when this is 0 after a run). */
    val remainingAtCurrentLevel: Int
        get() {
            val n = next ?: return 0
            return n.repeats - n.repeatNo + 1
        }

    /** True when [next] is the first run of a level, i.e. the user has to set that level before starting. */
    val needsLevelChange: Boolean get() = next?.repeatNo == 1

    companion object {
        /**
         * Counts a run as done when a SAVED, non-rejected measurement with this `seriesStep` exists. A rejected one
         * stays "not done", so the run is repeated (D2: "eine abgelehnte wird wiederholt").
         */
        fun of(plan: SeriesPlan, measurements: List<Measurement>): SeriesProgress {
            val done = measurements
                .filter { it.status == MeasurementStatus.SAVED && !Validity.isRejected(it.flags) }
                .mapNotNull { it.seriesStep }
                .toSet()
            return SeriesProgress(plan, done)
        }
    }
}
