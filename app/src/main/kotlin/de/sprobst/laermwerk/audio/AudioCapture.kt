package de.sprobst.laermwerk.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.AudioTimestamp
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AudioEffect
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Process
import android.util.Log
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Reasons why a running capture ends abnormally (maps to validity flags). */
enum class CaptureFailure { SILENCED, OVERRUN, CAPTURE_ERROR }

class CaptureInitException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Callbacks are invoked on the capture thread. Implementations must be fast (DSP inline is fine,
 * plan 2.3 step 4) and must not call [AudioCapture.stop] from within a callback.
 */
interface CaptureListener {
    /** Called once after the first block was read; the report contains the actual device format. */
    fun onStarted(report: EffectsReport) {}

    /** Only called for [SampleEncoding.FLOAT]. The array is reused; copy if needed. */
    fun onFloatBlock(data: FloatArray, count: Int) {}

    /** Only called for [SampleEncoding.PCM_16BIT]. The array is reused; copy if needed. */
    fun onShortBlock(data: ShortArray, count: Int) {}

    /** Capture stopped by itself; no further blocks follow. */
    fun onFailure(failure: CaptureFailure, detail: String) {}
}

/**
 * Mono microphone capture with format fallback, disabled pre-processing effects, silencing and
 * overrun detection (plan 2.3). Single use: [start] once, [stop] once.
 */
class AudioCapture(
    private val context: Context,
    private val source: CaptureSource,
    private val listener: CaptureListener,
) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val running = AtomicBoolean(false)
    private val failure = AtomicReference<Pair<CaptureFailure, String>?>(null)
    private val callbackExecutor = Executors.newSingleThreadExecutor()
    private val effects = mutableListOf<AudioEffect>()

    private var record: AudioRecord? = null
    private var thread: Thread? = null
    private var recordingCallback: AudioManager.AudioRecordingCallback? = null

    lateinit var format: CaptureFormat
        private set
    var bufferBytes: Int = 0
        private set
    @Volatile var report: EffectsReport? = null
        private set
    @Volatile var framesRead: Long = 0
        private set

    private var agc = EffectState(available = false)
    private var ns = EffectState(available = false)
    private var aec = EffectState(available = false)

    /** Opens the microphone and starts the capture thread. Throws [CaptureInitException]. */
    @SuppressLint("MissingPermission") // checked explicitly below
    fun start() {
        check(record == null) { "AudioCapture is single use" }
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            throw CaptureInitException("RECORD_AUDIO not granted")
        }
        var opened: AudioRecord? = null
        val chosen = AudioSourceSelector.selectFormat { candidate ->
            opened = tryOpen(candidate)
            opened != null
        } ?: throw CaptureInitException("No supported format for $source")
        val rec = opened!!
        format = chosen
        record = rec

        disableEffects(rec.audioSessionId)
        registerRecordingCallback(rec)

        try {
            rec.startRecording()
        } catch (e: IllegalStateException) {
            release()
            throw CaptureInitException("startRecording failed", e)
        }
        if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            release()
            throw CaptureInitException("AudioRecord not recording after start")
        }
        running.set(true)
        thread = Thread(::readLoop, "laermwerk-capture").also { it.start() }
    }

    /** Stops capture, joins the thread and releases all native resources. Idempotent. */
    fun stop() {
        running.set(false)
        try {
            record?.stop()
        } catch (_: IllegalStateException) {
        }
        thread?.let { if (it !== Thread.currentThread()) it.join(2000) }
        thread = null
        release()
    }

    @SuppressLint("MissingPermission")
    private fun tryOpen(candidate: CaptureFormat): AudioRecord? {
        val enc = candidate.encoding.toAndroid()
        val minBuf = AudioRecord.getMinBufferSize(candidate.sampleRate, AudioFormat.CHANNEL_IN_MONO, enc)
        if (minBuf <= 0) return null
        val size = AudioSourceSelector.bufferSizeBytes(minBuf, candidate)
        val rec = try {
            AudioRecord.Builder()
                .setAudioSource(source.androidSource)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(candidate.sampleRate)
                        .setEncoding(enc)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(size)
                .build()
        } catch (e: Exception) { // UnsupportedOperationException / IllegalArgumentException
            Log.i(TAG, "Format $candidate rejected: ${e.message}")
            return null
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return null
        }
        bufferBytes = size
        return rec
    }

    private fun disableEffects(sessionId: Int) {
        agc = disable(AutomaticGainControl.isAvailable()) { AutomaticGainControl.create(sessionId) }
        ns = disable(NoiseSuppressor.isAvailable()) { NoiseSuppressor.create(sessionId) }
        aec = disable(AcousticEchoCanceler.isAvailable()) { AcousticEchoCanceler.create(sessionId) }
    }

    private inline fun disable(available: Boolean, create: () -> AudioEffect?): EffectState {
        if (!available) return EffectState(available = false)
        return try {
            val effect = create() ?: return EffectState(available = true, created = false)
            effects += effect
            effect.enabled = false
            EffectState(available = true, created = true, enabledAfterDisable = effect.enabled)
        } catch (e: Exception) {
            EffectState(available = true, error = e.javaClass.simpleName + ": " + e.message)
        }
    }

    private fun registerRecordingCallback(rec: AudioRecord) {
        val cb = object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
                val own = configs.firstOrNull { it.clientAudioSessionId == rec.audioSessionId } ?: return
                if (own.isClientSilenced && running.get()) {
                    failure.compareAndSet(null, CaptureFailure.SILENCED to "client silenced by system")
                }
            }
        }
        rec.registerAudioRecordingCallback(callbackExecutor, cb)
        recordingCallback = cb
    }

    private fun readLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        val rec = record ?: return
        val blockFrames = format.sampleRate / 10
        val floatBuf = if (format.encoding == SampleEncoding.FLOAT) FloatArray(blockFrames) else null
        val shortBuf = if (format.encoding == SampleEncoding.PCM_16BIT) ShortArray(blockFrames) else null
        val monitor = OverrunMonitor(format.sampleRate, bufferBytes / format.encoding.bytesPerSample)
        val ts = AudioTimestamp()
        var lastTsCheckFrames = 0L
        var started = false

        while (running.get()) {
            val n = if (floatBuf != null) {
                rec.read(floatBuf, 0, blockFrames, AudioRecord.READ_BLOCKING)
            } else {
                rec.read(shortBuf!!, 0, blockFrames, AudioRecord.READ_BLOCKING)
            }
            if (!running.get()) break
            if (n < 0) {
                fail(CaptureFailure.CAPTURE_ERROR, "read() returned $n")
                break
            }
            if (n == 0) continue
            framesRead += n
            if (floatBuf != null) listener.onFloatBlock(floatBuf, n) else listener.onShortBlock(shortBuf!!, n)

            if (!started) {
                started = true
                val r = buildReport(rec)
                report = r
                Log.i(TAG, "Capture started: ${r.toJson()}")
                listener.onStarted(r)
            }

            // Timestamp-based overrun check roughly once per second (skip the first second).
            if (framesRead - lastTsCheckFrames >= format.sampleRate && framesRead >= format.sampleRate) {
                lastTsCheckFrames = framesRead
                if (rec.getTimestamp(ts, AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS) {
                    if (monitor.check(ts.framePosition, ts.nanoTime, framesRead)) {
                        fail(CaptureFailure.OVERRUN, "timestamp drift/backlog > 50 ms (maxDrift=${monitor.maxDriftS}s)")
                        break
                    }
                }
            }

            failure.get()?.let { (f, detail) ->
                running.set(false)
                listener.onFailure(f, detail)
                return
            }
        }
    }

    private fun fail(f: CaptureFailure, detail: String) {
        Log.w(TAG, "Capture failed: $f $detail")
        running.set(false)
        failure.compareAndSet(null, f to detail)
        listener.onFailure(f, detail)
    }

    private fun buildReport(rec: AudioRecord): EffectsReport {
        val cfg: AudioRecordingConfiguration? = try {
            rec.activeRecordingConfiguration
        } catch (_: Exception) {
            null
        }
        val device: AudioDeviceInfo? = cfg?.audioDevice ?: rec.routedDevice
        return EffectsReport(
            source = source.name,
            unprocessedProperty = unprocessedProperty(audioManager),
            sampleRate = format.sampleRate,
            encoding = format.encoding.name,
            bufferBytes = bufferBytes,
            agc = agc,
            ns = ns,
            aec = aec,
            clientEffects = cfg?.clientEffects?.map { it.toInfo() },
            deviceEffects = cfg?.effects?.map { it.toInfo() },
            deviceFormat = cfg?.format?.toInfo(),
            clientFormat = cfg?.clientFormat?.toInfo(),
            inputDeviceType = device?.type,
            inputDeviceName = device?.productName?.toString(),
            silencedAtStart = cfg?.isClientSilenced,
        )
    }

    private fun release() {
        recordingCallback?.let { cb -> record?.unregisterAudioRecordingCallback(cb) }
        recordingCallback = null
        effects.forEach { runCatching { it.release() } }
        effects.clear()
        record?.release()
        record = null
        callbackExecutor.shutdown()
    }

    companion object {
        private const val TAG = "LaermwerkCapture"

        fun unprocessedProperty(am: AudioManager): String? =
            am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED)

        /** Source selection for this device, honouring an optional override. */
        fun selectSource(context: Context, override: CaptureSource? = null): CaptureSource =
            AudioSourceSelector.selectSource(
                unprocessedProperty(context.getSystemService(AudioManager::class.java)),
                override,
            )
    }
}

internal fun SampleEncoding.toAndroid(): Int = when (this) {
    SampleEncoding.FLOAT -> AudioFormat.ENCODING_PCM_FLOAT
    SampleEncoding.PCM_16BIT -> AudioFormat.ENCODING_PCM_16BIT
}

private fun AudioEffect.Descriptor.toInfo() =
    EffectInfo(name = name ?: "", type = type?.toString() ?: "", implementor = implementor ?: "")

private fun AudioFormat.toInfo() = FormatInfo(sampleRate, encoding, channelMask)
