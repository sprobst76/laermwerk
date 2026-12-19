package de.sprobst.laermwerk.ui.compare

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.sprobst.laermwerk.R
import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.dsp.analysis.Audibility
import de.sprobst.laermwerk.dsp.analysis.Correction
import de.sprobst.laermwerk.ui.measure.ResultModel
import de.sprobst.laermwerk.ui.measure.levelLabelRes
import de.sprobst.laermwerk.ui.nav.AppScaffold

/** Comparison of places and levels: table cards plus bar chart, with a per-level quick view. */
@Composable
fun CompareScreen(viewModel: CompareViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsState()
    AppScaffold(title = stringResource(R.string.nav_compare), onBack = onBack) { padding ->
        CompareContent(
            state = state,
            onSelectLevel = viewModel::selectLevel,
            modifier = Modifier.padding(padding),
        )
    }
}

/** Stateless layout of the comparison screen. */
@Composable
fun CompareContent(
    state: CompareUiState,
    onSelectLevel: (NoiseLevel?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            FilterChip(
                selected = state.selectedLevel == null,
                onClick = { onSelectLevel(null) },
                label = { Text(stringResource(R.string.compare_filter_all)) },
            )
            NoiseLevel.entries.forEach { level ->
                FilterChip(
                    selected = state.selectedLevel == level,
                    onClick = { onSelectLevel(level) },
                    label = { Text(stringResource(levelLabelRes(level))) },
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        state.selectedLevel?.let {
            Text(
                stringResource(R.string.compare_level_title, stringResource(levelLabelRes(it))),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        if (state.rows.isEmpty()) {
            Text(stringResource(R.string.compare_empty))
        } else {
            if (state.rows.any { !it.calibrated }) {
                Text(stringResource(R.string.compare_relative), style = MaterialTheme.typography.bodySmall)
            }
            CompareBars(state.rows)
            state.rows.forEach { CompareRowCard(it) }
        }
    }
}

/** Horizontal bars of the group means, one per row; upper bounds are drawn lighter. */
@Composable
private fun CompareBars(rows: List<CompareRow>) {
    val barColor = MaterialTheme.colorScheme.primary
    val boundColor = barColor.copy(alpha = 0.4f)
    val description = stringResource(R.string.compare_chart_description)
    val lo = rows.minOf { it.mean } - 5.0
    val hi = rows.maxOf { it.mean }
    Column(modifier = Modifier.semantics { contentDescription = description }) {
        rows.forEach { row ->
            val title = stringResource(
                R.string.compare_row_title,
                row.placeName,
                stringResource(levelLabelRes(row.level)),
            )
            Text(title, style = MaterialTheme.typography.labelMedium)
            Canvas(modifier = Modifier.fillMaxWidth().height(14.dp)) {
                val fraction = if (hi > lo) ((row.mean - lo) / (hi - lo)).toFloat() else 1f
                drawRect(
                    color = if (row.upperBound) boundColor else barColor,
                    topLeft = Offset.Zero,
                    size = Size(size.width * fraction.coerceIn(0.02f, 1f), size.height),
                )
            }
        }
    }
}

@Composable
private fun CompareRowCard(row: CompareRow) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(
                    R.string.compare_row_title,
                    row.placeName,
                    stringResource(levelLabelRes(row.level)),
                ),
                style = MaterialTheme.typography.titleSmall,
            )
            val mean = ResultModel.format(row.mean)
            Text(
                if (row.upperBound) {
                    stringResource(R.string.compare_mean_upper, mean)
                } else {
                    stringResource(R.string.compare_mean, mean)
                },
            )
            Text(stringResource(R.string.compare_spread, ResultModel.format(row.stdDev), row.n))
            if (row.fewRepetitions) {
                Text(
                    stringResource(R.string.compare_few_repetitions),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (row.level != NoiseLevel.OFF) ComparisonLines(row)
        }
    }
}

@Composable
private fun ComparisonLines(row: CompareRow) {
    val comparison = row.comparison
    val background = row.background
    if (comparison == null || background == null) {
        Text(stringResource(R.string.compare_no_background), style = MaterialTheme.typography.bodySmall)
        return
    }
    Text(
        stringResource(
            R.string.compare_background_row,
            ResultModel.format(background.mean),
            background.n,
        ),
        style = MaterialTheme.typography.bodySmall,
    )
    if (background.stale) {
        Text(
            stringResource(R.string.compare_background_stale),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
        )
    }
    val delta = ResultModel.format(comparison.deltaL)
    Text(
        when (comparison.bound) {
            Bound.EXACT -> stringResource(R.string.compare_delta, delta)
            Bound.AT_MOST -> stringResource(R.string.compare_delta_at_most, delta)
            Bound.AT_LEAST -> stringResource(R.string.compare_delta_at_least, delta)
        },
    )
    // Device share and audibility only make sense when the total level is exact.
    if (comparison.bound != Bound.AT_MOST) {
        Text(deviceShareText(comparison.correction))
        Text(stringResource(audibilityRes(comparison.audibility)))
    }
    Text(
        if (comparison.robust) {
            stringResource(R.string.compare_robust)
        } else {
            stringResource(R.string.compare_not_robust)
        },
        style = MaterialTheme.typography.labelMedium,
    )
}

@Composable
private fun deviceShareText(correction: Correction): String = when (correction) {
    is Correction.NotDeterminable ->
        stringResource(R.string.compare_device_not_determinable, ResultModel.format(correction.upperBound))
    is Correction.Corrected ->
        stringResource(R.string.compare_device_corrected, ResultModel.format(correction.lDev))
    is Correction.Negligible ->
        stringResource(R.string.compare_device_negligible, ResultModel.format(correction.lTot))
}

internal fun audibilityRes(audibility: Audibility): Int = when (audibility) {
    Audibility.NOT_PERCEPTIBLE -> R.string.compare_audibility_none
    Audibility.PERCEPTIBLE -> R.string.compare_audibility_perceptible
    Audibility.CLEARLY -> R.string.compare_audibility_clearly
    Audibility.DOMINANT -> R.string.compare_audibility_dominant
}
