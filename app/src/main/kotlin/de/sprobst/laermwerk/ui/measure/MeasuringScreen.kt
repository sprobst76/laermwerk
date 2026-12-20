package de.sprobst.laermwerk.ui.measure

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.sprobst.laermwerk.R
import de.sprobst.laermwerk.service.FailureReason
import de.sprobst.laermwerk.service.MeasurementState
import de.sprobst.laermwerk.ui.nav.AppScaffold
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Countdown / running screen. State comes from the app-wide controller (a singleton), so rotation
 * or activity recreation never loses the measurement.
 */
@Composable
fun MeasuringScreen(
    stateFlow: StateFlow<MeasurementState>,
    onAbort: () -> Unit,
    onFinished: (Long) -> Unit,
    onClose: () -> Unit,
    onNewMeasurement: () -> Unit,
    /** Live spectrogram columns; null hides the "Soundteppich". */
    spectrogramFlow: StateFlow<List<FloatArray>>? = null,
) {
    val state by stateFlow.collectAsState()
    val spectrogram = spectrogramFlow?.collectAsState()?.value
    var confirmAbort by rememberSaveable { mutableStateOf(false) }

    KeepScreenOn(state.isActive)
    BackHandler(enabled = state.isActive) { confirmAbort = true }
    BackHandler(enabled = !state.isActive) { onClose() }
    LaunchedEffect(state) {
        (state as? MeasurementState.Finished)?.let { onFinished(it.measurementId) }
    }

    AppScaffold(
        title = stringResource(R.string.nav_measuring),
        onBack = if (state.isActive) null else onClose,
    ) { padding ->
        MeasuringContent(
            state = state,
            onAbort = onAbort,
            onClose = onClose,
            onNewMeasurement = onNewMeasurement,
            spectrogram = spectrogram,
            modifier = Modifier.padding(padding),
        )
    }

    if (confirmAbort && state.isActive) {
        AlertDialog(
            onDismissRequest = { confirmAbort = false },
            title = { Text(stringResource(R.string.measuring_abort_title)) },
            text = { Text(stringResource(R.string.measuring_abort_text)) },
            confirmButton = {
                TextButton(onClick = { confirmAbort = false; onAbort() }) {
                    Text(stringResource(R.string.measuring_abort_yes))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmAbort = false }) {
                    Text(stringResource(R.string.measuring_abort_no))
                }
            },
        )
    }
}

/** Stateless body of the measuring screen; one layout per [MeasurementState]. */
@Composable
fun MeasuringContent(
    state: MeasurementState,
    onAbort: () -> Unit,
    onClose: () -> Unit,
    onNewMeasurement: () -> Unit,
    modifier: Modifier = Modifier,
    spectrogram: List<FloatArray>? = null,
) {
    // Scrollable so that nothing (e.g. the abort button) is cut off in landscape; still centred
    // vertically when everything fits.
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = maxHeight)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (state) {
            MeasurementState.Idle -> {
                // The service may need a moment to take over after the start tap.
                CircularProgressIndicator()
                Text(stringResource(R.string.measuring_starting), style = MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick = onClose) { Text(stringResource(R.string.measuring_failed_back)) }
            }

            is MeasurementState.Countdown -> {
                Text(stringResource(R.string.measuring_countdown_title), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(R.string.measuring_countdown_value, state.secondsLeft),
                    style = MaterialTheme.typography.displayLarge,
                )
                Text(
                    stringResource(R.string.measuring_countdown_hint),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
                AbortButton(onAbort)
            }

            is MeasurementState.Running -> {
                val calibrated = state.calibrationOffsetDb != null
                // The app bar already says "Messung läuft"; the live number is whole dB (K1, U2).
                Text(
                    wholeLevel(state.liveLafDbfs, state.calibrationOffsetDb),
                    style = MaterialTheme.typography.displayLarge,
                )
                Text(
                    stringResource(
                        if (calibrated) R.string.measuring_live_calibrated else R.string.measuring_live_relative,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
                val fraction = if (state.durationS > 0) (state.elapsedS / state.durationS).toFloat() else 0f
                if (spectrogram != null) SpectrogramView(spectrogram)
                LinearProgressIndicator(progress = { fraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                val remaining = ceil((state.durationS - state.elapsedS).coerceAtLeast(0.0)).roundToInt()
                Text(
                    stringResource(R.string.measuring_remaining, remaining),
                    style = MaterialTheme.typography.titleMedium,
                )
                AbortButton(onAbort)
            }

            MeasurementState.Finishing, is MeasurementState.Finished -> {
                CircularProgressIndicator()
                Text(stringResource(R.string.measuring_finishing), style = MaterialTheme.typography.titleMedium)
            }

            is MeasurementState.Failed -> {
                Text(stringResource(R.string.measuring_failed_title), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(failureText(state.reason)),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
                state.detail?.takeIf { state.reason != FailureReason.ABORTED }?.let {
                    Text(stringResource(R.string.failure_detail, it), style = MaterialTheme.typography.bodySmall)
                }
                Button(onClick = onNewMeasurement, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.measuring_failed_retry))
                }
                OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.measuring_failed_back))
                }
            }
        }
    }
    }
}

/** Live level in whole dB, [ResultModel.DASH] while there is no finite value yet. */
internal fun wholeLevel(dbfs: Double, offsetDb: Double?): String {
    val v = ResultModel.level(dbfs, offsetDb)
    return if (v != null && v.isFinite()) String.format(java.util.Locale.GERMANY, "%.0f", v) else ResultModel.DASH
}

@Composable
private fun AbortButton(onAbort: () -> Unit) {
    OutlinedButton(onClick = onAbort, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.measuring_abort))
    }
}

/** Keeps the display on while a countdown or measurement is active (plan 2.6). */
@Composable
private fun KeepScreenOn(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, enabled) {
        view.keepScreenOn = enabled
        onDispose { view.keepScreenOn = false }
    }
}

internal fun failureText(reason: FailureReason): Int = when (reason) {
    FailureReason.SILENCED -> R.string.failure_silenced
    FailureReason.OVERRUN -> R.string.failure_overrun
    FailureReason.CAPTURE_ERROR -> R.string.failure_capture_error
    FailureReason.ABORTED -> R.string.failure_aborted
}
