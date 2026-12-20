package de.sprobst.laermwerk.service

import de.sprobst.laermwerk.dsp.spectrum.ThirdOctaveBands
import de.sprobst.laermwerk.audio.CaptureFailure
import de.sprobst.laermwerk.audio.CaptureFormat
import de.sprobst.laermwerk.audio.CaptureListener
import de.sprobst.laermwerk.audio.EffectState
import de.sprobst.laermwerk.audio.EffectsReport
import de.sprobst.laermwerk.audio.SampleEncoding
import de.sprobst.laermwerk.data.Calibration
import de.sprobst.laermwerk.data.CalibrationMethod
import de.sprobst.laermwerk.data.HaStatus
import de.sprobst.laermwerk.data.Measurement
import de.sprobst.laermwerk.data.MeasurementStatus
import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.dsp.analysis.InputEncoding
import de.sprobst.laermwerk.dsp.analysis.SystemFloorRef
import de.sprobst.laermwerk.dsp.analysis.Validity
import de.sprobst.laermwerk.dsp.analysis.ValidityFlag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class MeasurementControllerTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun tearDown() = scope.cancel()

    // ---- fakes ----------------------------------------------------------------------------

    /** Delivers a 1 kHz sine (amplitude [amp]) in 100 ms blocks on its own thread. */
    private class FakeSession(
        private val listener: CaptureListener,
        private val format: CaptureFormat = CaptureFormat(48_000, SampleEncoding.FLOAT),
        private val amp: Double = 0.1,
        private val blockPauseMs: Long = 0,
        private val failAfterBlocks: Int = -1,
        private val failure: CaptureFailure = CaptureFailure.SILENCED,
        private val startError: Exception? = null,
    ) : CaptureSession {
        override val source = "UNPROCESSED"
        @Volatile private var running = false
        private var thread: Thread? = null
        val stopCalls = AtomicInteger()

        override fun start(): CaptureFormat {
            startError?.let { throw it }
            running = true
            thread = Thread {
                val n = format.sampleRate / 10
                val f = FloatArray(n)
                val s = ShortArray(n)
                var t = 0L
                var blocks = 0
                listener.onStarted(report(format))
                while (running) {
                    for (i in 0 until n) {
                        val v = amp * sin(2 * PI * 1000.0 * (t + i) / format.sampleRate)
                        f[i] = v.toFloat()
                        s[i] = (v * 32767).toInt().toShort()
                    }
                    t += n
                    if (format.encoding == SampleEncoding.FLOAT) listener.onFloatBlock(f, n) else listener.onShortBlock(s, n)
                    blocks++
                    if (blocks == failAfterBlocks) {
                        listener.onFailure(failure, "fake")
                        return@Thread
                    }
                    if (blockPauseMs > 0) Thread.sleep(blockPauseMs) else Thread.yield()
                }
            }.also { it.start() }
            return format
        }

        override fun stop() {
            stopCalls.incrementAndGet()
            running = false
            thread?.join(2000)
        }
    }

    private class FakeStore(
        val floor: SystemFloorRef? = null,
        val calibration: Calibration? = null,
    ) : MeasurementStore {
        val inserted: MutableList<Measurement> = Collections.synchronizedList(mutableListOf())
        override suspend fun floor(source: String, sampleRate: Int, encoding: String) = floor
        override suspend fun calibration(source: String, sampleRate: Int, encoding: String) = calibration
        override suspend fun insertDraft(measurement: Measurement): Long {
            inserted += measurement
            return 42L + inserted.size
        }
    }

    private val sessions = Collections.synchronizedList(mutableListOf<FakeSession>())
    private var clockMs = 1_000_000L

    private fun controller(
        store: MeasurementStore = FakeStore(),
        ha: HaStateSource = NoOpHaStateSource,
        sleep: suspend (Long) -> Unit = {},
        session: (CaptureListener) -> FakeSession = { FakeSession(it) },
    ) = MeasurementController(
        captureFactory = { l -> session(l).also { sessions += it } },
        store = store,
        deviceInfo = DeviceInfo("Fake Phone", "0.0.1"),
        ha = ha,
        scope = scope,
        clock = { clockMs },
        sleep = sleep,
    )

    private fun request(countdown: Int = 5) =
        MeasurementRequest(placeId = 1, level = NoiseLevel.NORMAL, durationS = 30, countdownS = countdown, note = "n")

    private suspend fun MeasurementController.awaitTerminal(): MeasurementState =
        withTimeout(60_000) { state.first { it is MeasurementState.Finished || it is MeasurementState.Failed } }

    // ---- tests ------------------------------------------------------------------------------

    @Test
    fun countdownRunningFinishedStoresDraft() = runBlocking {
        val countdowns = mutableListOf<MeasurementState>()
        val store = FakeStore()
        lateinit var c: MeasurementController
        c = controller(store = store, sleep = { countdowns += c.state.value }, session = { FakeSession(it, blockPauseMs = 1) })

        assertTrue(c.start(request(countdown = 5)))
        val running = withTimeout(10_000) { c.state.first { it is MeasurementState.Running } } as MeasurementState.Running
        assertEquals(30, running.durationS)
        val end = c.awaitTerminal()

        assertEquals((5 downTo 1).map { MeasurementState.Countdown(it, 5) }, countdowns)
        assertTrue("was $end", end is MeasurementState.Finished)
        assertEquals(43L, (end as MeasurementState.Finished).measurementId)
        val m = store.inserted.single()
        assertEquals(MeasurementStatus.DRAFT, m.status)
        assertEquals(30.0, m.durationS, 1e-9)
        assertEquals(48_000, m.sampleRate)
        assertEquals("FLOAT", m.encoding)
        assertEquals("UNPROCESSED", m.audioSource)
        assertEquals(20 * log10(0.1 / sqrt(2.0)), m.laeqDbfs, 0.2)
        assertEquals(HaStatus.DISABLED, m.haStatus)
        assertTrue(Validity.has(m.flags, ValidityFlag.UNCALIBRATED))
        assertTrue(Validity.has(m.flags, ValidityFlag.NO_FLOOR_REFERENCE))
        assertFalse(Validity.has(m.flags, ValidityFlag.HA_UNKNOWN))
        assertFalse(Validity.isRejected(m.flags))
        assertNull(m.calibrationOffsetDb)
        assertTrue(m.effectsJson.contains("\"source\":\"UNPROCESSED\""))
        assertEquals(27, m.spectrumZJson.trim('[', ']').split(",").size)
        assertEquals(3, m.blockLeqJson.trim('[', ']').split(",").size)
        assertEquals("Fake Phone", m.deviceModel)
        assertEquals(1, sessions.single().stopCalls.get())

        c.reset()
        assertEquals(MeasurementState.Idle, c.state.value)
    }

    @Test
    fun purposeOfRequestIsStoredWithTheDraft() = runBlocking {
        val store = FakeStore()
        val c = controller(store = store)
        assertTrue(c.start(request().copy(purpose = de.sprobst.laermwerk.data.MeasurementPurpose.FLOOR)))
        assertTrue(c.awaitTerminal() is MeasurementState.Finished)
        assertEquals(de.sprobst.laermwerk.data.MeasurementPurpose.FLOOR, store.inserted.single().purpose)
    }

    @Test
    fun seriesTagsOfRequestAreStoredWithTheDraft() = runBlocking {
        val store = FakeStore()
        val c = controller(store = store)
        assertTrue(c.start(request().copy(seriesId = 42L, seriesStep = 7)))
        assertTrue(c.awaitTerminal() is MeasurementState.Finished)
        val m = store.inserted.single()
        assertEquals(42L, m.seriesId)
        assertEquals(7, m.seriesStep)
    }

    @Test
    fun calibrationFloorAndHaFlagsAreApplied() = runBlocking {
        val cal = Calibration(7, "UNPROCESSED", 48_000, "PCM_16BIT", 100.0, CalibrationMethod.CLASS2_METER, 60.0, 0, true)
        val store = FakeStore(floor = SystemFloorRef(-30.0), calibration = cal)
        val reads = AtomicInteger()
        val ha = HaStateSource {
            if (reads.getAndIncrement() == 0) {
                HaSnapshot(HaStatus.OK, level = "normal", relVent = 50.0, bypass = false, levelLastChanged = clockMs - 30_000)
            } else {
                HaSnapshot(HaStatus.OK, level = "party", relVent = 80.0, bypass = false)
            }
        }
        val c = controller(store = store, ha = ha, session = { FakeSession(it, CaptureFormat(48_000, SampleEncoding.PCM_16BIT)) })

        assertTrue(c.start(request()))
        val end = c.awaitTerminal()
        assertTrue("was $end", end is MeasurementState.Finished)
        val m = store.inserted.single()
        assertEquals("PCM_16BIT", m.encoding)
        assertEquals(16, m.effectiveBits)
        assertEquals(100.0, m.calibrationOffsetDb!!, 0.0)
        assertEquals(7L, m.calibrationId)
        assertEquals(-30.0, m.floorLaeqDbfs!!, 0.0)
        assertEquals("normal", m.haLevelStart)
        assertEquals("party", m.haLevelEnd)
        assertEquals(80.0, m.relVentEnd!!, 0.0)
        assertEquals(HaStatus.OK, m.haStatus)
        val flags = Validity.decode(m.flags)
        assertTrue(ValidityFlag.HA_LEVEL_CHANGED in flags)
        assertTrue(ValidityFlag.LEVEL_RECENTLY_CHANGED in flags)
        assertFalse(ValidityFlag.UNCALIBRATED in flags)
        assertFalse(ValidityFlag.NO_FLOOR_REFERENCE in flags)
        assertFalse(ValidityFlag.NEAR_FLOOR in flags) // -23 dBFS vs floor -30
    }

    @Test
    fun haErrorSetsHaUnknown() = runBlocking {
        val store = FakeStore()
        val c = controller(store = store, ha = { throw IllegalStateException("boom") })
        c.start(request())
        assertTrue(c.awaitTerminal() is MeasurementState.Finished)
        val m = store.inserted.single()
        assertEquals(HaStatus.UNKNOWN, m.haStatus)
        assertTrue(Validity.has(m.flags, ValidityFlag.HA_UNKNOWN))
    }

    @Test
    fun liveSpectrogramIsFilledDuringMeasurementAndClearedOnNextStart() = runBlocking {
        // Real countdown delays: with an instant countdown the Countdown state is too short-lived to observe reliably.
        val c = controller(sleep = { delay(it) })
        assertTrue(c.spectrogram.value.isEmpty())
        c.start(request(countdown = 1))
        assertTrue(c.awaitTerminal() is MeasurementState.Finished)
        val cols = c.spectrogram.value
        // 31 s of audio -> ~122 columns, capped at the newest SPECTROGRAM_COLUMNS
        assertEquals(MeasurementController.SPECTROGRAM_COLUMNS, cols.size)
        val last = cols.last()
        assertEquals(ThirdOctaveBands.COUNT, last.size)
        assertEquals(ThirdOctaveBands.indexOf(0), last.indices.maxBy { last[it] }) // 1 kHz sine
        c.reset()
        c.start(request(countdown = 5))
        withTimeout(5_000) { c.state.first { it is MeasurementState.Countdown } }
        assertTrue(c.spectrogram.value.size < MeasurementController.SPECTROGRAM_COLUMNS)
        c.abort()
        c.awaitTerminal()
        Unit
    }

    @Test
    fun abortDuringCountdown() = runBlocking {
        val store = FakeStore()
        val c = controller(store = store, sleep = { delay(it) })
        assertTrue(c.start(request(countdown = 10)))
        withTimeout(5_000) { c.state.first { it is MeasurementState.Countdown } }
        c.abort()
        val end = c.awaitTerminal()
        assertEquals(MeasurementState.Failed(FailureReason.ABORTED), end)
        assertTrue(sessions.isEmpty())
        assertTrue(store.inserted.isEmpty())
    }

    @Test
    fun abortWhileRunningStopsCapture() = runBlocking {
        val store = FakeStore()
        // 30 s of audio at 50 ms per 100 ms block take ~15 s: ample time to abort even on a loaded CI runner.
        val c = controller(store = store, session = { FakeSession(it, blockPauseMs = 50) })
        c.start(request())
        withTimeout(10_000) { c.state.first { it is MeasurementState.Running && it.elapsedS > 0.5 } }
        c.abort()
        val end = c.awaitTerminal()
        assertEquals(MeasurementState.Failed(FailureReason.ABORTED), end)
        // The terminal state is published before the capture is stopped in `finally`, so wait for the stop call.
        withTimeout(5_000) { while (sessions.single().stopCalls.get() < 1) delay(10) }
        assertTrue(store.inserted.isEmpty())
        delay(100) // a late block must not overwrite the terminal state
        assertEquals(MeasurementState.Failed(FailureReason.ABORTED), c.state.value)
    }

    @Test
    fun silencingFails() = runBlocking {
        val store = FakeStore()
        val c = controller(store = store, session = { FakeSession(it, failAfterBlocks = 50) })
        c.start(request())
        val end = c.awaitTerminal()
        assertEquals(MeasurementState.Failed(FailureReason.SILENCED, "fake"), end)
        assertTrue(store.inserted.isEmpty())
        assertTrue(sessions.single().stopCalls.get() >= 1)
    }

    @Test
    fun overrunFails() = runBlocking {
        val c = controller(session = { FakeSession(it, failAfterBlocks = 20, failure = CaptureFailure.OVERRUN) })
        c.start(request())
        assertEquals(FailureReason.OVERRUN, (c.awaitTerminal() as MeasurementState.Failed).reason)
    }

    @Test
    fun captureInitErrorFails() = runBlocking {
        val c = controller(session = { FakeSession(it, startError = IllegalStateException("no mic")) })
        c.start(request())
        assertEquals(MeasurementState.Failed(FailureReason.CAPTURE_ERROR, "no mic"), c.awaitTerminal())
    }

    @Test
    fun secondStartWhileActiveIsRejected() = runBlocking {
        val c = controller(sleep = { delay(it) })
        assertTrue(c.start(request(countdown = 10)))
        assertFalse(c.start(request()))
        c.abort()
        c.awaitTerminal()
        assertTrue(c.start(request(countdown = 5))) // allowed again after a terminal state
        c.abort()
    }

    @Test
    fun requestIsClampedAndRoundTripsAsJson() {
        val r = MeasurementRequest(placeId = 3, level = NoiseLevel.PARTY, durationS = 5, countdownS = 99, positionNote = "1 m")
        val n = r.normalized()
        assertEquals(30, n.durationS)
        assertEquals(30, n.countdownS)
        assertEquals(r, MeasurementRequest.fromJson(r.toJson()))
    }

    @Test
    fun encodingMappingAndHelpers() {
        assertEquals(InputEncoding.FLOAT, SampleEncoding.FLOAT.toInputEncoding())
        assertEquals(InputEncoding.PCM_16BIT, SampleEncoding.PCM_16BIT.toInputEncoding())
        assertEquals("[1.5,null]", MeasurementController.jsonArray(doubleArrayOf(1.5, Double.NEGATIVE_INFINITY)))
        assertEquals(HaStatus.TIMEOUT, MeasurementController.combinedHaStatus(HaStatus.OK, HaStatus.TIMEOUT))
        assertEquals(HaStatus.DISABLED, MeasurementController.combinedHaStatus(HaStatus.DISABLED, HaStatus.DISABLED))
        val spectrum = "[" + (0 until 27).joinToString(",") { if (it == 0) "null" else "-40.0" } + "]"
        val parsed = RoomMeasurementStore.parseSpectrum(spectrum)!!
        assertEquals(Double.NEGATIVE_INFINITY, parsed[0], 0.0)
        assertEquals(-40.0, parsed[26], 0.0)
        assertNull(RoomMeasurementStore.parseSpectrum("[1.0]"))
    }

    private companion object {
        fun report(f: CaptureFormat) = EffectsReport(
            source = "UNPROCESSED",
            unprocessedProperty = "true",
            sampleRate = f.sampleRate,
            encoding = f.encoding.name,
            bufferBytes = 0,
            agc = EffectState(false),
            ns = EffectState(false),
            aec = EffectState(false),
        )
    }
}
