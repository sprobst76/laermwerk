package de.sprobst.laermwerk.ui.loudmark

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.sprobst.laermwerk.data.HaStatus
import de.sprobst.laermwerk.data.LoudMark
import de.sprobst.laermwerk.data.LoudMarkRepository
import de.sprobst.laermwerk.data.Place
import de.sprobst.laermwerk.data.PlaceRepository
import de.sprobst.laermwerk.ha.WebhookPayload
import de.sprobst.laermwerk.ha.WebhookResult
import de.sprobst.laermwerk.service.HaSnapshot
import de.sprobst.laermwerk.service.HaStateSource
import de.sprobst.laermwerk.service.NoOpHaStateSource
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One row of the loud-mark list. [placeName] is null when the mark has no place. */
data class LoudMarkItem(
    val id: Long,
    val at: Long,
    val placeId: Long?,
    val placeName: String?,
    val rating: Int?,
    val note: String?,
)

/**
 * Subjective "too loud" marks. Only the timestamp is mandatory; place, rating (1..5) and note are optional.
 * The HA state is read from [ha] when saving ([HaStatus.DISABLED] if HA is not configured). If [webhook]
 * is given, the stored mark is pushed best-effort; the result is only shown ([webhookResult]), never stored.
 */
class LoudMarkViewModel(
    private val marks: LoudMarkRepository,
    placeRepository: PlaceRepository,
    private val now: () -> Long = System::currentTimeMillis,
    private val ha: HaStateSource = NoOpHaStateSource,
    private val webhook: (suspend (WebhookPayload) -> WebhookResult)? = null,
) : ViewModel() {
    private val placeRepo = placeRepository
    private val _webhookResult = MutableStateFlow<WebhookResult?>(null)

    /** Outcome of the last push (UI only); null until a push happened. */
    val webhookResult: StateFlow<WebhookResult?> = _webhookResult.asStateFlow()

    fun clearWebhookResult() {
        _webhookResult.value = null
    }

    val places: StateFlow<List<Place>> = placeRepository.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val items: StateFlow<List<LoudMarkItem>> = combine(marks.observeAll(), placeRepository.observeAll()) { all, placeList ->
        val names = placeList.associate { it.id to it.name }
        all.map { mark ->
            LoudMarkItem(
                id = mark.id,
                at = mark.at,
                placeId = mark.placeId,
                placeName = mark.placeId?.let { names[it] },
                rating = mark.rating,
                note = mark.note,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** One-tap mark: only the current time (and HA state); details can be added later via [update]. */
    fun quickSave() = save(placeId = null, rating = null, note = null)

    /** Adds or changes place, rating and note of an existing mark. Time and HA state stay. */
    fun update(id: Long, placeId: Long?, rating: Int?, note: String?) {
        require(rating == null || rating in RATING_RANGE) { "rating must be 1..5" }
        viewModelScope.launch(NonCancellable) {
            val mark = marks.observeAll().first().firstOrNull { it.id == id } ?: return@launch
            marks.update(
                mark.copy(placeId = placeId, rating = rating, note = note?.trim()?.takeIf { it.isNotEmpty() }),
            )
        }
    }

    /** Stores a mark with the current time. Blank notes are stored as null. */
    fun save(placeId: Long?, rating: Int?, note: String?) {
        require(rating == null || rating in RATING_RANGE) { "rating must be 1..5" }
        val at = now()
        // NonCancellable: the HA read can take seconds; leaving the screen meanwhile must not lose the mark.
        viewModelScope.launch(NonCancellable) {
            val snapshot = try {
                ha.read()
            } catch (_: Exception) {
                HaSnapshot(HaStatus.UNKNOWN)
            }
            val mark = LoudMark(
                at = at,
                placeId = placeId,
                rating = rating,
                haStatus = snapshot.status,
                haLevel = snapshot.level,
                relVent = snapshot.relVent,
                bypass = snapshot.bypass,
                note = note?.trim()?.takeIf { it.isNotEmpty() },
            )
            marks.add(mark)
            webhook?.let { push ->
                val placeName = placeId?.let { id -> placeRepo.observeAll().first().firstOrNull { it.id == id }?.name }
                val result = push(WebhookPayload.forLoudMark(mark, placeName))
                if (result != WebhookResult.Disabled) _webhookResult.value = result
            }
        }
    }

    companion object {
        val RATING_RANGE = 1..5
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
