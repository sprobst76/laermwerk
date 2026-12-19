package de.sprobst.laermwerk.audio

import android.media.MediaRecorder

/** Microphone sources the app may use (plan 2.3 step 1). */
enum class CaptureSource(val androidSource: Int) {
    UNPROCESSED(MediaRecorder.AudioSource.UNPROCESSED),
    VOICE_RECOGNITION(MediaRecorder.AudioSource.VOICE_RECOGNITION),
}

/** PCM sample encoding delivered by [AudioCapture]. */
enum class SampleEncoding(val bytesPerSample: Int) {
    FLOAT(4),
    PCM_16BIT(2),
}

data class CaptureFormat(val sampleRate: Int, val encoding: SampleEncoding)

/**
 * Pure selection logic (no Android calls) so it can be unit-tested with fake probes.
 * The Android-facing probing lives in [AudioCapture].
 */
object AudioSourceSelector {

    /** Fallback order from plan 2.3 step 2. */
    val FORMAT_CANDIDATES: List<CaptureFormat> = listOf(
        CaptureFormat(48_000, SampleEncoding.FLOAT),
        CaptureFormat(48_000, SampleEncoding.PCM_16BIT),
        CaptureFormat(44_100, SampleEncoding.FLOAT),
        CaptureFormat(44_100, SampleEncoding.PCM_16BIT),
    )

    /** Frames per read block: 100 ms at 48 kHz (plan 2.3 step 4). */
    const val READ_BLOCK_FRAMES = 4800

    /**
     * Chooses the capture source.
     * @param unprocessedProperty value of `AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED`
     *   (may be null on devices that do not report it).
     * @param override user override from settings/diagnostics; wins if set.
     */
    fun selectSource(unprocessedProperty: String?, override: CaptureSource? = null): CaptureSource {
        if (override != null) return override
        return if (isUnprocessedSupported(unprocessedProperty)) {
            CaptureSource.UNPROCESSED
        } else {
            CaptureSource.VOICE_RECOGNITION
        }
    }

    fun isUnprocessedSupported(unprocessedProperty: String?): Boolean =
        unprocessedProperty?.trim().equals("true", ignoreCase = true)

    /**
     * Returns the first candidate for which [probe] succeeds, or null if none works.
     * [probe] must return true only if `getMinBufferSize > 0` and the AudioRecord reached
     * `STATE_INITIALIZED`.
     */
    fun selectFormat(
        candidates: List<CaptureFormat> = FORMAT_CANDIDATES,
        probe: (CaptureFormat) -> Boolean,
    ): CaptureFormat? = candidates.firstOrNull { probe(it) }

    /** Buffer size = max(minBuf x 4, 0.5 s of audio), in bytes (mono). */
    fun bufferSizeBytes(minBufferBytes: Int, format: CaptureFormat): Int {
        val halfSecond = format.sampleRate / 2 * format.encoding.bytesPerSample
        return maxOf(minBufferBytes * 4, halfSecond)
    }
}
