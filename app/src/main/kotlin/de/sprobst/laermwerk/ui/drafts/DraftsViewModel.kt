package de.sprobst.laermwerk.ui.drafts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.sprobst.laermwerk.data.Measurement
import de.sprobst.laermwerk.data.MeasurementPurpose
import de.sprobst.laermwerk.data.MeasurementRepository
import de.sprobst.laermwerk.data.MeasurementStatus
import de.sprobst.laermwerk.data.PlaceRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One unconfirmed (DRAFT) measurement. [purpose] decides which screen opens it (R2 M1). */
data class DraftItem(
    val id: Long,
    val startedAt: Long,
    val placeName: String,
    val purpose: MeasurementPurpose,
    val laeqDbfs: Double,
    val calibrationOffsetDb: Double?,
)

/** Lists measurements that were never saved or discarded, e.g. after process death or a locked screen. */
class DraftsViewModel(
    private val measurements: MeasurementRepository,
    places: PlaceRepository,
) : ViewModel() {
    val drafts: StateFlow<List<DraftItem>> = combine(
        measurements.observeMeasurements(),
        places.observeAll(),
    ) { all, placeList ->
        val names = placeList.associate { it.id to it.name }
        all.filter { it.status == MeasurementStatus.DRAFT }
            .sortedByDescending { it.startedAt }
            .map { it.toItem(names) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** Deletes the draft for good. */
    fun delete(id: Long) {
        viewModelScope.launch {
            measurements.getMeasurement(id)
                ?.takeIf { it.status == MeasurementStatus.DRAFT }
                ?.let { measurements.delete(it) }
        }
    }

    private fun Measurement.toItem(names: Map<Long, String>) =
        DraftItem(id, startedAt, names[placeId].orEmpty(), purpose, laeqDbfs, calibrationOffsetDb)

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
