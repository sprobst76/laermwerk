package de.sprobst.laermwerk.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.sprobst.laermwerk.data.Measurement
import de.sprobst.laermwerk.data.MeasurementRepository
import de.sprobst.laermwerk.data.MeasurementStatus
import de.sprobst.laermwerk.data.PlaceRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** One row of the "last measurements" list. */
data class RecentMeasurement(
    val id: Long,
    val startedAt: Long,
    val placeName: String,
    val laeqDbfs: Double,
    /** Null = uncalibrated: the value is shown as "dB(A) relativ" (plan C12). */
    val calibrationOffsetDb: Double? = null,
)

class HomeViewModel(
    measurements: MeasurementRepository,
    places: PlaceRepository,
) : ViewModel() {
    /** The most recent SAVED measurements; drafts are not shown until the user confirms them. */
    val recent: StateFlow<List<RecentMeasurement>> = combine(
        measurements.observeMeasurements(),
        places.observeAll(),
    ) { all, placeList ->
        val names = placeList.associate { it.id to it.name }
        all.filter { it.status == MeasurementStatus.SAVED }
            .sortedByDescending { it.startedAt }
            .take(RECENT_LIMIT)
            .map { it.toRecent(names) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** Number of unconfirmed (DRAFT) measurements, shown as a hint on Home (R2 M1). */
    val draftCount: StateFlow<Int> = measurements.observeMeasurements()
        .map { all -> all.count { it.status == MeasurementStatus.DRAFT } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0)

    private fun Measurement.toRecent(names: Map<Long, String>) =
        RecentMeasurement(id, startedAt, names[placeId].orEmpty(), laeqDbfs, calibrationOffsetDb)

    companion object {
        const val RECENT_LIMIT = 5
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
