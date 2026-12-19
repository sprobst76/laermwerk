package de.sprobst.laermwerk.ui.measure

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.sprobst.laermwerk.R
import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.ui.nav.AppScaffold

@Composable
fun MeasureSetupScreen(
    viewModel: MeasureSetupViewModel,
    onBack: () -> Unit,
    onStart: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    AppScaffold(title = stringResource(R.string.setup_title), onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.setup_place), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.places.forEach { place ->
                    FilterChip(
                        selected = place.id == state.selectedPlaceId,
                        onClick = { viewModel.selectPlace(place.id) },
                        label = { Text(place.name) },
                    )
                }
            }

            Text(stringResource(R.string.setup_level), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.useHa,
                    onClick = { viewModel.selectHaLevel() },
                    enabled = state.haLookup == HaLevelLookup.AVAILABLE,
                    label = { Text(stringResource(R.string.setup_level_ha)) },
                )
                NoiseLevel.entries.forEach { level ->
                    FilterChip(
                        selected = !state.useHa && level == state.level,
                        onClick = { viewModel.selectLevel(level) },
                        label = { Text(stringResource(levelLabel(level))) },
                    )
                }
            }
            val haLevel = state.haLevel
            Text(
                when {
                    state.haLookup == HaLevelLookup.LOADING -> stringResource(R.string.setup_level_ha_loading)
                    haLevel != null ->
                        stringResource(R.string.setup_level_ha_current, stringResource(levelLabel(haLevel)))
                    else -> stringResource(R.string.setup_level_ha_hint)
                },
                style = MaterialTheme.typography.bodySmall,
            )

            Text(
                stringResource(R.string.setup_duration, formatDuration(viewModel.durationS)),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                stringResource(R.string.setup_countdown, viewModel.countdownS),
                style = MaterialTheme.typography.bodyMedium,
            )

            Button(
                onClick = onStart,
                enabled = state.canStart,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.setup_start))
            }
        }
    }
}

private fun levelLabel(level: NoiseLevel): Int = when (level) {
    NoiseLevel.OFF -> R.string.level_off
    NoiseLevel.REDUCED -> R.string.level_reduced
    NoiseLevel.NORMAL -> R.string.level_normal
    NoiseLevel.PARTY -> R.string.level_party
}

/** "120 s" becomes "2:00 min". */
internal fun formatDuration(seconds: Int): String =
    "%d:%02d min".format(seconds / 60, seconds % 60)
