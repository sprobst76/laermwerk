package de.sprobst.laermwerk.ui.compare

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.sprobst.laermwerk.data.MeasurementRepository
import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.data.PlaceRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** [rows] are already filtered by [selectedLevel] (null = all levels). */
data class CompareUiState(
    val rows: List<CompareRow> = emptyList(),
    val selectedLevel: NoiseLevel? = null,
    val loaded: Boolean = false,
)

class CompareViewModel(
    measurements: MeasurementRepository,
    places: PlaceRepository,
) : ViewModel() {
    private val selectedLevel = MutableStateFlow<NoiseLevel?>(null)

    val state: StateFlow<CompareUiState> = combine(
        measurements.observeMeasurements(),
        places.observeAll(),
        selectedLevel,
    ) { all, placeList, level ->
        val rows = CompareModel.rows(all, placeList)
        CompareUiState(
            rows = if (level == null) rows else CompareModel.forLevel(rows, level),
            selectedLevel = level,
            loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), CompareUiState())

    fun selectLevel(level: NoiseLevel?) {
        selectedLevel.value = level
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
