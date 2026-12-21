package de.sprobst.laermwerk.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.sprobst.laermwerk.R
import de.sprobst.laermwerk.ui.common.deltaHeadline
import de.sprobst.laermwerk.ui.common.labelRes
import de.sprobst.laermwerk.ui.measure.Delta
import de.sprobst.laermwerk.ui.measure.ResultModel
import de.sprobst.laermwerk.ui.nav.AppScaffold
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.GERMANY)

private fun formatTime(millis: Long): String =
    DATE_FORMAT.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onMeasure: () -> Unit,
    /** One tap: stores a "too loud" mark right away (details can be added later in the list). */
    onLoudMark: () -> Unit,
    onCompare: () -> Unit,
    onOpenResult: (Long) -> Unit,
    onSettings: () -> Unit,
    onReport: () -> Unit = {},
    onChanges: () -> Unit = {},
    onHelp: () -> Unit,
    onCalibration: () -> Unit = {},
    /** CSV/JSON export of all data through the share sheet (spec 3.4). */
    onExport: () -> Unit = {},
    /** Saves the same export files to Download/Laermwerk (for devices where the share sheet is blocked). */
    onSaveDownloads: () -> Unit = {},
    /** Opens the list of unconfirmed measurements. */
    onDrafts: () -> Unit = {},
    /** Opens the list of "too loud" marks, where details can be added afterwards. */
    onLoudMarkList: () -> Unit = {},
    /** Opens the complete history of saved measurements. */
    onHistory: () -> Unit = {},
    /** K2: starts a guided series, or continues the running one when [runningSeries] is true. */
    onSeries: () -> Unit = {},
    runningSeries: Boolean = false,
) {
    val recent by viewModel.recent.collectAsState()
    val draftCount by viewModel.draftCount.collectAsState()
    var menuOpen by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    AppScaffold(
        title = stringResource(R.string.app_name),
        onBack = null,
        actions = {
            TextButton(onClick = { menuOpen = true }) { Text(stringResource(R.string.home_more)) }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                val entries = listOf(
                    R.string.home_compare to onCompare,
                    R.string.home_report to onReport,
                    R.string.home_changes to onChanges,
                    R.string.home_loud_list to onLoudMarkList,
                    R.string.nav_settings to onSettings,
                    R.string.home_calibration to onCalibration,
                    R.string.nav_help to onHelp,
                    R.string.home_export to onExport,
                    R.string.home_export_downloads to onSaveDownloads,
                )
                entries.forEach { (label, action) ->
                    DropdownMenuItem(
                        text = { Text(stringResource(label)) },
                        onClick = {
                            menuOpen = false
                            action()
                        },
                    )
                }
            }
        },
    ) { padding ->
        // One scrolling list: nothing is cut off on small screens or in landscape.
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { StatusCard(recent.firstOrNull(), onOpenResult) }
            item {
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLoudMark()
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 88.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                ) {
                    Text(stringResource(R.string.home_loud_mark), style = MaterialTheme.typography.headlineSmall)
                }
            }
            item {
                Button(onClick = onMeasure, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) {
                    Text(stringResource(R.string.home_measure_start), style = MaterialTheme.typography.titleLarge)
                }
            }
            item {
                OutlinedButton(onClick = onSeries, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text(stringResource(if (runningSeries) R.string.home_series_resume else R.string.home_series_start))
                }
            }
            if (draftCount > 0) {
                item {
                    TextButton(onClick = onDrafts, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            if (draftCount == 1) {
                                stringResource(R.string.home_drafts_one)
                            } else {
                                stringResource(R.string.home_drafts, draftCount)
                            },
                        )
                    }
                }
            }
            item { Text(stringResource(R.string.home_history_title), style = MaterialTheme.typography.titleMedium) }
            if (recent.isEmpty()) {
                item { Text(stringResource(R.string.home_empty_hint), style = MaterialTheme.typography.bodyMedium) }
            } else {
                items(recent, key = { it.id }) { item ->
                    HistoryRow(item, onOpenResult)
                    HorizontalDivider()
                }
                if (recent.size >= HomeViewModel.RECENT_LIMIT) {
                    item {
                        TextButton(onClick = onHistory, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.home_history_all))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusCard(item: RecentMeasurement?, onOpenResult: (Long) -> Unit) {
    if (item == null) return
    Card(
        onClick = { onOpenResult(item.id) },
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.home_status_title), style = MaterialTheme.typography.labelLarge)
            Text(
                stringResource(R.string.home_place_level, item.placeName, stringResource(item.level.labelRes())),
                style = MaterialTheme.typography.titleMedium,
            )
            val delta = item.delta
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
                item.level == de.sprobst.laermwerk.data.NoiseLevel.OFF ->
                    Text(stringResource(R.string.home_is_off_reference), style = MaterialTheme.typography.titleMedium)
                else -> Text(stringResource(R.string.home_delta_none), style = MaterialTheme.typography.bodyMedium)
            }
            Text(formatTime(item.startedAt), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun HistoryRow(item: RecentMeasurement, onOpenResult: (Long) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenResult(item.id) }
            .heightIn(min = 56.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.home_place_level, item.placeName, stringResource(item.level.labelRes())),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                stringResource(
                    if (item.calibrationOffsetDb != null) {
                        R.string.home_history_detail
                    } else {
                        R.string.home_history_detail_relative
                    },
                    formatTime(item.startedAt),
                    ResultModel.formatLevel(item.laeqDbfs, item.calibrationOffsetDb),
                ),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        item.delta?.let {
            Text(deltaHeadline(it), style = MaterialTheme.typography.titleSmall)
        }
    }
}
