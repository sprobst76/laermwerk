package de.sprobst.laermwerk.ui.report

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.sprobst.laermwerk.R
import de.sprobst.laermwerk.report.Report
import de.sprobst.laermwerk.report.ReportModel
import de.sprobst.laermwerk.report.ReportRenderer
import de.sprobst.laermwerk.ui.nav.AppScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
            // The preview is the real PDF, rendered page by page, so what you see is what gets saved.
            val context = LocalContext.current
            val pages by produceState<Result<List<Bitmap>>?>(initialValue = null, report) {
                value = withContext(Dispatchers.Default) {
                    runCatching { ReportPreview.pages(context, ReportRenderer.render(report)) }
                }
            }
            val rendered = pages
            when {
                rendered == null -> CircularProgressIndicator()
                rendered.isFailure -> Text(
                    stringResource(R.string.report_preview_failed),
                    color = MaterialTheme.colorScheme.error,
                )
                else -> rendered.getOrThrow().let { shown -> shown.forEachIndexed { i, bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = stringResource(R.string.report_page_desc, i + 1, shown.size),
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    )
                } }
            }
            Text(stringResource(R.string.report_privacy), style = MaterialTheme.typography.bodySmall)
            Button(
                onClick = { onSave(report) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) { Text(stringResource(R.string.report_save)) }
        }
    }
}

private const val TITLE_MAX = 60
