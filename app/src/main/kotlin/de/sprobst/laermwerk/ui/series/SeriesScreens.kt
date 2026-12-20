package de.sprobst.laermwerk.ui.series

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.sprobst.laermwerk.R
import de.sprobst.laermwerk.data.Place
import de.sprobst.laermwerk.data.SeriesState
import de.sprobst.laermwerk.service.MeasurementState
import de.sprobst.laermwerk.service.SeriesPlan
import de.sprobst.laermwerk.ui.common.labelRes
import de.sprobst.laermwerk.ui.measure.SpectrogramView
import de.sprobst.laermwerk.ui.measure.wholeLevel
import de.sprobst.laermwerk.ui.nav.AppScaffold
import kotlin.math.ceil
import kotlinx.coroutines.flow.StateFlow

/** Choose place, order and position for a new series (K2). The plan itself is fixed to the D1 default. */
@Composable
fun SeriesSetupScreen(
    places: List<Place>,
    onBack: () -> Unit,
    onStart: (placeId: Long, plan: SeriesPlan, positionNote: String) -> Unit,
) {
    var placeId by rememberSaveable { mutableStateOf<Long?>(null) }
    var reversed by rememberSaveable { mutableStateOf(false) }
    var position by rememberSaveable { mutableStateOf("") }
    val effective = placeId?.takeIf { id -> places.any { it.id == id } } ?: places.firstOrNull()?.id
    val plan = SeriesPlan.standard(reversed = reversed)

    AppScaffold(title = stringResource(R.string.series_setup_title), onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.series_setup_intro), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.setup_place), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                places.forEach { place ->
                    FilterChip(
                        selected = place.id == effective,
                        onClick = { placeId = place.id },
                        label = { Text(place.name) },
                    )
                }
            }
            OutlinedTextField(
                value = position,
                onValueChange = { position = it },
                label = { Text(stringResource(R.string.series_setup_position)) },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(checked = reversed, onCheckedChange = { reversed = it })
                Text(stringResource(R.string.series_setup_reversed), modifier = Modifier.weight(1f))
            }
            val levelNames = plan.steps.map { stringResource(it.level.labelRes()) }
            Text(
                levelNames.joinToString(" → "),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                stringResource(R.string.series_setup_duration, plan.runs.size, ceil(plan.totalDurationS / 60.0).toInt()),
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(
                onClick = { effective?.let { onStart(it, plan, position) } },
                enabled = effective != null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) { Text(stringResource(R.string.series_setup_start)) }
        }
    }
}

/** Guided series: what to do next, progress, and the current run. */
@Composable
fun SeriesScreen(
    viewModel: SeriesViewModel,
    placeName: String?,
    onBack: () -> Unit,
    /** Live spectrogram columns of the running measurement; null hides the "Soundteppich". */
    spectrogramFlow: StateFlow<List<FloatArray>>? = null,
) {
    val state by viewModel.state.collectAsState()
    val spectrogram = spectrogramFlow?.collectAsState()?.value
    val progress = state.progress
    AppScaffold(title = stringResource(R.string.series_title), onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (progress == null) return@Column
            placeName?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
            Text(
                stringResource(R.string.series_progress, progress.completed, progress.total),
                style = MaterialTheme.typography.bodyMedium,
            )
            LinearProgressIndicator(
                progress = { progress.completed.toFloat() / progress.total.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth(),
            )
            state.notice?.let { n ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(if (n == SeriesNotice.REJECTED) R.string.series_notice_rejected else R.string.series_notice_failed),
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            val next = progress.next
            when {
                state.series?.state == SeriesState.DONE || (next == null && state.series != null) -> {
                    Text(stringResource(R.string.series_done), style = MaterialTheme.typography.titleLarge)
                    Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.series_close)) }
                }
                state.series?.state == SeriesState.ABORTED -> {
                    Text(stringResource(R.string.series_aborted), style = MaterialTheme.typography.titleMedium)
                    Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.series_close)) }
                }
                state.measuring.isActive -> {
                    val running = state.measuring as? MeasurementState.Running
                    if (running != null) {
                        Text(
                            wholeLevel(running.liveLafDbfs, running.calibrationOffsetDb),
                            style = MaterialTheme.typography.displayLarge,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            stringResource(
                                if (running.calibrationOffsetDb != null) R.string.measuring_live_calibrated else R.string.measuring_live_relative,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                        )
                        if (spectrogram != null) SpectrogramView(spectrogram)
                    }
                    Text(measuringText(state.measuring), style = MaterialTheme.typography.titleLarge)
                    if (running != null) {
                        val fraction = if (running.durationS > 0) (running.elapsedS / running.durationS).toFloat() else 0f
                        LinearProgressIndicator(progress = { fraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    }
                    OutlinedButton(onClick = { viewModel.abortRun() }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.series_abort_run))
                    }
                }
                next != null -> {
                    if (progress.needsLevelChange) {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                stringResource(R.string.series_set_level, stringResource(next.level.labelRes())),
                                modifier = Modifier.padding(16.dp),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                    }
                    Text(
                        stringResource(R.string.series_next_run, next.repeatNo, next.repeats, stringResource(next.level.labelRes()), next.durationS),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Button(
                        onClick = { viewModel.startNext() },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
                    ) { Text(stringResource(R.string.series_start_run), style = MaterialTheme.typography.titleLarge) }
                    OutlinedButton(onClick = { viewModel.stopSeries() }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.series_stop))
                    }
                }
            }
        }
    }
}

@Composable
private fun measuringText(state: MeasurementState): String = when (state) {
    is MeasurementState.Countdown -> stringResource(R.string.series_countdown, state.secondsLeft)
    is MeasurementState.Running -> stringResource(R.string.series_running, state.elapsedS.toInt(), state.durationS)
    else -> stringResource(R.string.series_finishing)
}
