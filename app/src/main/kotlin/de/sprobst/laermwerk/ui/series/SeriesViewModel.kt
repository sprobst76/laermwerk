package de.sprobst.laermwerk.ui.series

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.sprobst.laermwerk.data.AppSettings
import de.sprobst.laermwerk.data.Measurement
import de.sprobst.laermwerk.data.MeasurementRepository
import de.sprobst.laermwerk.data.Series
import de.sprobst.laermwerk.data.SeriesRepository
import de.sprobst.laermwerk.data.SeriesState
import de.sprobst.laermwerk.dsp.analysis.Validity
import de.sprobst.laermwerk.service.MeasurementRequest
import de.sprobst.laermwerk.service.MeasurementState
import de.sprobst.laermwerk.service.SeriesPlan
import de.sprobst.laermwerk.service.SeriesProgress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Why the last run does not count; the same run is offered again. */
enum class SeriesNotice { REJECTED, FAILED }

data class SeriesUiState(
    val series: Series? = null,
    val progress: SeriesProgress? = null,
    val measuring: MeasurementState = MeasurementState.Idle,
    val notice: SeriesNotice? = null,
) {
    val isRunning: Boolean get() = series?.state == SeriesState.RUNNING
    val isComplete: Boolean get() = progress?.isComplete == true
}

/**
 * Drives a guided series (K2) on top of the single-measurement controller: every run is an ordinary measurement
 * tagged with `seriesId`/`seriesStep`, saved automatically when it finishes. A rejected or failed run is not counted,
 * so [SeriesProgress.next] offers it again. Progress comes from Room, so a series survives process death.
 */
class SeriesViewModel(
    private val seriesId: Long,
    private val series: SeriesRepository,
    private val measurements: MeasurementRepository,
    private val controllerState: StateFlow<MeasurementState>,
    private val startRun: (MeasurementRequest) -> Unit,
    private val onAbort: () -> Unit,
    private val resetController: () -> Unit,
    private val countdownS: Int = AppSettings.DEFAULT_COUNTDOWN_S,
    scopeOverride: CoroutineScope? = null,
) : ViewModel() {
    private val scope: CoroutineScope = scopeOverride ?: viewModelScope
    private val notice = MutableStateFlow<SeriesNotice?>(null)

    val state: StateFlow<SeriesUiState> = combine(
        series.observe(seriesId),
        series.observeMeasurements(seriesId),
        controllerState,
        notice,
    ) { s, runs, measuring, n ->
        val plan = s?.let { SeriesPlan.fromJson(it.planJson) }
        SeriesUiState(s, plan?.let { SeriesProgress.of(it, runs) }, measuring, n)
    }.stateIn(scope, SharingStarted.Eagerly, SeriesUiState())

    init {
        scope.launch {
            controllerState.collect { st ->
                when (st) {
                    is MeasurementState.Finished -> onFinished(st.measurementId)
                    is MeasurementState.Failed -> if (belongsToThisSeries()) notice.value = SeriesNotice.FAILED
                    else -> Unit
                }
            }
        }
        scope.launch {
            state.collect { st ->
                if (st.isRunning && st.isComplete && !st.measuring.isActive) series.finish(seriesId, SeriesState.DONE)
            }
        }
    }

    private fun belongsToThisSeries(): Boolean = currentRequest?.seriesId == seriesId

    /** Set by the caller that wires the controller (the request of the run in flight). */
    var currentRequest: MeasurementRequest? = null
        private set

    private suspend fun onFinished(measurementId: Long) {
        val m: Measurement = measurements.getMeasurement(measurementId) ?: return
        if (m.seriesId != seriesId) return
        // The run is saved at once; a rejected one stays out of the progress and is repeated.
        runCatching { measurements.markSaved(measurementId) }
        notice.update { if (Validity.isRejected(m.flags)) SeriesNotice.REJECTED else null }
        resetController()
    }

    /** Starts the next planned run; ignored while one is active or the series is over. */
    fun startNext() {
        val st = state.value
        val next = st.progress?.next ?: return
        val s = st.series ?: return
        if (!st.isRunning || st.measuring.isActive) return
        notice.value = null
        resetController()
        val req = MeasurementRequest(
            placeId = s.placeId,
            level = next.level,
            durationS = next.durationS,
            countdownS = countdownS,
            positionNote = s.positionNote,
            seriesId = seriesId,
            seriesStep = next.index,
        ).normalized()
        currentRequest = req
        startRun(req)
    }

    fun abortRun() = onAbort()

    /** Ends the series early; saved runs stay and still count for the comparison. */
    fun stopSeries() {
        scope.launch { series.finish(seriesId, SeriesState.ABORTED) }
    }
}
