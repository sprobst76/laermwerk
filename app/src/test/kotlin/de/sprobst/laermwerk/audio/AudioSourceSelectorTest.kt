package de.sprobst.laermwerk.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioSourceSelectorTest {

    @Test
    fun propertyTrueSelectsUnprocessed() {
        assertEquals(CaptureSource.UNPROCESSED, AudioSourceSelector.selectSource("true"))
        assertEquals(CaptureSource.UNPROCESSED, AudioSourceSelector.selectSource(" TRUE "))
    }

    @Test
    fun propertyNullOrFalseSelectsVoiceRecognition() {
        assertEquals(CaptureSource.VOICE_RECOGNITION, AudioSourceSelector.selectSource(null))
        assertEquals(CaptureSource.VOICE_RECOGNITION, AudioSourceSelector.selectSource("false"))
        assertEquals(CaptureSource.VOICE_RECOGNITION, AudioSourceSelector.selectSource(""))
    }

    @Test
    fun overrideWins() {
        assertEquals(
            CaptureSource.VOICE_RECOGNITION,
            AudioSourceSelector.selectSource("true", CaptureSource.VOICE_RECOGNITION),
        )
        assertEquals(CaptureSource.UNPROCESSED, AudioSourceSelector.selectSource(null, CaptureSource.UNPROCESSED))
    }

    @Test
    fun formatFallbackOrderIsProbedInSequence() {
        val probed = mutableListOf<CaptureFormat>()
        val chosen = AudioSourceSelector.selectFormat { probed += it; false }
        assertNull(chosen)
        assertEquals(
            listOf(
                CaptureFormat(48_000, SampleEncoding.FLOAT),
                CaptureFormat(48_000, SampleEncoding.PCM_16BIT),
                CaptureFormat(44_100, SampleEncoding.FLOAT),
                CaptureFormat(44_100, SampleEncoding.PCM_16BIT),
            ),
            probed,
        )
    }

    @Test
    fun firstWorkingFormatIsChosenAndProbingStops() {
        val probed = mutableListOf<CaptureFormat>()
        val chosen = AudioSourceSelector.selectFormat {
            probed += it
            it.encoding == SampleEncoding.PCM_16BIT
        }
        assertEquals(CaptureFormat(48_000, SampleEncoding.PCM_16BIT), chosen)
        assertEquals(2, probed.size)
    }

    @Test
    fun only44kFloatWorks() {
        val chosen = AudioSourceSelector.selectFormat { it == CaptureFormat(44_100, SampleEncoding.FLOAT) }
        assertEquals(CaptureFormat(44_100, SampleEncoding.FLOAT), chosen)
    }

    @Test
    fun bufferIsAtLeastHalfSecondOrFourTimesMin() {
        val f48 = CaptureFormat(48_000, SampleEncoding.FLOAT)
        assertEquals(96_000, AudioSourceSelector.bufferSizeBytes(3_840, f48)) // 0.5 s float
        assertEquals(160_000, AudioSourceSelector.bufferSizeBytes(40_000, f48)) // 4 x min
        assertEquals(44_100, AudioSourceSelector.bufferSizeBytes(1_000, CaptureFormat(44_100, SampleEncoding.PCM_16BIT)))
    }

    @Test
    fun unprocessedSupportParsing() {
        assertTrue(AudioSourceSelector.isUnprocessedSupported("true"))
        assertFalse(AudioSourceSelector.isUnprocessedSupported(null))
    }
}

class OverrunMonitorTest {
    private val fs = 48_000
    private val buffer = 24_000

    @Test
    fun steadyStreamIsOk() {
        val m = OverrunMonitor(fs, buffer)
        for (s in 0..300) {
            val frames = s.toLong() * fs
            assertFalse(m.check(frames, s * 1_000_000_000L, frames - 4800))
        }
    }

    @Test
    fun driftAbove50msIsOverrun() {
        val m = OverrunMonitor(fs, buffer)
        assertFalse(m.check(0, 0, 0))
        assertFalse(m.check(fs.toLong(), 1_040_000_000L, fs.toLong())) // 40 ms drift
        assertTrue(m.check(2L * fs, 2_060_000_000L, 2L * fs)) // 60 ms drift
    }

    @Test
    fun backlogBeyondBufferIsOverrun() {
        val m = OverrunMonitor(fs, buffer)
        assertFalse(m.check(0, 0, 0))
        val pos = 10L * fs
        assertFalse(m.check(pos, 10_000_000_000L, pos - buffer)) // exactly one buffer behind
        assertTrue(m.check(pos + fs, 11_000_000_000L, pos + fs - buffer - 4800))
    }
}

class EffectsReportTest {
    @Test
    fun jsonRoundTrip() {
        val r = EffectsReport(
            source = "UNPROCESSED",
            unprocessedProperty = null,
            sampleRate = 48_000,
            encoding = "FLOAT",
            bufferBytes = 96_000,
            agc = EffectState(available = true, created = true, enabledAfterDisable = false),
            ns = EffectState(available = false),
            aec = EffectState(available = true, error = "boom"),
            clientEffects = listOf(EffectInfo("NS", "uuid", "vendor")),
            deviceFormat = FormatInfo(48_000, 4, 16),
        )
        val json = r.toJson()
        assertTrue(json.contains("\"source\":\"UNPROCESSED\""))
        assertEquals(r, EffectsReport.fromJson(json))
    }
}
