package de.sprobst.laermwerk.ui.measure

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.data.Place
import de.sprobst.laermwerk.data.PlaceRepository
import de.sprobst.laermwerk.service.MeasurementRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/** Selection state of the measurement setup screen. */
data class MeasureSetupState(
    val places: List<Place> = emptyList(),
    val selectedPlaceId: Long? = null,
    val level: NoiseLevel = NoiseLevel.NORMAL,
) {
    val canStart: Boolean get() = selectedPlaceId != null
}

class MeasureSetupViewModel(places: PlaceRepository) : ViewModel() {
    private val selection = MutableStateFlow(Selection())

    val state: StateFlow<MeasureSetupState> = combine(places.observeAll(), selection) { list, sel ->
        // Preselect the first place (sortOrder) until the user picks one.
        val effective = sel.placeId?.takeIf { id -> list.any { it.id == id } } ?: list.firstOrNull()?.id
        MeasureSetupState(places = list, selectedPlaceId = effective, level = sel.level)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), MeasureSetupState())

    fun selectPlace(id: Long) = selection.update { it.copy(placeId = id) }

    fun selectLevel(level: NoiseLevel) = selection.update { it.copy(level = level) }

    /** Duration and countdown defaults (plan C4) until the settings store provides them (T13b). */
    val durationS: Int = DEFAULT_DURATION_S
    val countdownS: Int = DEFAULT_COUNTDOWN_S

    /** Request for the current selection, or null while no place is selected. */
    fun buildRequest(): MeasurementRequest? {
        val current = state.value
        val placeId = current.selectedPlaceId ?: return null
        return MeasurementRequest(placeId, current.level, durationS, countdownS)
    }

    private data class Selection(val placeId: Long? = null, val level: NoiseLevel = NoiseLevel.NORMAL)

    companion object {
        const val DEFAULT_DURATION_S = 120
        const val DEFAULT_COUNTDOWN_S = 10
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
