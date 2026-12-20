package de.sprobst.laermwerk.ui.measure

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.sprobst.laermwerk.R
import de.sprobst.laermwerk.dsp.spectrum.ThirdOctaveBands
import de.sprobst.laermwerk.service.MeasurementController

/**
 * Scrolling third-octave spectrogram ("Soundteppich") of the last 30 s: time to the right (newest column
 * at the right edge), low frequencies at the bottom, colour = level relative to the loudest cell shown.
 * Relative only: the colours are not dB(A) values, even after calibration.
 */
@Composable
fun SpectrogramView(columns: List<FloatArray>, modifier: Modifier = Modifier) {
    val bands = ResultModel.DISPLAY_BANDS
    val measurer = rememberTextMeasurer()
    val labelColor = MaterialTheme.colorScheme.onSurface
    val labelStyle = TextStyle(fontSize = 10.sp, color = labelColor)
    val description = stringResource(R.string.spectrogram_description)
    val labelled = listOf(1, 7, 13, 19, 25) // 31.5, 125, 500, 2k, 8k (band index into ThirdOctaveBands)
    val maxColumns = MeasurementController.SPECTROGRAM_COLUMNS

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
                .semantics { contentDescription = description },
        ) {
            val left = 34.dp.toPx()
            val plotW = size.width - left
            val cellW = plotW / maxColumns
            val cellH = size.height / (bands.last - bands.first + 1)
            drawRect(SpectrogramModel.color(0f), topLeft = Offset(left, 0f), size = Size(plotW, size.height))
            val peak = SpectrogramModel.peak(columns, bands)
            if (peak != null) {
                val offsetCols = maxColumns - columns.size // newest column sits at the right edge
                columns.forEachIndexed { c, col ->
                    for (b in bands) {
                        if (b >= col.size) continue
                        val f = SpectrogramModel.fraction(col[b], peak)
                        if (f <= 0f) continue
                        drawRect(
                            SpectrogramModel.color(f),
                            topLeft = Offset(left + (offsetCols + c) * cellW, size.height - (b - bands.first + 1) * cellH),
                            size = Size(cellW + 0.5f, cellH + 0.5f),
                        )
                    }
                }
            }
            labelled.forEach { b ->
                val m = measurer.measure(ThirdOctaveBands.nominalNames[b], labelStyle)
                val y = size.height - (b - bands.first + 0.5f) * cellH - m.size.height / 2f
                drawText(m, topLeft = Offset(left - m.size.width - 3.dp.toPx(), y.coerceIn(0f, size.height - m.size.height)))
            }
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.spectrogram_time_axis), style = MaterialTheme.typography.bodySmall)
        }
        // Colour scale: quiet -> loud, relative to the loudest cell shown.
        Canvas(modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(8.dp)) {
            val steps = 48
            val w = size.width / steps
            for (i in 0 until steps) {
                drawRect(
                    SpectrogramModel.color(i / (steps - 1f)),
                    topLeft = Offset(i * w, 0f),
                    size = Size(w + 0.5f, size.height),
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.spectrogram_legend_quiet), style = MaterialTheme.typography.labelSmall)
            Text(stringResource(R.string.spectrogram_legend_loud), style = MaterialTheme.typography.labelSmall)
        }
    }
}
