package de.sprobst.laermwerk.service

import de.sprobst.laermwerk.audio.AudioSourceSelector
import de.sprobst.laermwerk.audio.CaptureFailure
import de.sprobst.laermwerk.audio.CaptureFormat
import de.sprobst.laermwerk.audio.CaptureListener
import de.sprobst.laermwerk.audio.EffectsReport
import de.sprobst.laermwerk.audio.SampleEncoding
import de.sprobst.laermwerk.data.Calibration
import de.sprobst.laermwerk.data.HaStatus
import de.sprobst.laermwerk.data.Measurement
import de.sprobst.laermwerk.data.MeasurementStatus
import de.sprobst.laermwerk.dsp.analysis.InputEncoding
import de.sprobst.laermwerk.dsp.analysis.MeasurementAnalyzer
import de.sprobst.laermwerk.dsp.analysis.MeasurementResult
import de.sprobst.laermwerk.dsp.analysis.SystemFloorRef
import de.sprobst.laermwerk.dsp.analysis.ValidityFlag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import de.sprobst.laermwerk.dsp.spectrum.SpectrogramAccumulator
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/** One microphone capture run; [de.sprobst.laermwerk.audio.AudioCapture] in production, fakes in tests. */
interface CaptureSession {
    /** Capture source name (`CaptureSource.name`), known before [start]. */
    val source: String

    /** Opens the microphone and starts delivering blocks to the listener. Throws on failure. */
    fun start(): CaptureFormat

    /** Stops delivery and joins the capture thread; idempotent. */
    fun stop()
}

fun interface CaptureSessionFactory {
    fun open(listener: CaptureListener): CaptureSession
}

/** Persistence needed by a measurement run (Room in production). */
interface MeasurementStore {
    suspend fun floor(source: String, sampleRate: Int, encoding: String): SystemFloorRef?
    suspend fun calibration(source: String, sampleRate: Int, encoding: String): Calibration?
    suspend fun insertDraft(measurement: Measurement): Long
}

data class DeviceInfo(val model: String, val appVersion: String)

/**
 * Owns the measurement flow (plan 2.6): countdown -> capture + streaming analysis -> HA end state ->
 * DRAFT insert. App singleton (see [MeasurementRuntime]); the foreground service only keeps the
 * process alive and mirrors [state] into the notification. ViewModels only collect [state].
 */
class MeasurementController(
    private val captureFactory: CaptureSessionFactory,
    private val store: MeasurementStore,
    private val deviceInfo: DeviceInfo,
    private val ha: HaStateSource = NoOpHaStateSource,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val clock: () -> Long = System::currentTimeMillis,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    /** Extra time beyond the expected capture length before a stalled capture counts as an error. */
    private val stallGraceMs: Long = 20_000,
) {
    private val _state = MutableStateFlow<MeasurementState>(MeasurementState.Idle)
    val state: StateFlow<MeasurementState> = _state.asStateFlow()

    private val _spectrogram = MutableStateFlow<List<FloatArray>>(emptyList())

    /**
     * Live "Soundteppich": the newest [SPECTROGRAM_COLUMNS] third-octave columns (oldest first, one per 250 ms,
     * [ThirdOctaveBands.COUNT] dBFS values each). Display only; cleared at every start.
     */
    val spectrogram: StateFlow<List<FloatArray>> = _spectrogram.asStateFlow()

    private val lock = Any()
    private var job: Job? = null

    /** Request of the current or last measurement (for notification texts). */
    @Volatile
    var currentRequest: MeasurementRequest? = null
        private set

    /**
     * Starts countdown and measurement. Returns false if one is already active.
     * Call only from [MeasurementService] after `startForeground` (microphone FGS rules).
     */
    fun start(request: MeasurementRequest): Boolean = synchronized(lock) {
        if (_state.value.isActive) return false
        val req = request.normalized()
        currentRequest = req
        _state.value = MeasurementState.Countdown(req.countdownS, req.countdownS)
        _spectrogram.value = emptyList()
        val j = scope.launch { run(req) }
        job = j
        // Covers a job cancelled before its body ran (run() handles every other path itself).
        j.invokeOnCompletion { cause ->
            synchronized(lock) {
                if (cause != null && job === j && _state.value.isActive) {
                    _state.value = MeasurementState.Failed(FailureReason.ABORTED, null)
                }
            }
        }
        true
    }

    /** Aborts countdown or recording (-> Failed(ABORTED)); ignored once the result is being stored. */
    fun abort() {
        synchronized(lock) {
            val j = job ?: return
            if (j.isActive && _state.value !is MeasurementState.Finishing) j.cancel(AbortSignal())
        }
    }

    /** Returns to [MeasurementState.Idle] after the UI has consumed Finished/Failed. */
    fun reset() {
        synchronized(lock) { if (!_state.value.isActive) _state.value = MeasurementState.Idle }
    }

    /** The service could not enter the foreground; nothing was started. */
    fun reportStartFailure(detail: String) {
        synchronized(lock) {
            if (!_state.value.isActive) _state.value = MeasurementState.Failed(FailureReason.CAPTURE_ERROR, detail)
        }
    }

    private suspend fun run(req: MeasurementRequest) {
        var session: CaptureSession? = null
        try {
            val terminal = coroutineScope {
                // HA start state is read in parallel to the countdown (plan 2.6).
                val haStart = async { readHa() }
                for (s in req.countdownS downTo 1) {
                    _state.value = MeasurementState.Countdown(s, req.countdownS)
                    sleep(1000L)
                }

                val targetFrames = { fs: Int -> ((req.durationS + DISCARD_S) * fs).toLong() }
                val onColumn = { col: DoubleArray ->
                    val f = FloatArray(col.size) { col[it].toFloat() }
                    _spectrogram.update { (it + listOf(f)).takeLast(SPECTROGRAM_COLUMNS) }
                }
                val pipeline = Pipeline(targetFrames, onColumn) { analysed, fs, live, offset ->
                    // CAS so a late block can never overwrite Finishing/Failed set by another thread.
                    val cur = _state.value
                    if (cur is MeasurementState.Running) {
                        _state.compareAndSet(
                            cur,
                            MeasurementState.Running(
                                elapsedS = (analysed.toDouble() / fs - DISCARD_S).coerceIn(0.0, req.durationS.toDouble()),
                                durationS = req.durationS,
                                liveLafDbfs = live,
                                calibrationOffsetDb = offset,
                            ),
                        )
                    }
                }
                val s = captureFactory.open(pipeline)
                session = s
                val refs = prefetch(s.source)

                val startedAt = clock()
                val format = try {
                    withContext(ioDispatcher) { s.start() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    return@coroutineScope MeasurementState.Failed(FailureReason.CAPTURE_ERROR, e.message ?: e.javaClass.simpleName)
                }
                val ref = refs[format]
                val analyzer = MeasurementAnalyzer(format.sampleRate, format.encoding.toInputEncoding(), ref?.floor, DISCARD_S)
                _state.value = MeasurementState.Running(0.0, req.durationS, Double.NEGATIVE_INFINITY, ref?.calibration?.offsetDb)
                pipeline.attach(analyzer, ref?.calibration?.offsetDb)

                val expectedMs = (req.durationS + DISCARD_S).toLong() * 1000L
                val outcome = withTimeoutOrNull(expectedMs + stallGraceMs) { pipeline.done.await() }
                    ?: Outcome.Failure(FailureReason.CAPTURE_ERROR, "capture stalled")
                withContext(ioDispatcher) { s.stop() }
                session = null
                val endedAt = clock()
                if (outcome is Outcome.Failure) return@coroutineScope MeasurementState.Failed(outcome.reason, outcome.detail)

                _state.value = MeasurementState.Finishing
                withContext(NonCancellable) {
                    val result = analyzer.finish()
                    if (result.laeqDbfs.isNaN()) {
                        return@withContext MeasurementState.Failed(FailureReason.CAPTURE_ERROR, "no samples analysed")
                    }
                    val haEnd = readHa()
                    val m = buildMeasurement(
                        req, s.source, format, startedAt, endedAt, result, haStart.await(), haEnd,
                        ref?.calibration, pipeline.reportJson,
                    )
                    MeasurementState.Finished(store.insertDraft(m))
                }
            }
            _state.value = terminal
        } catch (e: CancellationException) {
            _state.value = MeasurementState.Failed(FailureReason.ABORTED, null)
            throw e
        } catch (e: Exception) {
            _state.value = MeasurementState.Failed(FailureReason.CAPTURE_ERROR, e.message ?: e.javaClass.simpleName)
        } finally {
            session?.let { runCatching { it.stop() } }
        }
    }

    private suspend fun readHa(): HaSnapshot = try {
        ha.read()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        HaSnapshot(HaStatus.UNKNOWN)
    }

    private class FormatRefs(val floor: SystemFloorRef?, val calibration: Calibration?)

    /** Floor and calibration for every format the capture may choose, so the analyzer starts without I/O. */
    private suspend fun prefetch(source: String): Map<CaptureFormat, FormatRefs> =
        AudioSourceSelector.FORMAT_CANDIDATES.associateWith { f ->
            FormatRefs(
                floor = store.floor(source, f.sampleRate, f.encoding.name),
                calibration = store.calibration(source, f.sampleRate, f.encoding.name),
            )
        }

    private fun buildMeasurement(
        req: MeasurementRequest,
        source: String,
        format: CaptureFormat,
        startedAt: Long,
        endedAt: Long,
        r: MeasurementResult,
        haStart: HaSnapshot,
        haEnd: HaSnapshot,
        calibration: Calibration?,
        reportJson: String?,
    ): Measurement {
        var flags = r.flags
        val haStatus = combinedHaStatus(haStart.status, haEnd.status)
        if (haStatus != HaStatus.OK && haStatus != HaStatus.DISABLED) flags = flags or ValidityFlag.HA_UNKNOWN.mask
        if (haStart.status == HaStatus.OK && haEnd.status == HaStatus.OK && haStart.level != haEnd.level) {
            flags = flags or ValidityFlag.HA_LEVEL_CHANGED.mask
        }
        val lastChanged = haStart.levelLastChanged
        if (lastChanged != null && startedAt - lastChanged < LEVEL_SETTLE_MS) {
            flags = flags or ValidityFlag.LEVEL_RECENTLY_CHANGED.mask
        }
        if (calibration == null) flags = flags or ValidityFlag.UNCALIBRATED.mask

        return Measurement(
            status = MeasurementStatus.DRAFT,
            startedAt = startedAt,
            endedAt = endedAt,
            durationS = r.durationS,
            placeId = req.placeId,
            positionNote = req.positionNote,
            levelChosen = req.level,
            haStatus = haStatus,
            haLevelStart = haStart.level,
            haLevelEnd = haEnd.level,
            relVentStart = haStart.relVent,
            relVentEnd = haEnd.relVent,
            bypassStart = haStart.bypass,
            bypassEnd = haEnd.bypass,
            haLevelLastChanged = haStart.levelLastChanged,
            laeqDbfs = r.laeqDbfs,
            lafmaxDbfs = r.lafmaxDbfs.orFallback(r.laeqDbfs),
            lafminDbfs = r.lafminDbfs.orFallback(r.laeqDbfs),
            l10Dbfs = r.l10Dbfs.orFallback(r.laeqDbfs),
            l90Dbfs = r.l90Dbfs.orFallback(r.laeqDbfs),
            l95Dbfs = r.l95Dbfs.orFallback(r.laeqDbfs),
            calibrationOffsetDb = calibration?.offsetDb,
            calibrationId = calibration?.id,
            spectrumZJson = jsonArray(r.spectrumZDbfs),
            blockLeqJson = jsonArray(r.blockLeqDbfs),
            peakHz = r.peakHz,
            peakProminenceDb = r.peakProminenceDb,
            tonalBandsJson = JsonArray(r.tonalBandIndices.map { JsonPrimitive(it) }).toString(),
            floorLaeqDbfs = r.floorLaeqDbfs,
            flags = flags,
            audioSource = source,
            sampleRate = format.sampleRate,
            encoding = format.encoding.name,
            effectiveBits = r.effectiveBits,
            effectsJson = reportJson ?: "{}",
            deviceModel = deviceInfo.model,
            appVersion = deviceInfo.appVersion,
            note = req.note,
            purpose = req.purpose,
            seriesId = req.seriesId,
            seriesStep = req.seriesStep,
        )
    }

    internal sealed interface Outcome {
        data object Completed : Outcome
        data class Failure(val reason: FailureReason, val detail: String?) : Outcome
    }

    /**
     * Runs on the capture thread: feeds the analyzer inline (plan 2.3 step 4) until the target
     * number of frames (duration + discarded warm-up) is reached, then signals [done].
     */
    private class Pipeline(
        private val targetFrames: (Int) -> Long,
        private val onColumn: (DoubleArray) -> Unit,
        private val onProgress: (analysed: Long, fs: Int, live: Double, offset: Double?) -> Unit,
    ) : CaptureListener {
        val done = CompletableDeferred<Outcome>()

        @Volatile private var analyzer: MeasurementAnalyzer? = null
        @Volatile private var offset: Double? = null
        private var spectrogram: SpectrogramAccumulator? = null
        @Volatile var reportJson: String? = null
            private set
        private var analysed = 0L
        private var target = Long.MAX_VALUE

        fun attach(a: MeasurementAnalyzer, calibrationOffset: Double?) {
            target = targetFrames(a.fs)
            spectrogram = SpectrogramAccumulator(a.fs, onColumn = onColumn)
            offset = calibrationOffset
            analyzer = a // volatile write publishes target/offset
        }

        override fun onStarted(report: EffectsReport) {
            reportJson = report.toJson()
        }

        override fun onFloatBlock(data: FloatArray, count: Int) {
            val a = analyzer ?: return // blocks before attach() are warm-up and dropped
            if (done.isCompleted) return
            val n = minOf(count.toLong(), target - analysed).toInt()
            if (n > 0) {
                a.process(data, n)
                spectrogram?.push(data, n)
            }
            advance(a, n)
        }

        override fun onShortBlock(data: ShortArray, count: Int) {
            val a = analyzer ?: return
            if (done.isCompleted) return
            val n = minOf(count.toLong(), target - analysed).toInt()
            if (n > 0) {
                a.process(data, n)
                spectrogram?.push(data, n)
            }
            advance(a, n)
        }

        private fun advance(a: MeasurementAnalyzer, n: Int) {
            analysed += n
            onProgress(analysed, a.fs, a.liveLafDb(), offset)
            if (analysed >= target) done.complete(Outcome.Completed)
        }

        override fun onFailure(failure: CaptureFailure, detail: String) {
            val reason = when (failure) {
                CaptureFailure.SILENCED -> FailureReason.SILENCED
                CaptureFailure.OVERRUN -> FailureReason.OVERRUN
                CaptureFailure.CAPTURE_ERROR -> FailureReason.CAPTURE_ERROR
            }
            done.complete(Outcome.Failure(reason, detail))
        }
    }

    private class AbortSignal : CancellationException("measurement aborted")

    companion object {
        /** Warm-up discarded by the analyzer (plan C4). */
        const val DISCARD_S = 1.0

        /** Columns kept for the live spectrogram: 120 x 250 ms = the last 30 s. */
        const val SPECTROGRAM_COLUMNS = 120

        /** Level changes closer than this before the start flag LEVEL_RECENTLY_CHANGED (plan C19). */
        const val LEVEL_SETTLE_MS = 120_000L

        /** Worst of start/end: an error at either end wins over OK. */
        fun combinedHaStatus(start: HaStatus, end: HaStatus): HaStatus = when {
            start == HaStatus.DISABLED && end == HaStatus.DISABLED -> HaStatus.DISABLED
            start != HaStatus.OK && start != HaStatus.DISABLED -> start
            end != HaStatus.OK && end != HaStatus.DISABLED -> end
            else -> HaStatus.OK
        }

        private fun Double.orFallback(fallback: Double) = if (isNaN()) fallback else this

        /** Non-finite values (empty bands) are stored as JSON null. */
        internal fun jsonArray(values: DoubleArray): String =
            JsonArray(values.map { if (it.isFinite()) JsonPrimitive(it) else JsonNull }).toString()
    }
}

/** Maps the app's capture encoding to the DSP input encoding. */
fun SampleEncoding.toInputEncoding(): InputEncoding = when (this) {
    SampleEncoding.FLOAT -> InputEncoding.FLOAT
    SampleEncoding.PCM_16BIT -> InputEncoding.PCM_16BIT
}
