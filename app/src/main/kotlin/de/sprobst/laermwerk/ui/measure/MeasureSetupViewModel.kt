package de.sprobst.laermwerk.ui.measure

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.sprobst.laermwerk.data.AppSettings
import de.sprobst.laermwerk.data.HaStatus
import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.data.Place
import de.sprobst.laermwerk.data.PlaceRepository
import de.sprobst.laermwerk.service.HaStateSource
import de.sprobst.laermwerk.service.MeasurementRequest
import de.sprobst.laermwerk.service.NoOpHaStateSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** State of the one-shot Home Assistant level lookup in the setup screen. */
enum class HaLevelLookup { LOADING, AVAILABLE, UNAVAILABLE }

/** Selection state of the measurement setup screen. */
data class MeasureSetupState(
    val places: List<Place> = emptyList(),
    val selectedPlaceId: Long? = null,
    /** Level that will be used for the measurement (HA level, manual override or the NORMAL default). */
    val level: NoiseLevel = NoiseLevel.NORMAL,
    val haLookup: HaLevelLookup = HaLevelLookup.LOADING,
    /** Level read from Home Assistant, null unless [haLookup] is AVAILABLE. */
    val haLevel: NoiseLevel? = null,
    /** True while "Wie in HA" is the active selection. */
    val useHa: Boolean = false,
    /** Measurement duration and countdown from the settings (plan C4). */
    val durationS: Int = AppSettings.DEFAULT_DURATION_S,
    val countdownS: Int = AppSettings.DEFAULT_COUNTDOWN_S,
) {
    val canStart: Boolean get() = selectedPlaceId != null
}

class MeasureSetupViewModel(
    places: PlaceRepository,
    private val ha: HaStateSource = NoOpHaStateSource,
    private val haTimeoutMs: Long = HA_TIMEOUT_MS,
    /** Settings source for duration and countdown; defaults are used until it emits. */
    settings: Flow<AppSettings> = flowOf(AppSettings()),
) : ViewModel() {
    private val selection = MutableStateFlow(Selection())

    init {
        viewModelScope.launch {
            val snapshot = runCatching { withTimeoutOrNull(haTimeoutMs) { ha.read() } }.getOrNull()
            val level = snapshot?.takeIf { it.status == HaStatus.OK }?.level?.let { raw ->
                NoiseLevel.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
            }
            selection.update { it.copy(haLevel = level, haDone = true) }
        }
    }

    val state: StateFlow<MeasureSetupState> = combine(
        places.observeAll(),
        selection,
        settings.onStart { emit(AppSettings()) },
    ) { list, sel, s ->
        // Preselect the first place (sortOrder) until the user picks one.
        val effective = sel.placeId?.takeIf { id -> list.any { it.id == id } } ?: list.firstOrNull()?.id
        val useHa = sel.manualLevel == null && sel.haLevel != null
        MeasureSetupState(
            places = list,
            selectedPlaceId = effective,
            level = sel.manualLevel ?: sel.haLevel ?: NoiseLevel.NORMAL,
            haLookup = when {
                !sel.haDone -> HaLevelLookup.LOADING
                sel.haLevel != null -> HaLevelLookup.AVAILABLE
                else -> HaLevelLookup.UNAVAILABLE
            },
            haLevel = sel.haLevel,
            useHa = useHa,
            durationS = s.measurementDurationS,
            countdownS = s.countdownS,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), MeasureSetupState())

    fun selectPlace(id: Long) = selection.update { it.copy(placeId = id) }

    /** Manual override; wins over the Home Assistant level. */
    fun selectLevel(level: NoiseLevel) = selection.update { it.copy(manualLevel = level) }

    /** Back to "Wie in HA"; ignored while no HA level is available. */
    fun selectHaLevel() = selection.update { if (it.haLevel != null) it.copy(manualLevel = null) else it }

    /** Request for the current selection, or null while no place is selected. */
    fun buildRequest(): MeasurementRequest? {
        val current = state.value
        val placeId = current.selectedPlaceId ?: return null
        return MeasurementRequest(placeId, current.level, current.durationS, current.countdownS).normalized()
    }

    private data class Selection(
        val placeId: Long? = null,
        val manualLevel: NoiseLevel? = null,
        val haLevel: NoiseLevel? = null,
        val haDone: Boolean = false,
    )

    companion object {
        const val HA_TIMEOUT_MS = 4_000L
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
