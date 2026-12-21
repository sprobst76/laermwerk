package de.sprobst.laermwerk.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.sprobst.laermwerk.data.Measurement
import de.sprobst.laermwerk.data.MeasurementRepository
import de.sprobst.laermwerk.data.MeasurementStatus
import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.data.PlaceRepository
import de.sprobst.laermwerk.ui.measure.Delta
import de.sprobst.laermwerk.ui.measure.DeltaModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One row of the "last measurements" list. */
data class RecentMeasurement(
    val id: Long,
    val startedAt: Long,
    val placeName: String,
    val level: NoiseLevel,
    val laeqDbfs: Double,
    /** Null = uncalibrated: the value is shown as "dB(A) relativ" (plan C12). */
    val calibrationOffsetDb: Double? = null,
    /** Difference to "Aus" at the same place; null for "Aus" itself or without a fitting reference. */
    val delta: Delta? = null,
)

class HomeViewModel(
    private val measurements: MeasurementRepository,
    places: PlaceRepository,
) : ViewModel() {
    /** All SAVED measurements, newest first; drafts are not shown until the user confirms them. */
    private val saved = combine(
        measurements.observeMeasurements(),
        places.observeAll(),
    ) { all, placeList ->
        val names = placeList.associate { it.id to it.name }
        all.filter { it.status == MeasurementStatus.SAVED }
            .sortedByDescending { it.startedAt }
            .map { it.toRecent(names, all) }
    }

    /** The most recent SAVED measurements for the Home screen. */
    val recent: StateFlow<List<RecentMeasurement>> = saved
        .map { it.take(RECENT_LIMIT) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** Every SAVED measurement (history screen, F6). */
    val history: StateFlow<List<RecentMeasurement>> = saved
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** Number of unconfirmed (DRAFT) measurements, shown as a hint on Home (R2 M1). */
    val draftCount: StateFlow<Int> = measurements.observeMeasurements()
        .map { all -> all.count { it.status == MeasurementStatus.DRAFT } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0)

    /** Deletes a saved measurement for good (e.g. test data); comparisons recompute from what is left. */
    fun delete(id: Long) {
        viewModelScope.launch {
            measurements.getMeasurement(id)?.let { measurements.delete(it) }
        }
    }

    private fun Measurement.toRecent(names: Map<Long, String>, all: List<Measurement>) =
        RecentMeasurement(
            id, startedAt, names[placeId].orEmpty(), levelChosen, laeqDbfs, calibrationOffsetDb,
            DeltaModel.deltaToOff(this, all),
        )

    companion object {
        const val RECENT_LIMIT = 5
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
