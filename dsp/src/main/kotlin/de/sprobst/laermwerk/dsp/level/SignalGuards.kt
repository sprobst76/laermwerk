package de.sprobst.laermwerk.dsp.level

import de.sprobst.laermwerk.dsp.util.powerToDb

/** Clipping and digital-silence detection (plan 2.4.2). */
object SignalGuards {

    const val FLOAT_CLIP_THRESHOLD = 0.999
    const val SILENCE_RMS_DB = -120.0
    const val SILENCE_MIN_SECONDS = 1.0
    const val ZERO_FRACTION_LIMIT = 0.5

    /** True if any 16 bit sample equals 32767 or -32768. */
    fun isClipped16(samples: ShortArray, from: Int = 0, to: Int = samples.size): Boolean {
        for (i in from until to) {
            val s = samples[i].toInt()
            if (s == 32767 || s == -32768) return true
        }
        return false
    }

    /** True if any float sample has |x| >= 0.999. */
    fun isClippedFloat(samples: FloatArray, from: Int = 0, to: Int = samples.size): Boolean {
        for (i in from until to) if (kotlin.math.abs(samples[i]) >= FLOAT_CLIP_THRESHOLD) return true
        return false
    }

    /**
     * Digital silence: block RMS below -120 dBFS over at least 1 s, or more than 50 % exact zeros
     * (any window length).
     */
    fun isDigitalSilence(samples: DoubleArray, fs: Double): Boolean {
        if (samples.isEmpty()) return false
        var sum = 0.0
        var zeros = 0
        for (x in samples) {
            sum += x * x
            if (x == 0.0) zeros++
        }
        if (zeros.toDouble() / samples.size > ZERO_FRACTION_LIMIT) return true
        return samples.size >= fs * SILENCE_MIN_SECONDS && powerToDb(sum / samples.size) < SILENCE_RMS_DB
    }
}
