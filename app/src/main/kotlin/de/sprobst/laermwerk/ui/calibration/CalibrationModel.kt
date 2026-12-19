package de.sprobst.laermwerk.ui.calibration

import de.sprobst.laermwerk.data.CalibrationMethod
import de.sprobst.laermwerk.data.Measurement
import de.sprobst.laermwerk.service.MeasurementPurpose
import de.sprobst.laermwerk.service.MeasurementRequest
import de.sprobst.laermwerk.data.NoiseLevel
import java.util.Locale

/** Pure logic of the calibration flow (plan C9/C12), unit-testable without Android. */
object CalibrationModel {
    /** Quiet reference measurement; long enough for a stable mean (plan C9). */
    const val FLOOR_DURATION_S = 120

    /** Pink-noise calibration run (plan T17: 30 s). */
    const val CALIBRATION_DURATION_S = 30

    const val COUNTDOWN_S = 10

    /** Plausible range for a reference level; pink noise is played at 55-70 dB(A) (plan C12). */
    val REFERENCE_RANGE_DBA: ClosedFloatingPointRange<Double> = 30.0..120.0

    /** Calibration offset in dB: `reference dB(A) - measured LAeq dBFS`. */
    fun offset(referenceDba: Double, laeqDbfs: Double): Double = referenceDba - laeqDbfs

    /** Parses user input with decimal comma or point; null if empty, not finite or out of range. */
    fun parseReference(text: String): Double? =
        text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it in REFERENCE_RANGE_DBA }

    /** Offset with one decimal and decimal comma, e.g. "+97,3 dB". */
    fun formatOffset(offsetDb: Double): String = String.format(Locale.GERMANY, "%+.1f dB", offsetDb)

    /** The (source, rate, encoding) key under which floor and calibration apply to [m]. */
    fun key(m: Measurement): FormatKey = FormatKey(m.audioSource, m.sampleRate, m.encoding)

    fun keyLabel(key: FormatKey): String = "${key.audioSource}, ${key.sampleRate} Hz, ${key.encoding}"

    /** Request for the quiet reference measurement; marked by [MeasurementPurpose.FLOOR]. */
    fun floorRequest(placeId: Long) = MeasurementRequest(
        placeId = placeId,
        level = NoiseLevel.OFF,
        durationS = FLOOR_DURATION_S,
        countdownS = COUNTDOWN_S,
        purpose = MeasurementPurpose.FLOOR,
    ).normalized()

    /** Request for the pink-noise measurement; marked by [MeasurementPurpose.CALIBRATION]. */
    fun calibrationRequest(placeId: Long) = MeasurementRequest(
        placeId = placeId,
        level = NoiseLevel.OFF,
        durationS = CALIBRATION_DURATION_S,
        countdownS = COUNTDOWN_S,
        purpose = MeasurementPurpose.CALIBRATION,
    ).normalized()

    fun needsReferenceAppWarning(method: CalibrationMethod): Boolean = method == CalibrationMethod.REFERENCE_APP
}

/** Combination a floor or calibration is valid for (plan C12). */
data class FormatKey(val audioSource: String, val sampleRate: Int, val encoding: String)
