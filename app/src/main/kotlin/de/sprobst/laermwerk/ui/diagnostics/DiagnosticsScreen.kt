package de.sprobst.laermwerk.ui.diagnostics

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MicrophoneInfo
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import de.sprobst.laermwerk.R
import de.sprobst.laermwerk.audio.AudioCapture
import de.sprobst.laermwerk.audio.CaptureFailure
import de.sprobst.laermwerk.audio.CaptureInitException
import de.sprobst.laermwerk.audio.CaptureListener
import de.sprobst.laermwerk.audio.CaptureSource
import de.sprobst.laermwerk.audio.EffectsReport
import java.util.Locale
import kotlin.math.log10

private const val TAG = "LaermwerkDiag"

/**
 * Minimal diagnostics (T08): UNPROCESSED property, chosen source/format, effects, device format,
 * microphone info and a live unweighted dBFS(RMS) value. Also logs the 1-s Leq to logcat
 * (tag LaermwerkDiag) so device probes (T11) can read levels via adb.
 *
 * @param initialOverride null = automatic source selection
 * @param autoStart start capturing immediately (debug intent)
 */
@Composable
fun DiagnosticsScreen(initialOverride: CaptureSource? = null, autoStart: Boolean = false) {
    val context = LocalContext.current
    val audioManager = remember { context.getSystemService(AudioManager::class.java) }
    val property = remember { AudioCapture.unprocessedProperty(audioManager) }
    val mics = remember { microphoneSummary(audioManager) }

    var override by remember { mutableStateOf(initialOverride) }
    var running by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<EffectsReport?>(null) }
    var liveDb by remember { mutableStateOf<Double?>(null) }
    var status by remember { mutableStateOf("idle") }
    var capture by remember { mutableStateOf<AudioCapture?>(null) }
    var hasPermission by remember { mutableStateOf(hasMicPermission(context)) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasPermission = it
    }

    fun stopCapture() {
        capture?.stop()
        capture = null
        running = false
    }

    fun startCapture() {
        if (!hasMicPermission(context)) {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        val main = Handler(Looper.getMainLooper())
        val onReport: (EffectsReport) -> Unit = { r -> main.post { report = r; status = "running" } }
        val source = AudioCapture.selectSource(context, override)
        val meter = BlockMeter { db, secondDb ->
            main.post { liveDb = db }
            if (secondDb != null) Log.i(TAG, String.format(Locale.ROOT, "leq1s_dbfs=%.2f", secondDb))
        }
        val c = AudioCapture(context, source, object : CaptureListener {
            override fun onStarted(report: EffectsReport) = onReport(report)
            override fun onFloatBlock(data: FloatArray, count: Int) = meter.addFloat(data, count)
            override fun onShortBlock(data: ShortArray, count: Int) = meter.addShort(data, count)
            override fun onFailure(failure: CaptureFailure, detail: String) {
                main.post { status = "failed: $failure ($detail)" }
            }
        })
        try {
            c.start()
            capture = c
            running = true
            status = "starting"
        } catch (e: CaptureInitException) {
            status = "init failed: ${e.message}"
            Log.w(TAG, "init failed", e)
        }
    }

    DisposableEffect(Unit) { onDispose { stopCapture() } }
    LaunchedEffect(autoStart, hasPermission) {
        if (autoStart && hasPermission && capture == null) startCapture()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(12.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(R.string.nav_diagnostics), style = MaterialTheme.typography.titleLarge)
        Text("PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED = $property")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = override == null, onClick = { override = null }, label = { Text("Auto") }, enabled = !running)
            CaptureSource.entries.forEach { s ->
                FilterChip(selected = override == s, onClick = { override = s }, label = { Text(s.name) }, enabled = !running)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { startCapture() }, enabled = !running) { Text("Start") }
            Button(onClick = { stopCapture(); status = "stopped" }, enabled = running) { Text("Stop") }
        }
        Text("Status: $status")
        Text(
            "Live: " + (liveDb?.let { String.format(Locale.ROOT, "%.1f dBFS (Z, RMS 100 ms)", it) } ?: "–"),
            style = MaterialTheme.typography.headlineSmall,
        )
        report?.let { r ->
            Text("Quelle: ${r.source}  Format: ${r.sampleRate} Hz ${r.encoding}  Puffer: ${r.bufferBytes} B")
            Text("AGC: ${r.agc}\nNS: ${r.ns}\nAEC: ${r.aec}", fontFamily = FontFamily.Monospace)
            Text("Client-Effekte: ${r.clientEffects?.joinToString { it.name } ?: "n/a"}")
            Text("Geräte-Effekte: ${r.deviceEffects?.joinToString { it.name } ?: "n/a"}")
            Text("Device-Format: ${r.deviceFormat ?: "n/a"}\nClient-Format: ${r.clientFormat ?: "n/a"}")
            Text("Eingang: ${r.inputDeviceName} (Typ ${r.inputDeviceType}), silenced=${r.silencedAtStart}")
        }
        Text("Mikrofone:", style = MaterialTheme.typography.titleMedium)
        Text(mics, fontFamily = FontFamily.Monospace)
    }
}

private fun hasMicPermission(context: Context) =
    context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

private fun microphoneSummary(am: AudioManager): String = try {
    am.microphones.joinToString("\n") { m ->
        val sens = if (m.sensitivity == MicrophoneInfo.SENSITIVITY_UNKNOWN) "?" else "%.1f".format(Locale.ROOT, m.sensitivity)
        val maxSpl = if (m.maxSpl == MicrophoneInfo.SPL_UNKNOWN) "?" else "%.1f".format(Locale.ROOT, m.maxSpl)
        val minSpl = if (m.minSpl == MicrophoneInfo.SPL_UNKNOWN) "?" else "%.1f".format(Locale.ROOT, m.minSpl)
        "#${m.id} ${m.description} type=${m.type} loc=${m.location} dir=${m.directionality} " +
            "sens=$sens dBFS maxSpl=$maxSpl minSpl=$minSpl fr=${m.frequencyResponse.size}pts"
    }.ifEmpty { "keine" }
} catch (e: Exception) {
    "Fehler: ${e.message}"
}

/** Per-block RMS in dBFS plus an energetic 1-s average (called on the capture thread). */
private class BlockMeter(private val onLevel: (blockDb: Double, secondDb: Double?) -> Unit) {
    private var secSum = 0.0
    private var secCount = 0
    private val samplesPerSecond = 10 // blocks of 100 ms

    private var blocks = 0

    fun addFloat(data: FloatArray, count: Int) {
        var sum = 0.0
        for (i in 0 until count) { val x = data[i].toDouble(); sum += x * x }
        emit(sum, count)
    }

    fun addShort(data: ShortArray, count: Int) {
        var sum = 0.0
        for (i in 0 until count) { val x = data[i] / 32768.0; sum += x * x }
        emit(sum, count)
    }

    private fun emit(sum: Double, count: Int) {
        secSum += sum
        secCount += count
        blocks++
        var second: Double? = null
        if (blocks == samplesPerSecond) {
            second = toDb(secSum / secCount)
            secSum = 0.0; secCount = 0; blocks = 0
        }
        onLevel(toDb(sum / count), second)
    }

    private fun toDb(meanSquare: Double) = 10 * log10(maxOf(meanSquare, 1e-20))
}
