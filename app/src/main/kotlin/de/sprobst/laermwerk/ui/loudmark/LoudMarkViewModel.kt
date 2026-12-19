package de.sprobst.laermwerk.ui.loudmark

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.sprobst.laermwerk.data.HaStatus
import de.sprobst.laermwerk.data.LoudMark
import de.sprobst.laermwerk.data.LoudMarkRepository
import de.sprobst.laermwerk.data.Place
import de.sprobst.laermwerk.data.PlaceRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One row of the loud-mark list. [placeName] is null when the mark has no place. */
data class LoudMarkItem(
    val id: Long,
    val at: Long,
    val placeName: String?,
    val rating: Int?,
    val note: String?,
)

/**
 * Subjective "too loud" marks. Only the timestamp is mandatory; place, rating (1..5) and note are optional.
 * HA state is not read yet (T22), so marks are stored with [HaStatus.DISABLED].
 */
class LoudMarkViewModel(
    private val marks: LoudMarkRepository,
    placeRepository: PlaceRepository,
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    val places: StateFlow<List<Place>> = placeRepository.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val items: StateFlow<List<LoudMarkItem>> = combine(marks.observeAll(), placeRepository.observeAll()) { all, placeList ->
        val names = placeList.associate { it.id to it.name }
        all.map { mark ->
            LoudMarkItem(
                id = mark.id,
                at = mark.at,
                placeName = mark.placeId?.let { names[it] },
                rating = mark.rating,
                note = mark.note,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** Stores a mark with the current time. Blank notes are stored as null. */
    fun save(placeId: Long?, rating: Int?, note: String?) {
        require(rating == null || rating in RATING_RANGE) { "rating must be 1..5" }
        viewModelScope.launch {
            marks.add(
                LoudMark(
                    at = now(),
                    placeId = placeId,
                    rating = rating,
                    haStatus = HaStatus.DISABLED,
                    haLevel = null,
                    relVent = null,
                    bypass = null,
                    note = note?.trim()?.takeIf { it.isNotEmpty() },
                ),
            )
        }
    }

    companion object {
        val RATING_RANGE = 1..5
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
