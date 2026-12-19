package de.sprobst.laermwerk.ui.loudmark

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import de.sprobst.laermwerk.R
import de.sprobst.laermwerk.data.Place
import de.sprobst.laermwerk.ui.common.HaTexts
import de.sprobst.laermwerk.ui.nav.AppScaffold
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.GERMANY)

/** "Zu laut" screen: button for a new mark (opens a dialog) and the list of existing marks. */
@Composable
fun LoudMarkScreen(
    viewModel: LoudMarkViewModel,
    onBack: () -> Unit,
) {
    val items by viewModel.items.collectAsState()
    val places by viewModel.places.collectAsState()
    val webhookResult by viewModel.webhookResult.collectAsState()
    var dialogOpen by remember { mutableStateOf(false) }

    AppScaffold(title = stringResource(R.string.nav_loud_mark), onBack = onBack) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Button(onClick = { dialogOpen = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.loud_add))
            }
            webhookResult?.let { Text(stringResource(HaTexts.webhookResult(it)), style = MaterialTheme.typography.bodyMedium) }
            Text(stringResource(R.string.loud_list_title), style = MaterialTheme.typography.titleMedium)
            if (items.isEmpty()) {
                Text(stringResource(R.string.loud_empty), style = MaterialTheme.typography.bodyMedium)
            } else {
                LazyColumn {
                    items(items, key = { it.id }) { item ->
                        LoudMarkRow(item)
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    if (dialogOpen) {
        LoudMarkDialog(
            places = places,
            onDismiss = { dialogOpen = false },
            onSave = { placeId, rating, note ->
                viewModel.save(placeId, rating, note)
                dialogOpen = false
            },
        )
    }
}

@Composable
private fun LoudMarkRow(item: LoudMarkItem) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        val time = DATE_FORMAT.format(Instant.ofEpochMilli(item.at).atZone(ZoneId.systemDefault()))
        Text(
            stringResource(
                R.string.loud_item_title,
                time,
                item.placeName ?: stringResource(R.string.loud_no_place),
            ),
            style = MaterialTheme.typography.bodyLarge,
        )
        item.rating?.let { rating ->
            Text(stringResource(R.string.loud_item_rating, rating), style = MaterialTheme.typography.bodyMedium)
        }
        item.note?.let { note ->
            Text(note, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Optional place, rating and note. Nothing is required; the timestamp is set on save. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LoudMarkDialog(
    places: List<Place>,
    onDismiss: () -> Unit,
    onSave: (placeId: Long?, rating: Int?, note: String?) -> Unit,
) {
    var placeId by remember { mutableStateOf<Long?>(null) }
    var rating by remember { mutableStateOf<Int?>(null) }
    var note by remember { mutableStateOf("") }

    // Edge-to-edge dialog window + imePadding: the surface shrinks above the keyboard, the form
    // scrolls and the buttons stay reachable (F3).
    BasicAlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(decorFitsSystemWindows = false),
    ) {
        Box(modifier = Modifier.fillMaxSize().imePadding().safeDrawingPadding().padding(16.dp), contentAlignment = Alignment.Center) {
            Surface(
                shape = AlertDialogDefaults.shape,
                color = AlertDialogDefaults.containerColor,
                tonalElevation = AlertDialogDefaults.TonalElevation,
            ) {
                Column(modifier = Modifier.padding(24.dp)) {
                    Text(stringResource(R.string.loud_add), style = MaterialTheme.typography.headlineSmall)
                    Column(
                        modifier = Modifier.weight(1f, fill = false).padding(top = 16.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(stringResource(R.string.loud_place), style = MaterialTheme.typography.titleSmall)
                        ChoiceRow(
                            label = stringResource(R.string.loud_place_none),
                            selected = placeId == null,
                            onSelect = { placeId = null },
                        )
                        places.forEach { place ->
                            ChoiceRow(
                                label = place.name,
                                selected = placeId == place.id,
                                onSelect = { placeId = place.id },
                            )
                        }

                        Text(stringResource(R.string.loud_rating), style = MaterialTheme.typography.titleSmall)
                        ChoiceRow(
                            label = stringResource(R.string.loud_rating_none),
                            selected = rating == null,
                            onSelect = { rating = null },
                        )
                        LoudMarkViewModel.RATING_RANGE.forEach { value ->
                            ChoiceRow(
                                label = value.toString(),
                                selected = rating == value,
                                onSelect = { rating = value },
                            )
                        }

                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it },
                            label = { Text(stringResource(R.string.loud_note)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = onDismiss) { Text(stringResource(R.string.loud_cancel)) }
                        TextButton(onClick = { onSave(placeId, rating, note) }) {
                            Text(stringResource(R.string.loud_save))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, modifier = Modifier.padding(start = 8.dp))
    }
}
