package de.sprobst.laermwerk.ui.measure

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.sprobst.laermwerk.data.AppSettings
import de.sprobst.laermwerk.data.Measurement
import de.sprobst.laermwerk.data.MeasurementRepository
import de.sprobst.laermwerk.data.MeasurementStatus
import de.sprobst.laermwerk.data.PlaceRepository
import de.sprobst.laermwerk.data.SystemFloorRepository
import de.sprobst.laermwerk.ha.WebhookPayload
import de.sprobst.laermwerk.ha.WebhookResult
import de.sprobst.laermwerk.service.MeasurementRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

sealed interface ResultUiState {
    data object Loading : ResultUiState
    data object NotFound : ResultUiState

    /** @param floorZ Z spectrum of the system floor for the measurement's format, if one exists. */
    class Loaded(
        val measurement: Measurement,
        val placeName: String,
        val floorZ: DoubleArray?,
    ) : ResultUiState {
        val isDraft: Boolean get() = measurement.status == MeasurementStatus.DRAFT
        val isRejected: Boolean get() = ResultModel.isRejected(measurement)
    }
}

/** Loads one measurement from Room (survives process death) and handles save/discard/repeat. */
class ResultViewModel(
    private val measurementId: Long,
    private val measurements: MeasurementRepository,
    places: PlaceRepository,
    private val floors: SystemFloorRepository,
    /** Tests pass a background scope; production uses [viewModelScope]. */
    scopeOverride: CoroutineScope? = null,
    /** Best-effort HA webhook push after saving; null = not wired. Result is shown, never stored (C18). */
    private val webhook: (suspend (WebhookPayload) -> WebhookResult)? = null,
    /** Outlives the screen, which pops right after saving. */
    private val webhookScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val onWebhookResult: (WebhookResult) -> Unit = {},
) : ViewModel() {
    private val scope: CoroutineScope = scopeOverride ?: viewModelScope


    val state: StateFlow<ResultUiState> = combine(
        measurements.observeMeasurement(measurementId),
        places.observeAll(),
    ) { m, placeList -> m to placeList.firstOrNull { it.id == m?.placeId }?.name.orEmpty() }
        .mapLatest { (m, placeName) ->
            if (m == null) {
                ResultUiState.NotFound
            } else {
                val floor = floors.observeLatest(m.audioSource, m.sampleRate, m.encoding).first()
                ResultUiState.Loaded(m, placeName, floor?.let { ResultModel.parseSpectrum(it.spectrumZJson) })
            }
        }
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ResultUiState.Loading)

    /** Confirms the DRAFT; rejected measurements cannot be saved. */
    fun save(onDone: () -> Unit) {
        val loaded = state.value as? ResultUiState.Loaded ?: return
        if (!loaded.isDraft || loaded.isRejected) return
        scope.launch {
            measurements.markSaved(measurementId)
            webhook?.let { push ->
                val payload = WebhookPayload.forMeasurement(loaded.measurement, loaded.placeName.ifEmpty { null })
                webhookScope.launch {
                    val result = push(payload)
                    if (result != WebhookResult.Disabled) onWebhookResult(result)
                }
            }
            onDone()
        }
    }

    /** Deletes the measurement (discarding a DRAFT or removing a saved one). */
    fun discard(onDone: () -> Unit) {
        scope.launch {
            measurements.getMeasurement(measurementId)?.let { measurements.delete(it) }
            onDone()
        }
    }

    /** Deletes a DRAFT and hands back the request that reproduces the measurement. */
    fun repeat(onRequest: (MeasurementRequest) -> Unit) {
        val m = (state.value as? ResultUiState.Loaded)?.measurement ?: return
        scope.launch {
            if (m.status == MeasurementStatus.DRAFT) measurements.delete(m)
            onRequest(
                MeasurementRequest(
                    placeId = m.placeId,
                    level = m.levelChosen,
                    durationS = m.durationS.takeIf { it.isFinite() }?.roundToInt()
                        ?: AppSettings.DEFAULT_DURATION_S,
                    countdownS = AppSettings.DEFAULT_COUNTDOWN_S,
                    positionNote = m.positionNote,
                    note = m.note,
                ).normalized(),
            )
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
