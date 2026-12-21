package de.sprobst.laermwerk.ui.changes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.sprobst.laermwerk.R
import de.sprobst.laermwerk.data.Change
import de.sprobst.laermwerk.data.SeriesRepository
import de.sprobst.laermwerk.ui.nav.AppScaffold
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Dated changes to the installation (e.g. "Schalldämpfer eingebaut"); they split the time into before and after. */
class ChangesViewModel(private val repository: SeriesRepository) : ViewModel() {
    val changes: StateFlow<List<Change>> = repository.observeChanges()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** Stores a change dated now; blank text is ignored. Returns whether something was stored. */
    fun add(text: String): Boolean {
        if (text.isBlank()) return false
        viewModelScope.launch { repository.addChange(text) }
        return true
    }

    fun delete(change: Change) {
        viewModelScope.launch { repository.deleteChange(change) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

@Composable
fun ChangesScreen(viewModel: ChangesViewModel, onBack: () -> Unit) {
    val changes by viewModel.changes.collectAsState()
    var text by rememberSaveable { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<Change?>(null) }
    AppScaffold(title = stringResource(R.string.changes_title), onBack = onBack) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.changes_hint), style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(TEXT_MAX) },
                label = { Text(stringResource(R.string.changes_label)) },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { if (viewModel.add(text)) text = "" },
                enabled = text.isNotBlank(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.changes_add)) }
            if (changes.isEmpty()) {
                Text(stringResource(R.string.changes_empty), style = MaterialTheme.typography.bodyMedium)
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(changes.sortedByDescending { it.at }, key = { it.id }) { c ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(formatDate(c.at), style = MaterialTheme.typography.labelMedium)
                            Text(c.text, style = MaterialTheme.typography.bodyLarge)
                            TextButton(onClick = { pendingDelete = c }) {
                                Text(stringResource(R.string.history_delete))
                            }
                        }
                    }
                }
            }
        }
    }
    pendingDelete?.let { c ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.changes_delete_title)) },
            text = { Text(stringResource(R.string.changes_delete_text)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(c)
                    pendingDelete = null
                }) { Text(stringResource(R.string.history_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.history_cancel)) }
            },
        )
    }
}

private fun formatDate(ms: Long): String = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY).format(Date(ms))

private const val TEXT_MAX = 120
