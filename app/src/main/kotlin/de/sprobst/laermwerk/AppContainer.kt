package de.sprobst.laermwerk

import android.content.Context
import de.sprobst.laermwerk.data.CalibrationRepository
import de.sprobst.laermwerk.data.KeystoreSecretStore
import de.sprobst.laermwerk.data.LaermwerkDatabase
import de.sprobst.laermwerk.data.LoudMarkRepository
import de.sprobst.laermwerk.data.MeasurementRepository
import de.sprobst.laermwerk.data.PlaceRepository
import de.sprobst.laermwerk.data.SecretStore
import de.sprobst.laermwerk.data.SeriesRepository
import de.sprobst.laermwerk.data.SettingsRepository
import de.sprobst.laermwerk.data.SystemFloorRepository
import de.sprobst.laermwerk.ha.HaConnectionTester
import de.sprobst.laermwerk.ha.HaStateReader
import de.sprobst.laermwerk.ui.permissions.AppPermission
import de.sprobst.laermwerk.ui.permissions.isGranted
import kotlinx.coroutines.flow.first
import de.sprobst.laermwerk.ha.WebhookPusher
import de.sprobst.laermwerk.service.HaStateSource
import de.sprobst.laermwerk.service.MeasurementController
import de.sprobst.laermwerk.service.MeasurementRequest
import de.sprobst.laermwerk.service.MeasurementRuntime
import de.sprobst.laermwerk.service.MeasurementService
import de.sprobst.laermwerk.service.NoOpHaStateSource

/** Starts and aborts measurements; the real implementation goes through the foreground service. */
interface MeasurementActions {
    /** Call only after RECORD_AUDIO (and POST_NOTIFICATIONS on API 33+) were granted. */
    fun start(request: MeasurementRequest)

    fun abort()

    /** Back to Idle after the UI consumed Finished/Failed. */
    fun reset()
}

/** Default for tests that never start a measurement. */
object NoOpMeasurementActions : MeasurementActions {
    override fun start(request: MeasurementRequest) = Unit
    override fun abort() = Unit
    override fun reset() = Unit
}

private class ServiceMeasurementActions(private val context: Context) : MeasurementActions {
    override fun start(request: MeasurementRequest) {
        // A stale Finished/Failed must not show up on the new measuring screen.
        reset()
        MeasurementService.start(context, request)
    }

    override fun abort() = MeasurementService.abort(context)
    override fun reset() = MeasurementRuntime.controller(context).reset()
}

/**
 * Manual dependency container (plan 2.1); tests pass an in-memory database and fake stores.
 * Production code uses [create], which shares the Room instance with the measurement service.
 */
class AppContainer(
    val database: LaermwerkDatabase,
    val settingsRepository: SettingsRepository,
    val secretStore: SecretStore,
    private val controllerProvider: () -> MeasurementController = {
        error("no MeasurementController configured")
    },
    val measurementActions: MeasurementActions = NoOpMeasurementActions,
    /** Reads HA for "Zu laut" marks; no-op by default (tests). */
    val haStateSource: HaStateSource = NoOpHaStateSource,
    /** Null = webhook not wired (tests). */
    val webhookPusher: WebhookPusher? = null,
    /** Null = connection test not wired (tests). */
    val haConnectionTester: HaConnectionTester? = null,
) {
    val measurementRepository = MeasurementRepository(database)
    val placeRepository = PlaceRepository(database)
    val seriesRepository = SeriesRepository(database)
    val loudMarkRepository = LoudMarkRepository(database)
    val systemFloorRepository = SystemFloorRepository(database)
    val calibrationRepository = CalibrationRepository(database)

    /** Process-wide controller; resolved lazily so screens without measurements never create it. */
    val measurementController: MeasurementController get() = controllerProvider()

    companion object {
        /** One Room instance for UI and service: [MeasurementRuntime.database]. */
        fun create(context: Context): AppContainer {
            val app = context.applicationContext
            val settings = SettingsRepository(app)
            val secrets = KeystoreSecretStore(app)
            return AppContainer(
                database = MeasurementRuntime.database(app),
                settingsRepository = settings,
                secretStore = secrets,
                controllerProvider = { MeasurementRuntime.controller(app) },
                measurementActions = ServiceMeasurementActions(app),
                haStateSource = HaStateReader(
                    settings = { settings.observe().first() },
                    secrets = secrets,
                    localNetworkAllowed = { isGranted(app, AppPermission.LocalNetwork) },
                ),
                webhookPusher = WebhookPusher(settings, secrets),
                haConnectionTester = HaConnectionTester(secrets),
            )
        }
    }
}
