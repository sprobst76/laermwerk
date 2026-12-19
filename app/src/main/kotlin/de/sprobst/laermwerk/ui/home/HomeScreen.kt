package de.sprobst.laermwerk.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.sprobst.laermwerk.R
import de.sprobst.laermwerk.ui.measure.ResultModel
import de.sprobst.laermwerk.ui.nav.AppScaffold
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.GERMANY)

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onMeasure: () -> Unit,
    /** One tap: stores a "too loud" mark right away (details can be added later in the list). */
    onLoudMark: () -> Unit,
    onCompare: () -> Unit,
    onOpenResult: (Long) -> Unit,
    onSettings: () -> Unit,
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
) {
    val recent by viewModel.recent.collectAsState()
    val draftCount by viewModel.draftCount.collectAsState()
    AppScaffold(title = stringResource(R.string.app_name), onBack = null) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (draftCount > 0) {
                Card(onClick = onDrafts, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        if (draftCount == 1) {
                            stringResource(R.string.home_drafts_one)
                        } else {
                            stringResource(R.string.home_drafts, draftCount)
                        },
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            Button(onClick = onMeasure, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.home_measure))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onLoudMark, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.home_loud_mark))
                }
                OutlinedButton(onClick = onCompare, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.home_compare))
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onSettings) { Text(stringResource(R.string.nav_settings)) }
                TextButton(onClick = onLoudMarkList) { Text(stringResource(R.string.home_loud_list)) }
                TextButton(onClick = onCalibration) { Text(stringResource(R.string.home_calibration)) }
                TextButton(onClick = onHelp) { Text(stringResource(R.string.nav_help)) }
                TextButton(onClick = onExport) { Text(stringResource(R.string.home_export)) }
                TextButton(onClick = onSaveDownloads) { Text(stringResource(R.string.home_export_downloads)) }
            }
            Text(stringResource(R.string.home_recent), style = MaterialTheme.typography.titleMedium)
            if (recent.isEmpty()) {
                Text(stringResource(R.string.home_recent_empty), style = MaterialTheme.typography.bodyMedium)
            } else {
                LazyColumn {
                    items(recent, key = { it.id }) { item ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenResult(item.id) }
                                .padding(vertical = 10.dp),
                        ) {
                            Text(
                                stringResource(
                                    if (item.calibrationOffsetDb != null) {
                                        R.string.home_recent_item
                                    } else {
                                        R.string.home_recent_item_relative
                                    },
                                    DATE_FORMAT.format(Instant.ofEpochMilli(item.startedAt).atZone(ZoneId.systemDefault())),
                                    item.placeName,
                                    ResultModel.formatLevel(item.laeqDbfs, item.calibrationOffsetDb),
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}
