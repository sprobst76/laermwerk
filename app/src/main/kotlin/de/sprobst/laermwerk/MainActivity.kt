package de.sprobst.laermwerk

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import de.sprobst.laermwerk.data.KeystoreSecretStore
import de.sprobst.laermwerk.data.LaermwerkDatabase
import de.sprobst.laermwerk.data.SettingsRepository
import de.sprobst.laermwerk.ui.nav.AppNavHost
import de.sprobst.laermwerk.ui.nav.DiagnosticsRoute
import de.sprobst.laermwerk.ui.nav.HomeRoute
import de.sprobst.laermwerk.ui.theme.LaermwerkTheme

class MainActivity : ComponentActivity() {
    private val container by lazy {
        AppContainer(
            database = LaermwerkDatabase.create(applicationContext),
            settingsRepository = SettingsRepository(applicationContext),
            secretStore = KeystoreSecretStore(applicationContext),
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Debug entry point, starts directly in the diagnostics screen:
        // adb shell am start -n de.sprobst.laermwerk/.MainActivity --es screen diagnostics
        //   [--es diag_source UNPROCESSED|VOICE_RECOGNITION] [--ez diag_autostart true]
        val startDestination = if (intent?.getStringExtra(EXTRA_SCREEN) == "diagnostics") {
            DiagnosticsRoute(
                source = intent?.getStringExtra(EXTRA_DIAG_SOURCE),
                autoStart = intent?.getBooleanExtra(EXTRA_DIAG_AUTOSTART, false) ?: false,
            )
        } else {
            HomeRoute
        }
        setContent {
            LaermwerkTheme {
                AppNavHost(container = container, startDestination = startDestination)
            }
        }
    }

    companion object {
        const val EXTRA_SCREEN = "screen"
        const val EXTRA_DIAG_SOURCE = "diag_source"
        const val EXTRA_DIAG_AUTOSTART = "diag_autostart"
    }
}
