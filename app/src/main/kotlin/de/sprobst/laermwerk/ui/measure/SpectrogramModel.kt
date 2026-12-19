package de.sprobst.laermwerk.ui.measure

import androidx.compose.ui.graphics.Color

/** Pure mapping of live spectrogram levels to colour fractions and colours (unit-testable). */
object SpectrogramModel {
    /** Dynamic range shown below the loudest cell of the visible window. */
    const val RANGE_DB = 60.0

    /**
     * Fraction 0..1 of a level within [RANGE_DB] below [peak]; 0 for -Infinity/NaN and everything
     * below the range, 1 at or above the peak.
     */
    fun fraction(level: Float, peak: Float): Float {
        if (!level.isFinite() || !peak.isFinite()) return 0f
        return ((level - (peak - RANGE_DB)) / RANGE_DB).toFloat().coerceIn(0f, 1f)
    }

    /** Loudest finite level of [bands] over all [columns], or null if there is none. */
    fun peak(columns: List<FloatArray>, bands: IntRange): Float? {
        var best = Float.NEGATIVE_INFINITY
        for (col in columns) for (b in bands) if (b < col.size && col[b].isFinite() && col[b] > best) best = col[b]
        return best.takeIf { it.isFinite() }
    }

    private val stops = listOf(
        0.00f to Color(0xFF0A0A28),
        0.33f to Color(0xFF6E1E8C),
        0.66f to Color(0xFFF0781E),
        1.00f to Color(0xFFFFF082),
    )

    /** Dark navy (quiet) -> purple -> orange -> yellow (loud). */
    fun color(fraction: Float): Color {
        val f = fraction.coerceIn(0f, 1f)
        val i = stops.indexOfLast { it.first <= f }.coerceAtMost(stops.size - 2)
        val (f0, c0) = stops[i]
        val (f1, c1) = stops[i + 1]
        val t = (f - f0) / (f1 - f0)
        return Color(
            red = c0.red + (c1.red - c0.red) * t,
            green = c0.green + (c1.green - c0.green) * t,
            blue = c0.blue + (c1.blue - c0.blue) * t,
        )
    }
}
