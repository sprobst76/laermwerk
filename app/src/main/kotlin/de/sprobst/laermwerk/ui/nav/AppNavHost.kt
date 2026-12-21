package de.sprobst.laermwerk.ui.nav

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.runtime.rememberCoroutineScope
import de.sprobst.laermwerk.export.ExportDownloads
import de.sprobst.laermwerk.export.ExportShare
import de.sprobst.laermwerk.export.MediaStoreDownloadsWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import de.sprobst.laermwerk.AppContainer
import de.sprobst.laermwerk.R
import de.sprobst.laermwerk.audio.CaptureSource
import de.sprobst.laermwerk.data.MeasurementPurpose
import de.sprobst.laermwerk.ui.calibration.CalibrationResultScreen
import de.sprobst.laermwerk.ui.calibration.CalibrationResultViewModel
import de.sprobst.laermwerk.ui.calibration.CalibrationScreen
import de.sprobst.laermwerk.ui.calibration.CalibrationViewModel
import de.sprobst.laermwerk.ui.calibration.CalibrationModel
import de.sprobst.laermwerk.ui.compare.CompareScreen
import de.sprobst.laermwerk.ui.compare.CompareViewModel
import de.sprobst.laermwerk.ui.diagnostics.DiagnosticsScreen
import de.sprobst.laermwerk.ui.home.HomeScreen
import de.sprobst.laermwerk.ui.help.HelpScreen
import de.sprobst.laermwerk.ui.home.HistoryScreen
import de.sprobst.laermwerk.ui.home.HomeViewModel
import de.sprobst.laermwerk.ui.measure.MeasureSetupScreen
import de.sprobst.laermwerk.ui.loudmark.LoudMarkScreen
import de.sprobst.laermwerk.ui.common.HaTexts
import de.sprobst.laermwerk.ui.loudmark.LoudMarkViewModel
import de.sprobst.laermwerk.service.MeasurementRequest
import de.sprobst.laermwerk.ui.measure.MeasureSetupViewModel
import de.sprobst.laermwerk.ui.measure.MeasuringScreen
import de.sprobst.laermwerk.ui.measure.ResultScreen
import de.sprobst.laermwerk.ui.measure.ResultViewModel
import de.sprobst.laermwerk.ui.permissions.AppPermission
import de.sprobst.laermwerk.ui.permissions.PermissionGate
import de.sprobst.laermwerk.ui.drafts.DraftsScreen
import de.sprobst.laermwerk.ui.drafts.DraftsViewModel
import de.sprobst.laermwerk.export.ExportExtras
import de.sprobst.laermwerk.ui.changes.ChangesScreen
import de.sprobst.laermwerk.ui.changes.ChangesViewModel
import de.sprobst.laermwerk.ui.report.ReportScreen
import de.sprobst.laermwerk.ui.report.ReportViewModel
import de.sprobst.laermwerk.ui.series.SeriesScreen
import de.sprobst.laermwerk.ui.series.SeriesSetupScreen
import de.sprobst.laermwerk.ui.series.SeriesViewModel
import de.sprobst.laermwerk.ui.settings.SettingsScreen

/**
 * Navigation graph of the app. Diagnostics is only reachable through the debug intent
 * (see [de.sprobst.laermwerk.MainActivity.startDestination]).
 */
@Composable
fun AppNavHost(
    container: AppContainer,
    startDestination: Any = HomeRoute,
) {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = startDestination) {
        composable<HomeRoute> {
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            val viewModel: HomeViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        HomeViewModel(container.measurementRepository, container.placeRepository)
                    }
                },
            )
            val loudMarkViewModel: LoudMarkViewModel = viewModel(
                key = "home-loud-mark",
                factory = viewModelFactory {
                    initializer {
                        LoudMarkViewModel(
                            container.loudMarkRepository,
                            container.placeRepository,
                            ha = container.haStateSource,
                            webhook = container.webhookPusher?.let { p -> { payload -> p.push(payload) } },
                        )
                    }
                },
            )
            val runningSeries by container.seriesRepository.observeRunning().collectAsState(initial = null)
            HomeScreen(
                viewModel = viewModel,
                onMeasure = { navController.navigate(MeasureSetupRoute) },
                onLoudMark = {
                    loudMarkViewModel.quickSave()
                    android.widget.Toast.makeText(context, R.string.loud_quick_saved, android.widget.Toast.LENGTH_SHORT).show()
                },
                onLoudMarkList = { navController.navigate(LoudMarkRoute) },
                onCompare = { navController.navigate(CompareRoute) },
                onOpenResult = { id -> navController.navigate(ResultRoute(id)) },
                onSettings = { navController.navigate(SettingsRoute) },
                onReport = { navController.navigate(ReportRoute) },
                onChanges = { navController.navigate(ChangesRoute) },
                onHelp = { navController.navigate(HelpRoute) },
                onCalibration = { navController.navigate(CalibrationRoute) },
                onExport = { exportAll(container, context, scope) },
                onSaveDownloads = { saveToDownloads(container, context, scope) },
                onDrafts = { navController.navigate(DraftsRoute) },
                onHistory = { navController.navigate(HistoryRoute) },
                runningSeries = runningSeries != null,
                onSeries = {
                    navController.navigate(runningSeries?.let { SeriesRoute(it.id) } ?: SeriesSetupRoute)
                },
            )
        }

        composable<SeriesSetupRoute> {
            val places by container.placeRepository.observeAll().collectAsState(initial = emptyList())
            // Series waiting for the microphone permission: place, plan JSON and position note.
            var pendingPlace by rememberSaveable { mutableStateOf<Long?>(null) }
            var pendingPlan by rememberSaveable { mutableStateOf("") }
            var pendingPosition by rememberSaveable { mutableStateOf("") }
            val scope = rememberCoroutineScope()
            if (pendingPlace == null) {
                SeriesSetupScreen(
                    places = places,
                    onBack = { navController.popBackStack() },
                    onStart = { placeId, plan, position ->
                        pendingPlan = plan.toJson()
                        pendingPosition = position
                        pendingPlace = placeId
                    },
                )
            } else {
                StartGate(
                    onCancel = { pendingPlace = null },
                    onGranted = {
                        val place = pendingPlace ?: return@StartGate
                        pendingPlace = null
                        scope.launch {
                            val id = container.seriesRepository.start(place, pendingPlan, pendingPosition)
                            navController.navigate(SeriesRoute(id)) {
                                popUpTo<SeriesSetupRoute> { inclusive = true }
                            }
                        }
                    },
                )
            }
        }

        composable<SeriesRoute> { entry ->
            val id = entry.toRoute<SeriesRoute>().id
            val viewModel: SeriesViewModel = viewModel(
                key = "series-$id",
                factory = viewModelFactory {
                    initializer {
                        SeriesViewModel(
                            seriesId = id,
                            series = container.seriesRepository,
                            measurements = container.measurementRepository,
                            controllerState = container.measurementController.state,
                            startRun = { container.measurementActions.start(it) },
                            onAbort = { container.measurementActions.abort() },
                            resetController = { container.measurementActions.reset() },
                        )
                    }
                },
            )
            val places by container.placeRepository.observeAll().collectAsState(initial = emptyList())
            val series by viewModel.state.collectAsState()
            SeriesScreen(
                viewModel = viewModel,
                placeName = places.firstOrNull { it.id == series.series?.placeId }?.name,
                onBack = { navController.popBackStack() },
                spectrogramFlow = container.measurementController.spectrogram,
            )
        }

        composable<HistoryRoute> {
            val viewModel: HomeViewModel = viewModel(
                key = "history",
                factory = viewModelFactory {
                    initializer {
                        HomeViewModel(container.measurementRepository, container.placeRepository)
                    }
                },
            )
            HistoryScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onOpenResult = { id -> navController.navigate(ResultRoute(id)) },
            )
        }

        composable<MeasureSetupRoute> {
            val viewModel: MeasureSetupViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        MeasureSetupViewModel(
                            container.placeRepository,
                            container.haStateSource,
                            settings = container.settingsRepository.observe(),
                        )
                    }
                },
            )
            // Request waiting for permissions (JSON so it survives rotation and process death).
            var pendingRequest by rememberSaveable { mutableStateOf<String?>(null) }
            val request = pendingRequest?.let { MeasurementRequest.fromJson(it) }
            if (request == null) {
                MeasureSetupScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                    onStart = { viewModel.buildRequest()?.let { pendingRequest = it.toJson() } },
                )
            } else {
                StartGate(
                    onCancel = { pendingRequest = null },
                    onGranted = {
                        pendingRequest = null
                        container.measurementActions.start(request)
                        navController.navigate(MeasuringRoute) {
                            popUpTo<MeasureSetupRoute> { inclusive = true }
                        }
                    },
                )
            }
        }

        composable<MeasuringRoute> {
            MeasuringScreen(
                stateFlow = container.measurementController.state,
                spectrogramFlow = container.measurementController.spectrogram,
                onAbort = { container.measurementActions.abort() },
                onFinished = { id ->
                    // Floor and calibration runs end in the calibration flow, not the normal result screen.
                    val purpose = container.measurementController.currentRequest?.purpose ?: MeasurementPurpose.NORMAL
                    val target: Any =
                        if (purpose == MeasurementPurpose.NORMAL) ResultRoute(id) else CalibrationResultRoute(id, purpose)
                    navController.navigate(target) {
                        popUpTo<MeasuringRoute> { inclusive = true }
                    }
                },
                onClose = {
                    navController.popBackStack()
                    container.measurementActions.reset()
                },
                onNewMeasurement = {
                    container.measurementActions.reset()
                    navController.navigate(MeasureSetupRoute) {
                        popUpTo<MeasuringRoute> { inclusive = true }
                    }
                },
            )
        }
        composable<ResultRoute> { entry ->
            val id = entry.toRoute<ResultRoute>().id
            val context = LocalContext.current.applicationContext
            val viewModel: ResultViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        ResultViewModel(
                            id,
                            container.measurementRepository,
                            container.placeRepository,
                            container.systemFloorRepository,
                            webhook = container.webhookPusher?.let { p -> { payload -> p.push(payload) } },
                            onWebhookResult = { r ->
                                Toast.makeText(context, context.getString(HaTexts.webhookResult(r)), Toast.LENGTH_LONG).show()
                            },
                            settings = { container.settingsRepository.observe().first() },
                        )
                    }
                },
            )
            // The draft is in Room now; the controller can go back to Idle.
            LaunchedEffect(Unit) { container.measurementActions.reset() }
            ResultScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() },
                onDiscarded = { navController.popBackStack() },
                onRepeat = { request ->
                    container.measurementActions.start(request)
                    navController.navigate(MeasuringRoute) {
                        popUpTo<ResultRoute> { inclusive = true }
                    }
                },
            )
        }
        composable<DraftsRoute> {
            val viewModel: DraftsViewModel = viewModel(
                factory = viewModelFactory {
                    initializer { DraftsViewModel(container.measurementRepository, container.placeRepository) }
                },
            )
            DraftsScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onOpen = { item ->
                    navController.navigate(
                        if (item.purpose == MeasurementPurpose.NORMAL) {
                            ResultRoute(item.id)
                        } else {
                            CalibrationResultRoute(item.id, item.purpose)
                        },
                    )
                },
            )
        }
        composable<ReportRoute> {
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            val viewModel: ReportViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        ReportViewModel(
                            container.measurementRepository,
                            container.placeRepository,
                            container.seriesRepository,
                            deviceModel = android.os.Build.MODEL,
                            appVersion = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?",
                        )
                    }
                },
            )
            ReportScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onSave = { report -> saveReport(context, scope, report) },
            )
        }

        composable<ChangesRoute> {
            val viewModel: ChangesViewModel = viewModel(
                factory = viewModelFactory { initializer { ChangesViewModel(container.seriesRepository) } },
            )
            ChangesScreen(viewModel = viewModel, onBack = { navController.popBackStack() })
        }

        composable<CompareRoute> {
            val viewModel: CompareViewModel = viewModel(
                factory = viewModelFactory {
                    initializer { CompareViewModel(container.measurementRepository, container.placeRepository) }
                },
            )
            CompareScreen(viewModel = viewModel, onBack = { navController.popBackStack() })
        }
        composable<LoudMarkRoute> {
            val viewModel: LoudMarkViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        LoudMarkViewModel(
                            container.loudMarkRepository,
                            container.placeRepository,
                            ha = container.haStateSource,
                            webhook = container.webhookPusher?.let { p -> { payload -> p.push(payload) } },
                        )
                    }
                },
            )
            LoudMarkScreen(viewModel = viewModel, onBack = { navController.popBackStack() })
        }
        composable<CalibrationRoute> {
            val viewModel: CalibrationViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        CalibrationViewModel(
                            container.placeRepository,
                            container.calibrationRepository,
                            container.systemFloorRepository,
                        )
                    }
                },
            )
            var pendingRequest by rememberSaveable { mutableStateOf<String?>(null) }
            val request = pendingRequest?.let { MeasurementRequest.fromJson(it) }
            if (request == null) {
                CalibrationScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                    onStart = { purpose ->
                        val placeId = viewModel.state.value.placeId
                        if (placeId != null) {
                            val req = if (purpose == MeasurementPurpose.FLOOR) {
                                CalibrationModel.floorRequest(placeId)
                            } else {
                                CalibrationModel.calibrationRequest(placeId)
                            }
                            pendingRequest = req.toJson()
                        }
                    },
                )
            } else {
                StartGate(
                    onCancel = { pendingRequest = null },
                    onGranted = {
                        pendingRequest = null
                        container.measurementActions.start(request)
                        navController.navigate(MeasuringRoute)
                    },
                )
            }
        }
        composable<CalibrationResultRoute> { entry ->
            val route = entry.toRoute<CalibrationResultRoute>()
            val viewModel: CalibrationResultViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        CalibrationResultViewModel(
                            route.id,
                            container.measurementRepository,
                            container.systemFloorRepository,
                            container.calibrationRepository,
                        )
                    }
                },
            )
            // The draft is in Room now; the controller can go back to Idle.
            LaunchedEffect(Unit) { container.measurementActions.reset() }
            CalibrationResultScreen(
                purpose = route.purpose,
                viewModel = viewModel,
                onDone = { navController.popBackStack<CalibrationRoute>(inclusive = false) },
            )
        }
        composable<SettingsRoute> {
            AppScaffold(
                title = stringResource(R.string.nav_settings),
                onBack = { navController.popBackStack() },
            ) { padding ->
                SettingsScreen(
                    settingsRepository = container.settingsRepository,
                    placeRepository = container.placeRepository,
                    secretStore = container.secretStore,
                    haConnectionTester = container.haConnectionTester,
                    modifier = Modifier.padding(padding),
                )
            }
        }
        composable<HelpRoute> {
            HelpScreen(onBack = { navController.popBackStack() })
        }

        composable<DiagnosticsRoute> { entry ->
            val args = entry.toRoute<DiagnosticsRoute>()
            val override = remember(args.source) {
                args.source?.let { name -> CaptureSource.entries.firstOrNull { it.name == name } }
            }
            DiagnosticsScreen(initialOverride = override, autoStart = args.autoStart)
        }
    }
}

/** Writes all measurements and loud marks as CSV + JSON and opens the share sheet (spec 3.4). */
private fun exportAll(container: AppContainer, context: Context, scope: CoroutineScope) {
    scope.launch {
        val intent = runCatching {
            val measurements = container.measurementRepository.observeMeasurements().first()
            val marks = container.loudMarkRepository.observeAll().first()
            val placeNames = container.placeRepository.observeAll().first().associate { it.id to it.name }
            val extras = exportExtras(container)
            withContext(Dispatchers.IO) { ExportShare.exportAll(context, measurements, marks, placeNames, extras = extras) }
        }.getOrNull()
        withContext(Dispatchers.Main) {
            if (intent == null) {
                Toast.makeText(context, context.getString(R.string.export_failed), Toast.LENGTH_LONG).show()
            } else {
                context.startActivity(Intent.createChooser(intent, context.getString(R.string.export_chooser_title)))
            }
        }
    }
}

private suspend fun exportExtras(container: AppContainer) = ExportExtras(
    series = container.seriesRepository.observeAll().first(),
    changes = container.seriesRepository.observeChanges().first(),
)

/** Saves the export files to Download/Laermwerk via MediaStore and reports the outcome in a toast. */
private fun saveToDownloads(container: AppContainer, context: Context, scope: CoroutineScope) {
    scope.launch {
        val result = runCatching {
            val measurements = container.measurementRepository.observeMeasurements().first()
            val marks = container.loudMarkRepository.observeAll().first()
            val placeNames = container.placeRepository.observeAll().first().associate { it.id to it.name }
            val extras = exportExtras(container)
            withContext(Dispatchers.IO) {
                ExportDownloads.saveAll(
                    context, MediaStoreDownloadsWriter(context.contentResolver), measurements, marks, placeNames,
                    extras = extras,
                ).getOrThrow()
            }
        }
        withContext(Dispatchers.Main) {
            val text = result.fold(
                onSuccess = { context.getString(R.string.export_downloads_done, it, MediaStoreDownloadsWriter.DISPLAY_FOLDER) },
                onFailure = { context.getString(R.string.export_downloads_failed) },
            )
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        }
    }
}

/** Renders the report and stores it in Download/Laermwerk (no place names in the file name). */
private fun saveReport(context: Context, scope: CoroutineScope, report: de.sprobst.laermwerk.report.Report) {
    scope.launch {
        val result = runCatching {
            withContext(Dispatchers.IO) {
                val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.ROOT).format(java.util.Date())
                MediaStoreDownloadsWriter(context.contentResolver).write(
                    "laermwerk-bericht-$stamp.pdf", "application/pdf",
                    de.sprobst.laermwerk.report.ReportRenderer.render(report),
                )
            }
        }
        withContext(Dispatchers.Main) {
            val text = result.fold(
                onSuccess = { context.getString(R.string.report_saved, it, MediaStoreDownloadsWriter.DISPLAY_FOLDER) },
                onFailure = { context.getString(R.string.report_failed) },
            )
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        }
    }
}

/** Asks for microphone (and notification) permission, then calls [onGranted] once. */
@Composable
private fun StartGate(onCancel: () -> Unit, onGranted: () -> Unit) {
    BackHandler(onBack = onCancel)
    AppScaffold(title = stringResource(R.string.setup_title), onBack = onCancel) { padding ->
        PermissionGate(AppPermission.RecordAudio, Modifier.padding(padding)) {
            PermissionGate(AppPermission.PostNotifications, Modifier.padding(padding)) {
                LaunchedEffect(Unit) { onGranted() }
            }
        }
    }
}
