package de.sprobst.laermwerk.dsp.analysis

import de.sprobst.laermwerk.dsp.spectrum.TonalBand
import de.sprobst.laermwerk.dsp.spectrum.TonePeak

/** PCM sample encoding of the analyzer input (mapped from the app's capture format). */
enum class InputEncoding { PCM_16BIT, FLOAT }

/**
 * System floor reference ("Ruhemessung", plan 2.4.6) for the same source/rate/encoding.
 * Levels are raw dBFS (no calibration offset). [spectrumZDbfs] has [de.sprobst.laermwerk.dsp.spectrum.ThirdOctaveBands.COUNT]
 * entries or is null.
 */
class SystemFloorRef(val laeqDbfs: Double, val spectrumZDbfs: DoubleArray? = null)

/**
 * DSP part of a measurement (plan 2.5). All levels are raw dBFS(RMS) without calibration offset;
 * the displayed level is dBFS + offset. Levels are NaN if no sample was analysed after the discard period.
 *
 * @property durationS effective analysed duration (after discarding the first second).
 * @property lafSeriesDbfs LAF sampled every 100 ms (for charts).
 * @property blockLeqDbfs LAeq of each complete 10 s block.
 * @property spectrumZDbfs Z-weighted third-octave levels, index i = band n = -16 + i (25 Hz..10 kHz).
 * @property tonePeaks narrow-band peaks with prominence >= 6 dB, strongest first; [peakHz]/[peakProminenceDb] = first.
 * @property tonalBands third-octave bands flagged as tonal.
 * @property floorDeltaDb LAeq minus floor LAeq, null without floor reference.
 * @property bandNearFloor per band: Z-band minus floor band < 3 dB (shown grey); null without floor spectrum.
 * @property effectiveBits 16 for 16-bit input or float input that is 16-bit converted; 24 means "> 16 bit"
 *   (more than 1 % of float samples are not a multiple of 1/32768), plan 2.3 item 6.
 * @property nonIntegerFraction fraction of float samples with non-integer `x * 32768` (0 for 16-bit input).
 * @property flags bit mask of [ValidityFlag]s set by the analyzer.
 */
class MeasurementResult(
    val sampleRate: Int,
    val encoding: InputEncoding,
    val durationS: Double,
    val laeqDbfs: Double,
    val lafmaxDbfs: Double,
    val lafminDbfs: Double,
    val l10Dbfs: Double,
    val l90Dbfs: Double,
    val l95Dbfs: Double,
    val lafSeriesDbfs: DoubleArray,
    val blockLeqDbfs: DoubleArray,
    val spectrumZDbfs: DoubleArray,
    val tonePeaks: List<TonePeak>,
    val tonalBands: List<TonalBand>,
    val floorLaeqDbfs: Double?,
    val floorDeltaDb: Double?,
    val bandNearFloor: BooleanArray?,
    val effectiveBits: Int,
    val nonIntegerFraction: Double,
    val flags: Int,
) {
    val peakHz: Double? get() = tonePeaks.firstOrNull()?.freqHz
    val peakProminenceDb: Double? get() = tonePeaks.firstOrNull()?.prominenceDb

    /** Band indices of [tonalBands] (for `tonalBandsJson`). */
    val tonalBandIndices: List<Int> get() = tonalBands.map { it.bandIndex }

    val isRejected: Boolean get() = Validity.isRejected(flags)

    fun has(flag: ValidityFlag): Boolean = Validity.has(flags, flag)
}
