package de.sprobst.laermwerk.dsp.spectrum

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A narrow-band spectral peak. [prominenceDb] is relative to the local median log-PSD. */
data class TonePeak(val freqHz: Double, val prominenceDb: Double, val psdDb: Double)

/** A third-octave band flagged as tonal; [excessDb] is the margin over the louder neighbour. */
data class TonalBand(val bandIndex: Int, val excessDb: Double)

/**
 * Result of [ToneDetector.detect]. [peaks] is sorted by descending prominence (all >= the minimum
 * prominence); [peak] is the strongest one or null.
 */
data class ToneResult(val peaks: List<TonePeak>, val tonalBands: List<TonalBand>) {
    val peak: TonePeak? get() = peaks.firstOrNull()
}

/**
 * Narrow-band peak and third-octave tonality detection (plan 2.4.5).
 *
 * Peak: local maximum of the averaged PSD in 25 Hz-8 kHz; prominence = 10*lg(P_k) minus the median of
 * 10*lg(P) within +-1/3 octave excluding +-3 bins; frequency by parabolic interpolation of the
 * log-PSD. Band flag: band exceeds BOTH neighbours by a frequency-dependent threshold
 * (ISO 1996-2 informative annex; values from secondary knowledge, kept as central constants).
 */
object ToneDetector {
    const val MIN_PROMINENCE_DB = 6.0
    const val SEARCH_MIN_HZ = 25.0
    const val SEARCH_MAX_HZ = 8000.0
    const val EXCLUDE_BINS = 3

    /** Tonality threshold in dB for 25-125 Hz bands (band index n <= -9). */
    const val BAND_THRESHOLD_LOW_DB = 15.0

    /** Tonality threshold in dB for 160-400 Hz bands. */
    const val BAND_THRESHOLD_MID_DB = 8.0

    /** Tonality threshold in dB for 500 Hz-10 kHz bands. */
    const val BAND_THRESHOLD_HIGH_DB = 5.0

    private const val LAST_LOW_N = -9
    private const val LAST_MID_N = -4
    private const val THIRD_OCTAVE_RATIO_HALF = 1.2599210498948732 // 2^(1/3)

    /** Tonality threshold in dB for the band at array index [bandIndex]. */
    fun bandThresholdDb(bandIndex: Int): Double {
        val n = ThirdOctaveBands.N_MIN + bandIndex
        return when {
            n <= LAST_LOW_N -> BAND_THRESHOLD_LOW_DB
            n <= LAST_MID_N -> BAND_THRESHOLD_MID_DB
            else -> BAND_THRESHOLD_HIGH_DB
        }
    }

    fun detect(welch: WelchAccumulator): ToneResult =
        detect(welch.psd(), welch.binHz, welch.bandLevelsZ())

    fun detect(psd: DoubleArray, binHz: Double, bandLevelsZ: DoubleArray): ToneResult =
        ToneResult(findPeaks(psd, binHz), findTonalBands(bandLevelsZ))

    /** Terz tonality flags: bands exceeding both neighbours by their threshold. */
    fun findTonalBands(levelsZ: DoubleArray): List<TonalBand> {
        require(levelsZ.size == ThirdOctaveBands.COUNT) { "expected ${ThirdOctaveBands.COUNT} band levels" }
        val out = ArrayList<TonalBand>()
        for (i in 1 until levelsZ.size - 1) {
            val excess = levelsZ[i] - max(levelsZ[i - 1], levelsZ[i + 1])
            if (excess >= bandThresholdDb(i)) out.add(TonalBand(i, excess))
        }
        return out
    }

    /** Narrow-band peaks with prominence >= [MIN_PROMINENCE_DB], strongest first. */
    fun findPeaks(psd: DoubleArray, binHz: Double): List<TonePeak> {
        if (psd.size < 8) return emptyList()
        val db = DoubleArray(psd.size) { 10.0 * log10(max(psd[it], 1e-30)) }
        val kMin = max(1, (SEARCH_MIN_HZ / binHz).roundToInt())
        val kMax = min(psd.size - 2, (SEARCH_MAX_HZ / binHz).roundToInt())
        val candidates = ArrayList<TonePeak>()
        for (k in kMin..kMax) {
            if (!(db[k] > db[k - 1] && db[k] >= db[k + 1])) continue
            val prom = db[k] - localMedian(db, k, binHz)
            if (prom < MIN_PROMINENCE_DB) continue
            candidates.add(TonePeak(interpolatedFreq(db, k, binHz), prom, db[k]))
        }
        candidates.sortByDescending { it.prominenceDb }
        // Suppress weaker candidates within +-EXCLUDE_BINS bins of a stronger one (sidelobes).
        val kept = ArrayList<TonePeak>()
        for (c in candidates) {
            if (kept.none { kotlin.math.abs(it.freqHz - c.freqHz) <= EXCLUDE_BINS * binHz }) kept.add(c)
        }
        return kept
    }

    private fun localMedian(db: DoubleArray, k: Int, binHz: Double): Double {
        val f = k * binHz
        val lo = max(1, ((f / THIRD_OCTAVE_RATIO_HALF) / binHz).toInt())
        val hi = min(db.size - 1, ((f * THIRD_OCTAVE_RATIO_HALF) / binHz).toInt() + 1)
        val vals = DoubleArray(hi - lo + 1)
        var m = 0
        for (j in lo..hi) {
            if (kotlin.math.abs(j - k) <= EXCLUDE_BINS) continue
            vals[m++] = db[j]
        }
        if (m == 0) return db[k]
        java.util.Arrays.sort(vals, 0, m)
        return if (m % 2 == 1) vals[m / 2] else 0.5 * (vals[m / 2 - 1] + vals[m / 2])
    }

    private fun interpolatedFreq(db: DoubleArray, k: Int, binHz: Double): Double {
        val a = db[k - 1]
        val b = db[k]
        val c = db[k + 1]
        val denom = a - 2.0 * b + c
        val delta = if (denom == 0.0) 0.0 else (0.5 * (a - c) / denom).coerceIn(-0.5, 0.5)
        return (k + delta) * binHz
    }
}
