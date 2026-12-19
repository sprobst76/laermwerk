package de.sprobst.laermwerk.audio

import kotlin.math.abs

/**
 * Detects lost audio from `AudioRecord.getTimestamp(TIMEBASE_MONOTONIC)` samples (plan 2.3 step 5).
 *
 * Two checks, both with a 50 ms tolerance:
 * 1. Drift: frames advanced by the server position vs. elapsed monotonic time. A gap means the
 *    capture path dropped or inserted audio.
 * 2. Backlog: server frame position minus frames read by the app exceeds the buffer, i.e. the
 *    reader thread fell behind and the ring buffer overflowed.
 *
 * Pure logic without Android calls, fed by [AudioCapture].
 */
class OverrunMonitor(
    private val sampleRate: Int,
    private val bufferFrames: Int,
    private val toleranceS: Double = 0.050,
) {
    private var baseFrame = -1L
    private var baseNanos = 0L

    /** Largest drift seen so far in seconds (diagnostics). */
    var maxDriftS: Double = 0.0
        private set

    /**
     * @param framePosition server frame position from the timestamp
     * @param nanoTime monotonic time of that frame
     * @param framesRead total frames read by the app so far
     * @return true if an overrun was detected
     */
    fun check(framePosition: Long, nanoTime: Long, framesRead: Long): Boolean {
        if (baseFrame < 0) {
            baseFrame = framePosition
            baseNanos = nanoTime
        } else {
            val framesS = (framePosition - baseFrame).toDouble() / sampleRate
            val timeS = (nanoTime - baseNanos) / 1e9
            val drift = abs(framesS - timeS)
            if (drift > maxDriftS) maxDriftS = drift
            if (drift > toleranceS) return true
        }
        val backlogFrames = framePosition - framesRead
        return backlogFrames > bufferFrames + toleranceS * sampleRate
    }
}
