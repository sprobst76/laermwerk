package de.sprobst.laermwerk.ui.calibration

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.sprobst.laermwerk.R
import de.sprobst.laermwerk.data.CalibrationMethod
import de.sprobst.laermwerk.data.Measurement
import de.sprobst.laermwerk.service.MeasurementPurpose
import de.sprobst.laermwerk.ui.help.helpTextRes
import de.sprobst.laermwerk.ui.measure.ResultModel
import de.sprobst.laermwerk.ui.nav.AppScaffold

/** Overview: active calibrations/floors per format and the two start buttons. */
@Composable
fun CalibrationScreen(
    viewModel: CalibrationViewModel,
    onBack: () -> Unit,
    onStart: (MeasurementPurpose) -> Unit,
) {
    val state by viewModel.state.collectAsState()
    AppScaffold(title = stringResource(R.string.nav_calibration), onBack = onBack) { padding ->
        CalibrationContent(state, onStart, Modifier.padding(padding))
    }
}

@Composable
fun CalibrationContent(
    state: CalibrationOverview,
    onStart: (MeasurementPurpose) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.cal_intro), style = MaterialTheme.typography.bodyMedium)
        if (state.placeId == null) {
            Text(stringResource(R.string.cal_no_place), color = MaterialTheme.colorScheme.error)
        }

        Text(stringResource(R.string.cal_floor_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.cal_floor_text))
        if (state.floors.isEmpty()) {
            Text(stringResource(R.string.cal_floor_none))
        } else {
            Text(stringResource(R.string.cal_floors_title), style = MaterialTheme.typography.titleSmall)
            state.floors.forEach {
                Text(
                    stringResource(
                        R.string.cal_floor_item,
                        CalibrationModel.keyLabel(FormatKey(it.audioSource, it.sampleRate, it.encoding)),
                        ResultModel.format(it.laeqDbfs),
                    ),
                )
            }
        }
        Button(
            onClick = { onStart(MeasurementPurpose.FLOOR) },
            enabled = state.placeId != null,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.cal_floor_start)) }

        Text(stringResource(R.string.cal_calibrate_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.cal_calibrate_text))
        if (state.calibrations.isEmpty()) {
            Text(stringResource(R.string.cal_calibration_none))
        } else {
            Text(stringResource(R.string.cal_active_title), style = MaterialTheme.typography.titleSmall)
            state.calibrations.forEach {
                Text(
                    stringResource(
                        R.string.cal_calibration_item,
                        CalibrationModel.keyLabel(FormatKey(it.audioSource, it.sampleRate, it.encoding)),
                        CalibrationModel.formatOffset(it.offsetDb),
                        ResultModel.format(it.reference),
                        stringResource(methodLabelRes(it.method)),
                    ),
                )
                if (CalibrationModel.needsReferenceAppWarning(it.method)) ReferenceAppWarning()
            }
        }
        Button(
            onClick = { onStart(MeasurementPurpose.CALIBRATION) },
            enabled = state.placeId != null,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.cal_calibrate_start)) }
    }
}

@Composable
private fun ReferenceAppWarning() {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Text(
            stringResource(R.string.cal_reference_app_warning),
            modifier = Modifier.padding(12.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

internal fun methodLabelRes(method: CalibrationMethod): Int = when (method) {
    CalibrationMethod.CLASS2_METER -> R.string.cal_method_class2
    CalibrationMethod.REFERENCE_APP -> R.string.cal_method_reference_app
}

/** Result of a floor or calibration run: confirm to store, or discard. */
@Composable
fun CalibrationResultScreen(
    purpose: MeasurementPurpose,
    viewModel: CalibrationResultViewModel,
    onDone: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val title = stringResource(
        if (purpose == MeasurementPurpose.FLOOR) R.string.cal_result_floor_title else R.string.cal_result_calibration_title,
    )
    AppScaffold(title = title, onBack = { viewModel.discard(onDone) }) { padding ->
        when (val s = state) {
            CalibrationResultState.Loading -> Text(stringResource(R.string.result_loading), Modifier.padding(padding).padding(16.dp))
            CalibrationResultState.NotFound -> Text(stringResource(R.string.cal_not_found), Modifier.padding(padding).padding(16.dp))
            is CalibrationResultState.Loaded -> CalibrationResultContent(
                purpose = purpose,
                measurement = s.measurement,
                onSaveFloor = { viewModel.saveFloor(onDone) },
                onSaveCalibration = { reference, method -> viewModel.saveCalibration(reference, method, onDone) },
                onDiscard = { viewModel.discard(onDone) },
                modifier = Modifier.padding(padding),
            )
        }
    }
}

/** Stateless layout of the floor/calibration result. */
@Composable
fun CalibrationResultContent(
    purpose: MeasurementPurpose,
    measurement: Measurement,
    onSaveFloor: () -> Unit,
    onSaveCalibration: (referenceText: String, method: CalibrationMethod) -> Unit,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rejected = ResultModel.isRejected(measurement)
    var reference by rememberSaveable { mutableStateOf("") }
    var method by rememberSaveable { mutableStateOf(CalibrationMethod.CLASS2_METER) }
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.cal_result_format, CalibrationModel.keyLabel(CalibrationModel.key(measurement))))
        if (rejected) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ResultModel.rejectingFlags(measurement).forEach {
                        Text(stringResource(it.helpTextRes()), color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                    Text(stringResource(R.string.cal_result_rejected), color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
        } else {
            Text(
                stringResource(R.string.cal_result_laeq, ResultModel.format(measurement.laeqDbfs)),
                style = MaterialTheme.typography.titleLarge,
            )
            if (purpose == MeasurementPurpose.FLOOR) {
                Button(onClick = onSaveFloor, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.cal_save_floor))
                }
            } else {
                val parsed = CalibrationModel.parseReference(reference)
                OutlinedTextField(
                    value = reference,
                    onValueChange = { reference = it },
                    label = { Text(stringResource(R.string.cal_reference_label)) },
                    isError = reference.isNotBlank() && parsed == null,
                    supportingText = {
                        if (reference.isNotBlank() && parsed == null) Text(stringResource(R.string.cal_reference_error))
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CalibrationMethod.entries.forEach {
                        FilterChip(
                            selected = method == it,
                            onClick = { method = it },
                            label = { Text(stringResource(methodLabelRes(it))) },
                        )
                    }
                }
                if (CalibrationModel.needsReferenceAppWarning(method)) ReferenceAppWarning()
                if (parsed != null) {
                    Text(
                        stringResource(
                            R.string.cal_offset_preview,
                            CalibrationModel.formatOffset(CalibrationModel.offset(parsed, measurement.laeqDbfs)),
                        ),
                    )
                }
                Button(
                    onClick = { onSaveCalibration(reference, method) },
                    enabled = parsed != null,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.cal_save_calibration)) }
            }
        }
        OutlinedButton(onClick = onDiscard, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.cal_discard))
        }
    }
}
