package de.sprobst.laermwerk.ui.measure

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sprobst.laermwerk.R
import de.sprobst.laermwerk.data.Measurement
import de.sprobst.laermwerk.data.MeasurementStatus
import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.dsp.analysis.ValidityFlag
import de.sprobst.laermwerk.service.MeasurementRequest
import de.sprobst.laermwerk.ui.help.helpTextRes
import de.sprobst.laermwerk.ui.common.HaTexts
import de.sprobst.laermwerk.ui.common.deltaHeadline
import de.sprobst.laermwerk.ui.common.labelRes
import de.sprobst.laermwerk.ui.nav.AppScaffold
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.GERMANY)

/** Result of one measurement: loaded from Room by [ResultViewModel]. */
@Composable
fun ResultScreen(
    viewModel: ResultViewModel,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    onDiscarded: () -> Unit,
    onRepeat: (MeasurementRequest) -> Unit,
) {
    val state by viewModel.state.collectAsState()
    AppScaffold(title = stringResource(R.string.nav_result), onBack = onBack) { padding ->
        when (val s = state) {
            ResultUiState.Loading -> CenteredMessage(padding, loading = true, text = stringResource(R.string.result_loading))
            ResultUiState.NotFound -> CenteredMessage(padding, loading = false, text = stringResource(R.string.result_not_found))
            is ResultUiState.Loaded -> ResultContent(
                measurement = s.measurement,
                placeName = s.placeName,
                floorZ = s.floorZ,
                delta = s.delta,
                onNotes = { position, note -> viewModel.updateNotes(position, note) },
                onSave = { viewModel.save(onSaved) },
                onDiscard = { viewModel.discard(onDiscarded) },
                onRepeat = { viewModel.repeat(onRepeat) },
                modifier = Modifier.padding(padding),
            )
        }
    }
}

@Composable
private fun CenteredMessage(padding: PaddingValues, loading: Boolean, text: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (loading) CircularProgressIndicator()
        Text(text)
    }
}

/**
 * Stateless result layout. Rejected measurements show the error and no save button;
 * everything else shows values, validity hints and the third-octave spectrum.
 */
@Composable
fun ResultContent(
    measurement: Measurement,
    placeName: String,
    floorZ: DoubleArray?,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    onRepeat: () -> Unit,
    modifier: Modifier = Modifier,
    /** Difference to "Aus" at the same place (headline); null = none available. */
    delta: Delta? = null,
    /** Stores the position and general note. */
    onNotes: (String?, String?) -> Unit = { _, _ -> },
) {
    val m = measurement
    val rejected = ResultModel.isRejected(m)
    val isDraft = m.status == MeasurementStatus.DRAFT
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(
                R.string.result_header,
                DATE_FORMAT.format(Instant.ofEpochMilli(m.startedAt).atZone(ZoneId.systemDefault())),
                placeName,
                stringResource(levelLabelRes(m.levelChosen)),
            ),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            stringResource(if (isDraft) R.string.result_draft else R.string.result_saved),
            style = MaterialTheme.typography.bodySmall,
        )

        if (rejected) {
            RejectedBanner(m)
        } else {
            DeltaHeadline(m, delta)
            Values(m)
            WarningBanners(m)
            Spectrum(m, floorZ)
            ResultModel.peakHint(m)?.let { (hz, prom) ->
                Text(
                    stringResource(R.string.result_peak, ResultModel.formatHz(hz), ResultModel.format(prom)),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            ResultModel.tonalBandLabels(m).takeIf { it.isNotEmpty() }?.let { bands ->
                Text(
                    stringResource(R.string.result_tonal_bands, bands.joinToString(", ")),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        HaSection(m)
        Details(m)

        var positionNote by rememberSaveable(m.id) { mutableStateOf(m.positionNote.orEmpty()) }
        var note by rememberSaveable(m.id) { mutableStateOf(m.note.orEmpty()) }
        val notesChanged = positionNote != m.positionNote.orEmpty() || note != m.note.orEmpty()
        HorizontalDivider()
        Text(stringResource(R.string.result_notes_title), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = positionNote,
            onValueChange = { positionNote = it },
            label = { Text(stringResource(R.string.result_position_note)) },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text(stringResource(R.string.result_note)) },
            modifier = Modifier.fillMaxWidth(),
        )
        if (notesChanged && !isDraft) {
            TextButton(onClick = { onNotes(positionNote, note) }) { Text(stringResource(R.string.result_notes_save)) }
        }

        HorizontalDivider()
        if (isDraft && !rejected) {
            Button(
                onClick = {
                    onNotes(positionNote, note) // notes are stored together with the confirmation
                    onSave()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.result_save))
            }
        }
        OutlinedButton(onClick = onRepeat, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.result_repeat))
        }
        OutlinedButton(onClick = onDiscard, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (isDraft) R.string.result_discard else R.string.result_delete))
        }
    }
}

/** Headline of the result: the difference to "Aus", or the hint that no comparison is possible yet. */
@Composable
private fun DeltaHeadline(m: Measurement, delta: Delta?) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when {
                delta != null -> {
                    Text(
                        deltaHeadline(delta),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        stringResource(R.string.home_delta_words, stringResource(delta.audibility.labelRes())),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                m.levelChosen == NoiseLevel.OFF ->
                    Text(stringResource(R.string.home_is_off_reference), style = MaterialTheme.typography.titleMedium)
                else -> Text(stringResource(R.string.home_delta_none), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun RejectedBanner(m: Measurement) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(R.string.result_rejected_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            ResultModel.rejectingFlags(m).forEach {
                Text(stringResource(it.helpTextRes()), color = MaterialTheme.colorScheme.onErrorContainer)
            }
            Text(stringResource(R.string.result_rejected_hint), color = MaterialTheme.colorScheme.onErrorContainer)
        }
    }
}

@Composable
private fun Values(m: Measurement) {
    val offset = m.calibrationOffsetDb
    val nearFloor = ResultModel.warningFlags(m).contains(ValidityFlag.NEAR_FLOOR)
    Text(
        stringResource(if (ResultModel.isCalibrated(m)) R.string.result_unit_calibrated else R.string.result_unit_relative),
        style = MaterialTheme.typography.bodyMedium,
    )
    val laeq = if (nearFloor) {
        ResultModel.nearFloorLimit(m)?.let { stringResource(R.string.result_upper_bound, ResultModel.format(it)) }
            ?: stringResource(R.string.result_upper_bound, ResultModel.formatLevel(m.laeqDbfs, offset))
    } else {
        ResultModel.formatLevel(m.laeqDbfs, offset)
    }
    ValueRow(R.string.result_laeq, laeq, large = true)
    if (nearFloor) {
        Text(stringResource(R.string.result_near_floor_note), style = MaterialTheme.typography.bodySmall)
    }
    ValueRow(R.string.result_lafmax, ResultModel.formatLevel(m.lafmaxDbfs, offset))
    ValueRow(R.string.result_lafmin, ResultModel.formatLevel(m.lafminDbfs, offset))
    ValueRow(R.string.result_l95, ResultModel.formatLevel(m.l95Dbfs, offset))
}

@Composable
private fun ValueRow(label: Int, value: String, large: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            stringResource(label),
            style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge,
        )
        Text(
            value,
            style = if (large) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
private fun WarningBanners(m: Measurement) {
    val warnings = ResultModel.warningFlags(m)
    if (warnings.isEmpty()) return
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.result_warnings_title), style = MaterialTheme.typography.titleSmall)
            warnings.forEach { Text(stringResource(it.helpTextRes()), style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun Spectrum(m: Measurement, floorZ: DoubleArray?) {
    var aWeighted by rememberSaveable { mutableStateOf(false) }
    Text(stringResource(R.string.result_spectrum_title), style = MaterialTheme.typography.titleMedium)
    val spectrum = ResultModel.parseSpectrum(m.spectrumZJson)
    if (spectrum == null) {
        Text(stringResource(R.string.result_spectrum_empty))
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !aWeighted, onClick = { aWeighted = false }, label = { Text(stringResource(R.string.result_spectrum_z)) })
        FilterChip(selected = aWeighted, onClick = { aWeighted = true }, label = { Text(stringResource(R.string.result_spectrum_a)) })
    }
    val offset = m.calibrationOffsetDb ?: 0.0
    val levels = ResultModel.bandLevels(spectrum, aWeighted).map { it + offset }.toDoubleArray()
    SpectrumChart(levels = levels, nearFloor = ResultModel.nearFloorBands(spectrum, floorZ))
    Text(stringResource(R.string.result_spectrum_legend), style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun HaSection(m: Measurement) {
    Text(stringResource(R.string.result_ha_title), style = MaterialTheme.typography.titleMedium)
    val unknown = stringResource(R.string.result_value_unknown)
    if (m.haLevelStart == null && m.haLevelEnd == null && m.relVentStart == null && m.bypassStart == null) {
        Text(stringResource(R.string.result_ha_none, stringResource(HaTexts.haStatus(m.haStatus))))
        return
    }
    Text(stringResource(R.string.result_ha_level, m.haLevelStart ?: unknown, m.haLevelEnd ?: unknown))
    Text(
        stringResource(
            R.string.result_ha_vent,
            m.relVentStart?.let { ResultModel.format(it) } ?: unknown,
            m.relVentEnd?.let { ResultModel.format(it) } ?: unknown,
        ),
    )
    Text(
        stringResource(
            R.string.result_ha_bypass,
            m.bypassStart?.let { bypassText(it) } ?: unknown,
            m.bypassEnd?.let { bypassText(it) } ?: unknown,
        ),
    )
}

@Composable
private fun bypassText(on: Boolean): String =
    stringResource(if (on) R.string.result_bypass_on else R.string.result_bypass_off)

@Composable
private fun Details(m: Measurement) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) {
        Text(stringResource(if (expanded) R.string.result_details_hide else R.string.result_details_show))
    }
    if (expanded) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.result_detail_source, m.audioSource))
            Text(stringResource(R.string.result_detail_format, m.sampleRate, m.encoding, m.effectiveBits))
            Text(stringResource(R.string.result_detail_duration, ResultModel.format(m.durationS)))
            Text(stringResource(R.string.result_detail_effects, m.effectsJson))
            Text(stringResource(R.string.result_detail_device, m.deviceModel, m.appVersion))
        }
    }
}

internal fun levelLabelRes(level: NoiseLevel): Int = when (level) {
    NoiseLevel.OFF -> R.string.level_off
    NoiseLevel.REDUCED -> R.string.level_reduced
    NoiseLevel.NORMAL -> R.string.level_normal
    NoiseLevel.PARTY -> R.string.level_party
}
