package de.sprobst.laermwerk.service

import de.sprobst.laermwerk.data.AppSettings
import de.sprobst.laermwerk.data.HaStatus
import de.sprobst.laermwerk.data.MeasurementPurpose
import de.sprobst.laermwerk.data.NoiseLevel
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What the user asked for when tapping "Messung starten" (plan 2.6). */
@Serializable
data class MeasurementRequest(
    val placeId: Long,
    val level: NoiseLevel,
    val durationS: Int = AppSettings.DEFAULT_DURATION_S,
    val countdownS: Int = AppSettings.DEFAULT_COUNTDOWN_S,
    val positionNote: String? = null,
    val note: String? = null,
    val purpose: MeasurementPurpose = MeasurementPurpose.NORMAL,
    /** K2: set when this run belongs to a guided series ([seriesStep] = index in the plan). */
    val seriesId: Long? = null,
    val seriesStep: Int? = null,
) {
    /** Clamps duration/countdown to the allowed ranges (plan C4). */
    fun normalized(): MeasurementRequest = copy(
        durationS = durationS.coerceIn(AppSettings.DURATION_RANGE_S),
        countdownS = countdownS.coerceIn(AppSettings.COUNTDOWN_RANGE_S),
    )

    fun toJson(): String = JSON.encodeToString(serializer(), this)

    companion object {
        private val JSON = Json { ignoreUnknownKeys = true }
        fun fromJson(json: String): MeasurementRequest = JSON.decodeFromString(serializer(), json)
    }
}

/** Why a measurement ended without a stored result. */
enum class FailureReason { SILENCED, OVERRUN, CAPTURE_ERROR, ABORTED }

/** Single source of truth for the measurement flow (plan 2.6); exposed by [MeasurementController.state]. */
sealed interface MeasurementState {
    /** True while the foreground service must stay alive (countdown, recording, finishing). */
    val isActive: Boolean get() = false

    data object Idle : MeasurementState

    data class Countdown(val secondsLeft: Int, val totalSeconds: Int) : MeasurementState {
        override val isActive: Boolean get() = true
    }

    /**
     * @param elapsedS seconds of the effective measurement window (the 1 s warm-up is not counted).
     * @param liveLafDbfs current Fast A level in raw dBFS (-Infinity before data); add
     *   [calibrationOffsetDb] for dB(A), otherwise display as "dB(A) relativ".
     */
    data class Running(
        val elapsedS: Double,
        val durationS: Int,
        val liveLafDbfs: Double,
        val calibrationOffsetDb: Double?,
    ) : MeasurementState {
        override val isActive: Boolean get() = true
    }

    /** Capture stopped; analysis, Home Assistant end state and the DRAFT insert are running. */
    data object Finishing : MeasurementState {
        override val isActive: Boolean get() = true
    }

    /** A DRAFT row with [measurementId] exists in Room; load it from there (survives process death). */
    data class Finished(val measurementId: Long) : MeasurementState

    data class Failed(val reason: FailureReason, val detail: String? = null) : MeasurementState
}

/** Home Assistant values read at the start/end of a measurement. */
data class HaSnapshot(
    val status: HaStatus,
    val level: String? = null,
    val relVent: Double? = null,
    val bypass: Boolean? = null,
    /** Epoch millis of the level entity's `last_changed`. */
    val levelLastChanged: Long? = null,
) {
    companion object {
        val DISABLED = HaSnapshot(HaStatus.DISABLED)
    }
}

/** Reads the ventilation state from Home Assistant; T22 provides the real implementation. */
fun interface HaStateSource {
    /** Must not throw for network problems; report them via [HaSnapshot.status]. */
    suspend fun read(): HaSnapshot
}

/** Used until Home Assistant is wired in (T22). */
object NoOpHaStateSource : HaStateSource {
    override suspend fun read(): HaSnapshot = HaSnapshot.DISABLED
}
