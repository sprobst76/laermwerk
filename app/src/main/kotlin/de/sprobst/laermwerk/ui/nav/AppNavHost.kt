package de.sprobst.laermwerk.ui.nav

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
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
import de.sprobst.laermwerk.ui.diagnostics.DiagnosticsScreen
import de.sprobst.laermwerk.ui.home.HomeScreen
import de.sprobst.laermwerk.ui.help.HelpScreen
import de.sprobst.laermwerk.ui.home.HomeViewModel
import de.sprobst.laermwerk.ui.measure.MeasureSetupScreen
import de.sprobst.laermwerk.ui.loudmark.LoudMarkScreen
import de.sprobst.laermwerk.ui.loudmark.LoudMarkViewModel
import de.sprobst.laermwerk.ui.measure.MeasureSetupViewModel
import de.sprobst.laermwerk.ui.settings.SettingsScreen

/**
 * Navigation graph of the app. Screens owned by later tasks (T15 measuring/result, T16 loud mark,
 * T19 compare, T17 calibration, T13b settings, T18 help) are placeholders here and get replaced in place.
 */
@Composable
fun AppNavHost(
    container: AppContainer,
    startDestination: Any = HomeRoute,
) {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = startDestination) {
        composable<HomeRoute> {
            val viewModel: HomeViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        HomeViewModel(container.measurementRepository, container.placeRepository)
                    }
                },
            )
            HomeScreen(
                viewModel = viewModel,
                onMeasure = { navController.navigate(MeasureSetupRoute) },
                onLoudMark = { navController.navigate(LoudMarkRoute) },
                onCompare = { navController.navigate(CompareRoute) },
                onOpenResult = { id -> navController.navigate(ResultRoute(id)) },
                onSettings = { navController.navigate(SettingsRoute) },
                onHelp = { navController.navigate(HelpRoute) },
            )
        }

        composable<MeasureSetupRoute> {
            val viewModel: MeasureSetupViewModel = viewModel(
                factory = viewModelFactory {
                    initializer { MeasureSetupViewModel(container.placeRepository) }
                },
            )
            MeasureSetupScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onStart = { navController.navigate(MeasuringRoute) },
            )
        }

        composable<MeasuringRoute> {
            PlaceholderScreen(stringResource(R.string.nav_measuring)) { navController.popBackStack() }
        }
        composable<ResultRoute> {
            PlaceholderScreen(stringResource(R.string.nav_result)) { navController.popBackStack() }
        }
        composable<CompareRoute> {
            PlaceholderScreen(stringResource(R.string.nav_compare)) { navController.popBackStack() }
        }
        composable<LoudMarkRoute> {
            val viewModel: LoudMarkViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        LoudMarkViewModel(container.loudMarkRepository, container.placeRepository)
                    }
                },
            )
            LoudMarkScreen(viewModel = viewModel, onBack = { navController.popBackStack() })
        }
        composable<CalibrationRoute> {
            PlaceholderScreen(stringResource(R.string.nav_calibration)) { navController.popBackStack() }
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
