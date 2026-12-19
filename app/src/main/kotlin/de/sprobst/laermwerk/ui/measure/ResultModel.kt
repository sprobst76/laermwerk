package de.sprobst.laermwerk.ui.measure

import de.sprobst.laermwerk.data.Measurement
import de.sprobst.laermwerk.dsp.analysis.Validity
import de.sprobst.laermwerk.dsp.analysis.ValidityFlag
import de.sprobst.laermwerk.dsp.spectrum.ThirdOctaveBands
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale
import kotlin.math.abs

/** Pure display logic of the result screen (no Android dependencies, unit-testable). */
object ResultModel {
    /** Placeholder for values that are missing, NaN or infinite. */
    const val DASH = "–"

    /** Shown band range: 31.5 Hz .. 8 kHz (plan C6) as indices into the 25 Hz..10 kHz bands. */
    val DISPLAY_BANDS: IntRange = 1..25

    /** Bands below this frequency are marked as uncertain (plan C6). */
    const val UNCERTAIN_BELOW_HZ = 100.0

    /** Band minus floor band below this value counts as "near floor" (plan 2.4.6). */
    const val NEAR_FLOOR_DB = 3.0

    /** dBFS value plus optional calibration offset; null if not finite. */
    fun level(dbfs: Double, offsetDb: Double?): Double? =
        (dbfs + (offsetDb ?: 0.0)).takeIf { it.isFinite() }

    /** One decimal with decimal comma, or [DASH] for missing/non-finite values. */
    fun format(value: Double?): String =
        if (value == null || !value.isFinite()) DASH else String.format(Locale.GERMANY, "%.1f", value)

    /** Formats a raw dBFS level with the offset applied, [DASH] if not finite. */
    fun formatLevel(dbfs: Double, offsetDb: Double?): String = format(level(dbfs, offsetDb))

    /** Upper bound shown for a measurement at the floor: floor LAeq + 3 dB (plan 2.4.6). */
    fun nearFloorLimit(m: Measurement): Double? =
        m.floorLaeqDbfs?.let { level(it + NEAR_FLOOR_DB, m.calibrationOffsetDb) }

    fun isRejected(m: Measurement): Boolean = Validity.isRejected(m.flags)

    fun rejectingFlags(m: Measurement): List<ValidityFlag> =
        Validity.decode(m.flags).filter { it.rejecting }

    fun warningFlags(m: Measurement): List<ValidityFlag> =
        Validity.decode(m.flags).filter { !it.rejecting }

    fun isCalibrated(m: Measurement): Boolean = m.calibrationOffsetDb != null

    /** Parses a stored spectrum; wrong length or garbage gives null, null entries become -Infinity. */
    fun parseSpectrum(json: String): DoubleArray? = runCatching {
        val values = Json.parseToJsonElement(json).jsonArray.map {
            it.jsonPrimitive.doubleOrNull ?: Double.NEGATIVE_INFINITY
        }
        values.takeIf { it.size == ThirdOctaveBands.COUNT }?.toDoubleArray()
    }.getOrNull()

    /** Band levels for the chart: Z as stored, A via the correction table. */
    fun bandLevels(spectrumZ: DoubleArray, aWeighted: Boolean): DoubleArray =
        if (aWeighted) ThirdOctaveBands.toA(spectrumZ) else spectrumZ

    /** True for bands whose own Z level is less than [NEAR_FLOOR_DB] above the system floor band. */
    fun nearFloorBands(spectrumZ: DoubleArray, floorZ: DoubleArray?): BooleanArray =
        BooleanArray(ThirdOctaveBands.COUNT) { i ->
            floorZ != null && spectrumZ[i].isFinite() && floorZ[i].isFinite() &&
                spectrumZ[i] - floorZ[i] < NEAR_FLOOR_DB
        }

    fun isUncertainBand(index: Int): Boolean = ThirdOctaveBands.nominalHz[index] < UNCERTAIN_BELOW_HZ

    /** Y-axis range [lo, hi] over the finite displayed bands, padded; null if nothing to draw. */
    fun axisRange(levels: DoubleArray): Pair<Double, Double>? {
        val finite = DISPLAY_BANDS.map { levels[it] }.filter { it.isFinite() }
        if (finite.isEmpty()) return null
        val hi = finite.max() + 3.0
        val lo = (finite.min() - 3.0).coerceAtMost(hi - 10.0)
        return lo to hi
    }

    /** Peak hint text parts: frequency and prominence, or null. */
    fun peakHint(m: Measurement): Pair<Double, Double>? {
        val hz = m.peakHz?.takeIf { it.isFinite() } ?: return null
        val prom = m.peakProminenceDb?.takeIf { it.isFinite() } ?: return null
        return hz to prom
    }

    /**
     * Second stage of the tone indication (plan C7): nominal centre frequencies of the third-octave
     * bands flagged as tonal, e.g. ["31,5 Hz", "125 Hz"]. Garbage or out-of-range indices are skipped.
     */
    fun tonalBandLabels(m: Measurement): List<String> = runCatching {
        Json.parseToJsonElement(m.tonalBandsJson).jsonArray.mapNotNull { e ->
            e.jsonPrimitive.content.toIntOrNull()?.takeIf { it in 0 until ThirdOctaveBands.COUNT }
        }
    }.getOrDefault(emptyList()).map { i ->
        val hz = ThirdOctaveBands.nominalHz[i]
        val text = if (hz % 1.0 == 0.0) String.format(Locale.GERMANY, "%.0f", hz) else String.format(Locale.GERMANY, "%.1f", hz)
        "$text Hz"
    }

    /** Whole-number frequency for the hint, e.g. 1000 -> "1000". */
    fun formatHz(hz: Double): String = String.format(Locale.GERMANY, "%.0f", abs(hz))
}
