package de.sprobst.laermwerk.ui.measure

import de.sprobst.laermwerk.data.HaStatus
import de.sprobst.laermwerk.data.Measurement
import de.sprobst.laermwerk.data.MeasurementStatus
import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.dsp.analysis.Validity
import de.sprobst.laermwerk.dsp.analysis.ValidityFlag
import de.sprobst.laermwerk.dsp.spectrum.ThirdOctaveBands

/** Fake results for UI tests. */
object TestMeasurements {
    /** Smooth Z spectrum around [base] dBFS (27 bands). */
    fun spectrumJson(base: Double = -60.0): String =
        (0 until ThirdOctaveBands.COUNT).joinToString(prefix = "[", postfix = "]") { (base - it * 0.5).toString() }

    fun measurement(
        flags: Int = 0,
        status: MeasurementStatus = MeasurementStatus.DRAFT,
        calibrationOffsetDb: Double? = null,
        laeqDbfs: Double = -50.0,
        floorLaeqDbfs: Double? = null,
        spectrumZJson: String = spectrumJson(),
        peakHz: Double? = null,
        peakProminenceDb: Double? = null,
        placeId: Long = 1,
    ) = Measurement(
        status = status,
        startedAt = 1_800_000_000_000L,
        endedAt = 1_800_000_120_000L,
        durationS = 120.0,
        placeId = placeId,
        positionNote = null,
        levelChosen = NoiseLevel.NORMAL,
        haStatus = HaStatus.DISABLED,
        haLevelStart = null,
        haLevelEnd = null,
        relVentStart = null,
        relVentEnd = null,
        bypassStart = null,
        bypassEnd = null,
        haLevelLastChanged = null,
        laeqDbfs = laeqDbfs,
        lafmaxDbfs = laeqDbfs + 8,
        lafminDbfs = laeqDbfs - 6,
        l10Dbfs = laeqDbfs + 3,
        l90Dbfs = laeqDbfs - 3,
        l95Dbfs = laeqDbfs - 4,
        calibrationOffsetDb = calibrationOffsetDb,
        calibrationId = null,
        spectrumZJson = spectrumZJson,
        blockLeqJson = "[]",
        peakHz = peakHz,
        peakProminenceDb = peakProminenceDb,
        tonalBandsJson = "[]",
        floorLaeqDbfs = floorLaeqDbfs,
        flags = flags,
        audioSource = "VOICE_RECOGNITION",
        sampleRate = 48_000,
        encoding = "FLOAT",
        effectiveBits = 16,
        effectsJson = "{}",
        deviceModel = "Test Device",
        appVersion = "0.1",
        note = null,
    )

    fun flags(vararg f: ValidityFlag): Int = Validity.maskOf(*f)
}
