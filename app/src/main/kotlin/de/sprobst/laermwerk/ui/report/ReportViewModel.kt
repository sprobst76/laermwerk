package de.sprobst.laermwerk.ui.report

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.sprobst.laermwerk.data.MeasurementRepository
import de.sprobst.laermwerk.data.PlaceRepository
import de.sprobst.laermwerk.data.SeriesRepository
import de.sprobst.laermwerk.report.ReportChange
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
    changes: SeriesRepository,
    private val deviceModel: String,
    private val appVersion: String,
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    val state: StateFlow<ReportUiState> = combine(
        measurements.observeMeasurements(),
        places.observeAll(),
        changes.observeChanges(),
    ) { all, placeList, changeList ->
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
                    change = latestChange(all, placeList, changeList),
                )
            },
            loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ReportUiState())

    /** Latest change that has comparison rows on both sides; null otherwise (no before/after section). */
    private fun latestChange(
        all: List<de.sprobst.laermwerk.data.Measurement>,
        placeList: List<de.sprobst.laermwerk.data.Place>,
        changeList: List<de.sprobst.laermwerk.data.Change>,
    ): ReportChange? {
        val c = changeList.maxByOrNull { it.at } ?: return null
        val before = CompareModel.rows(all.filter { it.startedAt < c.at }, placeList)
        val after = CompareModel.rows(all.filter { it.startedAt >= c.at }, placeList)
        if (before.none { it.comparison != null } || after.none { it.comparison != null }) return null
        return ReportChange(c.at, c.text, before, after)
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
