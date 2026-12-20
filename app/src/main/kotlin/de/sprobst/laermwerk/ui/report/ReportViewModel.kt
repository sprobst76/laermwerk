package de.sprobst.laermwerk.ui.report

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.sprobst.laermwerk.data.MeasurementRepository
import de.sprobst.laermwerk.data.PlaceRepository
import de.sprobst.laermwerk.report.ReportInput
import de.sprobst.laermwerk.ui.compare.CompareModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** [input] is null while loading and when no measurement takes part in a comparison. */
data class ReportUiState(val input: ReportInput? = null, val loaded: Boolean = false)

class ReportViewModel(
    measurements: MeasurementRepository,
    places: PlaceRepository,
    private val deviceModel: String,
    private val appVersion: String,
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    val state: StateFlow<ReportUiState> = combine(
        measurements.observeMeasurements(),
        places.observeAll(),
    ) { all, placeList ->
        val rows = CompareModel.rows(all, placeList)
        val eligible = all.filter(CompareModel::isEligible)
        ReportUiState(
            input = if (rows.isEmpty()) {
                null
            } else {
                ReportInput(
                    rows = rows,
                    deviceModel = deviceModel,
                    appVersion = appVersion,
                    audioSource = eligible.map { it.audioSource }.distinct().joinToString(", "),
                    createdAt = now(),
                    periodFrom = eligible.minOfOrNull { it.startedAt },
                    periodTo = eligible.maxOfOrNull { it.startedAt },
                )
            },
            loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ReportUiState())

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
