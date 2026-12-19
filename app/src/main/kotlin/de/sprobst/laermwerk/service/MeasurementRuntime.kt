package de.sprobst.laermwerk.service

import android.content.Context
import android.os.Build
import androidx.annotation.VisibleForTesting
import de.sprobst.laermwerk.audio.AudioCapture
import de.sprobst.laermwerk.audio.CaptureFormat
import de.sprobst.laermwerk.audio.CaptureListener
import de.sprobst.laermwerk.audio.CaptureSource
import de.sprobst.laermwerk.data.Calibration
import de.sprobst.laermwerk.data.CalibrationRepository
import de.sprobst.laermwerk.data.LaermwerkDatabase
import de.sprobst.laermwerk.data.Measurement
import de.sprobst.laermwerk.data.KeystoreSecretStore
import de.sprobst.laermwerk.data.MeasurementRepository
import de.sprobst.laermwerk.data.SettingsRepository
import de.sprobst.laermwerk.ha.HaStateReader
import de.sprobst.laermwerk.ui.permissions.AppPermission
import de.sprobst.laermwerk.ui.permissions.isGranted
import de.sprobst.laermwerk.data.SystemFloorRepository
import de.sprobst.laermwerk.dsp.analysis.SystemFloorRef
import de.sprobst.laermwerk.dsp.spectrum.ThirdOctaveBands
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/**
 * Process-wide singletons for the measurement flow. The controller must outlive activities and the
 * service instance, and the database must be shared so Room invalidation reaches every observer
 * (AppContainer should use [database] instead of creating its own instance).
 */
object MeasurementRuntime {
    @Volatile private var db: LaermwerkDatabase? = null
    @Volatile private var controller: MeasurementController? = null

    fun database(context: Context): LaermwerkDatabase =
        db ?: synchronized(this) {
            db ?: LaermwerkDatabase.create(context.applicationContext).also { db = it }
        }

    fun controller(context: Context): MeasurementController =
        controller ?: synchronized(this) {
            controller ?: create(context.applicationContext).also { controller = it }
        }

    /** Replaces the controller (tests, the real controller uses [HaStateReader]). */
    @VisibleForTesting
    fun install(c: MeasurementController) {
        synchronized(this) { controller = c }
    }

    private fun create(app: Context): MeasurementController {
        val database = database(app)
        return MeasurementController(
            captureFactory = { listener -> AudioCaptureSession(app, AudioCapture.selectSource(app), listener) },
            store = RoomMeasurementStore(database),
            ha = HaStateReader(
                settings = { SettingsRepository(app).observe().first() },
                secrets = KeystoreSecretStore(app),
                localNetworkAllowed = { isGranted(app, AppPermission.LocalNetwork) },
            ),
            deviceInfo = DeviceInfo(
                model = "${Build.MANUFACTURER} ${Build.MODEL}",
                appVersion = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }
                    .getOrNull() ?: "unknown",
            ),
        )
    }
}

/** [CaptureSession] backed by the real [AudioCapture]. */
class AudioCaptureSession(
    context: Context,
    private val captureSource: CaptureSource,
    listener: CaptureListener,
) : CaptureSession {
    private val capture = AudioCapture(context, captureSource, listener)

    override val source: String get() = captureSource.name

    override fun start(): CaptureFormat {
        capture.start()
        return capture.format
    }

    override fun stop() = capture.stop()
}

/** [MeasurementStore] on Room; keys are `CaptureSource.name` / `SampleEncoding.name`. */
class RoomMeasurementStore(db: LaermwerkDatabase) : MeasurementStore {
    private val measurements = MeasurementRepository(db)
    private val floors = SystemFloorRepository(db)
    private val calibrations = CalibrationRepository(db)

    override suspend fun floor(source: String, sampleRate: Int, encoding: String): SystemFloorRef? =
        floors.observeLatest(source, sampleRate, encoding).first()?.let {
            SystemFloorRef(it.laeqDbfs, parseSpectrum(it.spectrumZJson))
        }

    override suspend fun calibration(source: String, sampleRate: Int, encoding: String): Calibration? =
        calibrations.observeActive(source, sampleRate, encoding).first()

    override suspend fun insertDraft(measurement: Measurement): Long = measurements.insertDraft(measurement)

    companion object {
        /** Parses a stored Z spectrum; null entries mean "no energy". Wrong length -> null. */
        fun parseSpectrum(json: String): DoubleArray? = runCatching {
            val values = Json.parseToJsonElement(json).jsonArray.map {
                it.jsonPrimitive.doubleOrNull ?: Double.NEGATIVE_INFINITY
            }
            values.takeIf { it.size == ThirdOctaveBands.COUNT }?.toDoubleArray()
        }.getOrNull()
    }
}
