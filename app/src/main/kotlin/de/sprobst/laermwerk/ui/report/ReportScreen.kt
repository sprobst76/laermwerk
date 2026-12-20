package de.sprobst.laermwerk.ui.report

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import de.sprobst.laermwerk.R
import de.sprobst.laermwerk.report.Report
import de.sprobst.laermwerk.report.ReportModel
import de.sprobst.laermwerk.ui.nav.AppScaffold

/** Report preview (summary from [ReportModel]) and the save button; [onSave] renders and stores the PDF. */
@Composable
fun ReportScreen(
    viewModel: ReportViewModel,
    onBack: () -> Unit,
    onSave: (Report) -> Unit,
) {
    val state by viewModel.state.collectAsState()
    var title by rememberSaveable { mutableStateOf("Wohnung") }
    AppScaffold(title = stringResource(R.string.report_title), onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val input = state.input
            if (input == null) {
                if (state.loaded) Text(stringResource(R.string.report_empty), style = MaterialTheme.typography.bodyLarge)
                return@Column
            }
            val report = ReportModel.build(input.copy(title = title.trim().ifEmpty { "Wohnung" }))
            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(TITLE_MAX) },
                label = { Text(stringResource(R.string.report_name_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            report.provisional?.let {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(it, modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error)
                }
            }
            Text(report.period, style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.report_tier, report.tier.label), style = MaterialTheme.typography.titleMedium)
            report.places.forEach { p ->
                Text(p.sentence, style = MaterialTheme.typography.bodyLarge)
            }
            report.mandatory.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
            Text(stringResource(R.string.report_privacy), style = MaterialTheme.typography.bodySmall)
            Button(
                onClick = { onSave(report) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) { Text(stringResource(R.string.report_save)) }
        }
    }
}

private const val TITLE_MAX = 60
