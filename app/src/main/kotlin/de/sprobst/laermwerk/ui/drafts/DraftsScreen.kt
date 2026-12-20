package de.sprobst.laermwerk.ui.drafts

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.sprobst.laermwerk.R
import de.sprobst.laermwerk.data.MeasurementPurpose
import de.sprobst.laermwerk.ui.measure.ResultModel
import de.sprobst.laermwerk.ui.nav.AppScaffold
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.GERMANY)

@StringRes
internal fun purposeLabelRes(purpose: MeasurementPurpose): Int = when (purpose) {
    MeasurementPurpose.NORMAL -> R.string.purpose_normal
    MeasurementPurpose.FLOOR -> R.string.purpose_floor
    MeasurementPurpose.CALIBRATION -> R.string.purpose_calibration
    MeasurementPurpose.SPOT -> R.string.purpose_spot
}

/** Unconfirmed measurements: open (result or calibration screen, by purpose) or delete. */
@Composable
fun DraftsScreen(
    viewModel: DraftsViewModel,
    onBack: () -> Unit,
    onOpen: (DraftItem) -> Unit,
) {
    val drafts by viewModel.drafts.collectAsState()
    AppScaffold(title = stringResource(R.string.nav_drafts), onBack = onBack) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.drafts_intro), style = MaterialTheme.typography.bodyMedium)
            if (drafts.isEmpty()) {
                Text(stringResource(R.string.drafts_empty), style = MaterialTheme.typography.bodyLarge)
            } else {
                LazyColumn {
                    items(drafts, key = { it.id }) { item ->
                        DraftRow(item, onOpen = { onOpen(item) }, onDelete = { viewModel.delete(item.id) })
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun DraftRow(item: DraftItem, onOpen: () -> Unit, onDelete: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            val time = DATE_FORMAT.format(Instant.ofEpochMilli(item.startedAt).atZone(ZoneId.systemDefault()))
            Text(
                stringResource(R.string.drafts_item_title, time, item.placeName),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                stringResource(
                    R.string.drafts_item_detail,
                    stringResource(purposeLabelRes(item.purpose)),
                    ResultModel.formatLevel(item.laeqDbfs, item.calibrationOffsetDb),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        TextButton(onClick = onDelete) { Text(stringResource(R.string.drafts_delete)) }
    }
}
