package de.sprobst.laermwerk.ui.calibration

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.sprobst.laermwerk.data.Calibration
import de.sprobst.laermwerk.data.CalibrationMethod
import de.sprobst.laermwerk.data.CalibrationRepository
import de.sprobst.laermwerk.data.Measurement
import de.sprobst.laermwerk.data.MeasurementRepository
import de.sprobst.laermwerk.data.PlaceRepository
import de.sprobst.laermwerk.data.SystemFloor
import de.sprobst.laermwerk.data.SystemFloorRepository
import de.sprobst.laermwerk.dsp.analysis.Validity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Overview of calibration screen: where to measure and what is active. */
data class CalibrationOverview(
    /** Place used for calibration measurements (first by sort order), null while there is none. */
    val placeId: Long? = null,
    val calibrations: List<Calibration> = emptyList(),
    val floors: List<SystemFloor> = emptyList(),
)

class CalibrationViewModel(
    places: PlaceRepository,
    calibrations: CalibrationRepository,
    floors: SystemFloorRepository,
    scopeOverride: CoroutineScope? = null,
) : ViewModel() {
    val state: StateFlow<CalibrationOverview> = combine(
        places.observeAll(),
        calibrations.observeAllActive(),
        floors.observeAllLatest(),
    ) { p, c, f -> CalibrationOverview(p.firstOrNull()?.id, c, f) }
        .stateIn(scopeOverride ?: viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), CalibrationOverview())

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

sealed interface CalibrationResultState {
    data object Loading : CalibrationResultState
    data object NotFound : CalibrationResultState
    data class Loaded(val measurement: Measurement) : CalibrationResultState {
        /** Clipped, silenced, aborted etc.: such a run cannot serve as reference. */
        val rejected: Boolean get() = Validity.isRejected(measurement.flags)
    }
}

/** Turns the DRAFT of a floor or calibration run into a [SystemFloor] / [Calibration] and removes the draft. */
class CalibrationResultViewModel(
    private val measurementId: Long,
    private val measurements: MeasurementRepository,
    private val floors: SystemFloorRepository,
    private val calibrations: CalibrationRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    scopeOverride: CoroutineScope? = null,
) : ViewModel() {
    private val scope: CoroutineScope = scopeOverride ?: viewModelScope

    val state: StateFlow<CalibrationResultState> = measurements.observeMeasurement(measurementId)
        .map { if (it == null) CalibrationResultState.NotFound else CalibrationResultState.Loaded(it) }
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), CalibrationResultState.Loading)

    /** Stores the quiet measurement as system floor of its (source, rate, encoding). */
    fun saveFloor(onDone: () -> Unit) {
        val m = usable() ?: return
        scope.launch {
            floors.add(
                SystemFloor(
                    audioSource = m.audioSource,
                    sampleRate = m.sampleRate,
                    encoding = m.encoding,
                    laeqDbfs = m.laeqDbfs,
                    spectrumZJson = m.spectrumZJson,
                    at = clock(),
                    measurementId = m.id,
                ),
            )
            measurements.delete(m)
            onDone()
        }
    }

    /** Activates `offset = reference - LAeq(dBFS)` for the measurement's format; false for invalid input. */
    fun saveCalibration(referenceText: String, method: CalibrationMethod, onDone: () -> Unit): Boolean {
        val m = usable() ?: return false
        val reference = CalibrationModel.parseReference(referenceText) ?: return false
        scope.launch {
            calibrations.activate(
                Calibration(
                    audioSource = m.audioSource,
                    sampleRate = m.sampleRate,
                    encoding = m.encoding,
                    offsetDb = CalibrationModel.offset(reference, m.laeqDbfs),
                    method = method,
                    reference = reference,
                    at = clock(),
                    active = true,
                ),
            )
            measurements.delete(m)
            onDone()
        }
        return true
    }

    /** Drops the draft without storing anything. */
    fun discard(onDone: () -> Unit) {
        scope.launch {
            measurements.getMeasurement(measurementId)?.let { measurements.delete(it) }
            onDone()
        }
    }

    private fun usable(): Measurement? =
        (state.value as? CalibrationResultState.Loaded)?.takeIf { !it.rejected }?.measurement

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
