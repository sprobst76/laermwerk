package de.sprobst.laermwerk.dsp.analysis

import de.sprobst.laermwerk.dsp.filter.designAWeighting
import de.sprobst.laermwerk.dsp.level.LevelAccumulator
import de.sprobst.laermwerk.dsp.level.SignalGuards
import de.sprobst.laermwerk.dsp.spectrum.ThirdOctaveBands
import de.sprobst.laermwerk.dsp.spectrum.ToneDetector
import de.sprobst.laermwerk.dsp.spectrum.WelchAccumulator
import de.sprobst.laermwerk.dsp.util.powerToDb
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Streaming analysis of one measurement (plan 2.4): A-weighting, Fast detector, LAeq/LAF statistics,
 * 10 s block LAeq, Welch third-octave spectrum (unweighted), tone detection, clipping/silence guards,
 * effective bit resolution and floor comparison.
 *
 * The first [discardSeconds] (default 1.0 s) are excluded from all results; filters and the Fast
 * detector still run during that time. Not thread-safe except [liveLafDb], which may be read from
 * any thread while one thread calls [process].
 */
class MeasurementAnalyzer(
    val fs: Int,
    val encoding: InputEncoding,
    private val floor: SystemFloorRef? = null,
    discardSeconds: Double = 1.0,
) {
    init {
        require(fs > 0) { "fs must be positive" }
        floor?.spectrumZDbfs?.let {
            require(it.size == ThirdOctaveBands.COUNT) { "floor spectrum needs ${ThirdOctaveBands.COUNT} bands" }
        }
    }

    private val aFilter = designAWeighting(fs)
    private val levels = LevelAccumulator(fs.toDouble(), discardSeconds = discardSeconds)
    private val welch = WelchAccumulator(fs)
    private val discardSamples = (discardSeconds * fs).roundToInt().toLong()

    private var inputIndex = 0L
    private var raw = DoubleArray(0)
    private var weighted = DoubleArray(0)

    private var clipped = false
    private var nonFinite = false
    private var windowSamples = 0L
    private var zeroSamples = 0L
    private var nonIntegerSamples = 0L

    // Digital silence: consecutive 100 ms sub-blocks with RMS below the silence threshold.
    private val silenceBlock = maxOf(1, fs / 10)
    private val silenceRunNeeded = (SignalGuards.SILENCE_MIN_SECONDS * fs).roundToInt().toLong()
    private var silenceSum = 0.0
    private var silenceFill = 0
    private var silenceRun = 0L
    private var silent = false

    private var finished = false

    @Volatile
    private var live = Double.NEGATIVE_INFINITY

    /** Current Fast-weighted A level in raw dBFS (-Infinity before input); safe to read from any thread. */
    fun liveLafDb(): Double = live

    /** Analyses the first [count] samples of float PCM (normalised to +-1.0). */
    fun process(samples: FloatArray, count: Int = samples.size) {
        checkInput(samples.size, count)
        val from = windowStart(count)
        if (SignalGuards.isClippedFloat(samples, from, count)) clipped = true
        val buf = rawBuffer(count)
        for (i in 0 until count) {
            val v = samples[i].toDouble()
            // NaN/Inf would poison the IIR filter and Welch state for the rest of the measurement.
            if (v.isFinite()) buf[i] = v else { buf[i] = 0.0; nonFinite = true }
        }
        if (from < count) {
            var nonInt = 0
            for (i in from until count) {
                val v = buf[i] * 32768.0
                if (v != floor(v)) nonInt++
            }
            nonIntegerSamples += nonInt
        }
        analyse(buf, count, from)
    }

    /** Analyses the first [count] samples of 16-bit PCM (scaled by 1/32768). */
    fun process(samples: ShortArray, count: Int = samples.size) {
        checkInput(samples.size, count)
        val from = windowStart(count)
        if (SignalGuards.isClipped16(samples, from, count)) clipped = true
        val buf = rawBuffer(count)
        for (i in 0 until count) buf[i] = samples[i] / 32768.0
        analyse(buf, count, from)
    }

    private fun checkInput(size: Int, count: Int) {
        check(!finished) { "analyzer already finished" }
        require(count in 0..size) { "count $count out of range for size $size" }
    }

    /** Index within the current block where the measurement window starts (count if fully discarded). */
    private fun windowStart(count: Int): Int {
        val remainingDiscard = discardSamples - inputIndex
        return if (remainingDiscard <= 0) 0 else minOf(count.toLong(), remainingDiscard).toInt()
    }

    private fun rawBuffer(count: Int): DoubleArray {
        if (raw.size < count) {
            raw = DoubleArray(count)
            weighted = DoubleArray(count)
        }
        return raw
    }

    private fun analyse(x: DoubleArray, count: Int, from: Int) {
        for (i in 0 until count) weighted[i] = aFilter.process(x[i])
        levels.push(weighted, 0, count)
        if (from < count) {
            welch.push(x, from, count)
            for (i in from until count) {
                val v = x[i]
                if (v == 0.0) zeroSamples++
                silenceSum += v * v
                if (++silenceFill == silenceBlock) {
                    if (powerToDb(silenceSum / silenceFill) < SignalGuards.SILENCE_RMS_DB) {
                        silenceRun += silenceFill
                        if (silenceRun >= silenceRunNeeded) silent = true
                    } else {
                        silenceRun = 0
                    }
                    silenceSum = 0.0
                    silenceFill = 0
                }
            }
            windowSamples += count - from
        }
        inputIndex += count
        live = levels.currentLafDb()
    }

    /** Completes the analysis. Further [process] calls are not allowed afterwards. */
    fun finish(): MeasurementResult {
        finished = true
        var flags = 0
        if (clipped) flags = flags or ValidityFlag.CLIPPED.mask
        if (nonFinite) flags = flags or ValidityFlag.CAPTURE_ERROR.mask
        val zeroFraction = if (windowSamples == 0L) 0.0 else zeroSamples.toDouble() / windowSamples
        if (silent || zeroFraction > SignalGuards.ZERO_FRACTION_LIMIT) flags = flags or ValidityFlag.DIGITAL_SILENCE.mask
        if (levels.unstable()) flags = flags or ValidityFlag.UNSTABLE.mask

        val laeq = levels.laeq()
        val floorDelta = floor?.let { laeq - it.laeqDbfs }
        if (floor == null) {
            flags = flags or ValidityFlag.NO_FLOOR_REFERENCE.mask
        } else if (floorDelta != null && floorDelta < NEAR_FLOOR_DB) {
            flags = flags or ValidityFlag.NEAR_FLOOR.mask
        }

        val spectrumZ = welch.bandLevelsZ()
        val bandNearFloor = floor?.spectrumZDbfs?.let { f ->
            BooleanArray(ThirdOctaveBands.COUNT) { spectrumZ[it] - f[it] < NEAR_FLOOR_DB }
        }
        val tones = ToneDetector.detect(welch.psd(), welch.binHz, spectrumZ)
        val exceed = levels.exceedance()
        val nonIntFraction =
            if (encoding == InputEncoding.FLOAT && windowSamples > 0) nonIntegerSamples.toDouble() / windowSamples else 0.0

        return MeasurementResult(
            sampleRate = fs,
            encoding = encoding,
            durationS = levels.sampleCount.toDouble() / fs,
            laeqDbfs = laeq,
            lafmaxDbfs = levels.lafMax(),
            lafminDbfs = levels.lafMin(),
            l10Dbfs = exceed?.l10 ?: Double.NaN,
            l90Dbfs = exceed?.l90 ?: Double.NaN,
            l95Dbfs = exceed?.l95 ?: Double.NaN,
            lafSeriesDbfs = levels.lafSeries(),
            blockLeqDbfs = levels.blockLaeq(),
            spectrumZDbfs = spectrumZ,
            tonePeaks = tones.peaks,
            tonalBands = tones.tonalBands,
            floorLaeqDbfs = floor?.laeqDbfs,
            floorDeltaDb = floorDelta,
            bandNearFloor = bandNearFloor,
            effectiveBits = if (nonIntFraction > HIGH_RES_FRACTION) 24 else 16,
            nonIntegerFraction = nonIntFraction,
            flags = flags,
        )
    }

    companion object {
        /** LAeq or band level closer than this to the floor counts as "near floor" (plan 2.4.6). */
        const val NEAR_FLOOR_DB = 3.0

        /** Fraction of non-16-bit float samples above which the input counts as "> 16 bit". */
        const val HIGH_RES_FRACTION = 0.01
    }
}
