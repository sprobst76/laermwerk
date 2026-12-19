package de.sprobst.laermwerk.ui.measure

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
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
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Third-octave bar chart (31.5 Hz .. 8 kHz) on a Compose Canvas.
 * Bands below 100 Hz are hatched, bands near the system floor are grey, missing bands stay empty.
 *
 * @param levels band levels for all [ThirdOctaveBands.COUNT] bands (dB, -Infinity/NaN = no energy).
 * @param nearFloor same length; true for bands that are less than 3 dB above the floor band.
 */
@Composable
fun SpectrumChart(
    levels: DoubleArray,
    nearFloor: BooleanArray,
    modifier: Modifier = Modifier,
) {
    val barColor = MaterialTheme.colorScheme.primary
    val floorColor = Color.Gray.copy(alpha = 0.55f)
    val hatchColor = MaterialTheme.colorScheme.onPrimary
    val axisColor = MaterialTheme.colorScheme.outline
    val textColor = MaterialTheme.colorScheme.onSurface
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 10.sp, color = textColor)
    val description = stringResource(R.string.result_spectrum_description)
    val range = ResultModel.axisRange(levels)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(220.dp)
            .semantics { contentDescription = description },
    ) {
        val left = 34.dp.toPx()
        val bottom = size.height - 16.dp.toPx()
        val top = 4.dp.toPx()
        val plotW = size.width - left
        val plotH = bottom - top
        drawLine(axisColor, Offset(left, bottom), Offset(size.width, bottom), strokeWidth = 1.dp.toPx())
        drawLine(axisColor, Offset(left, top), Offset(left, bottom), strokeWidth = 1.dp.toPx())
        if (range == null) return@Canvas
        val (lo, hi) = range

        // Y ticks at multiples of 10 dB.
        var tick = ceil(lo / 10.0) * 10.0
        while (tick <= floor(hi / 10.0) * 10.0 + 1e-9) {
            val y = bottom - ((tick - lo) / (hi - lo) * plotH).toFloat()
            drawLine(axisColor.copy(alpha = 0.3f), Offset(left, y), Offset(size.width, y), strokeWidth = 0.5.dp.toPx())
            val label = tick.roundToInt().toString()
            val m = measurer.measure(label, labelStyle)
            drawText(m, topLeft = Offset(left - m.size.width - 3.dp.toPx(), y - m.size.height / 2f))
            tick += 10.0
        }

        val bands = ResultModel.DISPLAY_BANDS
        val slot = plotW / (bands.last - bands.first + 1)
        val gap = slot * 0.15f
        bands.forEachIndexed { pos, band ->
            val x = left + pos * slot + gap / 2
            val w = slot - gap
            val v = levels[band]
            if (v.isFinite()) {
                val h = (((v - lo) / (hi - lo)).coerceIn(0.0, 1.0) * plotH).toFloat()
                val color = if (nearFloor.getOrElse(band) { false }) floorColor else barColor
                drawRect(color, Offset(x, bottom - h), Size(w, h))
                if (ResultModel.isUncertainBand(band) && h > 0f) {
                    clipRect(x, bottom - h, x + w, bottom) {
                        val step = 5.dp.toPx()
                        var sx = x - h
                        while (sx < x + w) {
                            drawLine(hatchColor, Offset(sx, bottom), Offset(sx + h, bottom - h), strokeWidth = 1.dp.toPx())
                            sx += step
                        }
                    }
                }
            }
            if (band in X_LABEL_BANDS) {
                val m = measurer.measure(ThirdOctaveBands.nominalNames[band], labelStyle)
                drawText(m, topLeft = Offset(x + w / 2 - m.size.width / 2f, bottom + 2.dp.toPx()))
            }
        }
    }
}

/** Bands that get an x-axis label: 31.5, 63, 125, 250, 500, 1k, 2k, 4k, 8k. */
private val X_LABEL_BANDS = setOf(1, 4, 7, 10, 13, 16, 19, 22, 25)
