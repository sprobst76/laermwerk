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
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

sealed interface ResultUiState {
    data object Loading : ResultUiState
    data object NotFound : ResultUiState

    /** @param floorZ Z spectrum of the system floor for the measurement's format, if one exists. */
    class Loaded(
        val measurement: Measurement,
        val placeName: String,
        val floorZ: DoubleArray?,
        /** Difference to "Aus" at the same place; null for "Aus" itself or without a fitting reference. */
        val delta: Delta? = null,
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
    /** Current settings; "repeat" uses the configured countdown (R2 L8). */
    private val settings: suspend () -> AppSettings = { AppSettings() },
) : ViewModel() {
    private val scope: CoroutineScope = scopeOverride ?: viewModelScope

    /**
     * Set once save/discard/repeat was accepted. The screen leaves right afterwards; a second tap
     * before Room re-emits the row must not run the action again (markSaved would throw).
     */
    private val actionTaken = AtomicBoolean(false)

    val state: StateFlow<ResultUiState> = combine(
        measurements.observeMeasurement(measurementId),
        places.observeAll(),
        measurements.observeMeasurements(),
    ) { m, placeList, all ->
        Triple(m, placeList.firstOrNull { it.id == m?.placeId }?.name.orEmpty(), all)
    }
        .mapLatest { (m, placeName, all) ->
            if (m == null) {
                ResultUiState.NotFound
            } else {
                val floor = floors.observeLatest(m.audioSource, m.sampleRate, m.encoding).first()
                ResultUiState.Loaded(
                    m, placeName, floor?.let { ResultModel.parseSpectrum(it.spectrumZJson) },
                    DeltaModel.deltaToOff(m, all),
                )
            }
        }
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ResultUiState.Loading)

    /** Stores the free-text position and general note (works for drafts and saved measurements). */
    fun updateNotes(positionNote: String?, note: String?) {
        scope.launch { measurements.updateNotes(measurementId, positionNote, note) }
    }

    /** Confirms the DRAFT; rejected measurements cannot be saved. */
    fun save(onDone: () -> Unit) {
        val loaded = state.value as? ResultUiState.Loaded ?: return
        if (!loaded.isDraft || loaded.isRejected) return
        if (!actionTaken.compareAndSet(false, true)) return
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
        if (!actionTaken.compareAndSet(false, true)) return
        scope.launch {
            measurements.getMeasurement(measurementId)?.let { measurements.delete(it) }
            onDone()
        }
    }

    /** Deletes a DRAFT and hands back the request that reproduces the measurement. */
    fun repeat(onRequest: (MeasurementRequest) -> Unit) {
        val m = (state.value as? ResultUiState.Loaded)?.measurement ?: return
        if (!actionTaken.compareAndSet(false, true)) return
        scope.launch {
            if (m.status == MeasurementStatus.DRAFT) measurements.delete(m)
            onRequest(
                MeasurementRequest(
                    placeId = m.placeId,
                    level = m.levelChosen,
                    durationS = m.durationS.takeIf { it.isFinite() }?.roundToInt()
                        ?: AppSettings.DEFAULT_DURATION_S,
                    countdownS = settings().countdownS,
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
