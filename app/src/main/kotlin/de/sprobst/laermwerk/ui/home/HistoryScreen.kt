package de.sprobst.laermwerk.ui.home

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.sprobst.laermwerk.R
import de.sprobst.laermwerk.ui.nav.AppScaffold

/** All saved measurements, newest first (F6): old measurements stay reachable in the app. */
@Composable
fun HistoryScreen(
    viewModel: HomeViewModel,
    onBack: () -> Unit,
    onOpenResult: (Long) -> Unit,
) {
    val history by viewModel.history.collectAsState()
    AppScaffold(title = stringResource(R.string.home_history_title), onBack = onBack) { padding ->
        if (history.isEmpty()) {
            Text(
                stringResource(R.string.home_history_empty),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(padding).padding(16.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            ) {
                items(history, key = { it.id }) { item ->
                    HistoryRow(item, onOpenResult)
                    HorizontalDivider()
                }
            }
        }
    }
}
