package de.sprobst.laermwerk

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import de.sprobst.laermwerk.ui.nav.AppNavHost
import de.sprobst.laermwerk.ui.nav.DiagnosticsRoute
import de.sprobst.laermwerk.ui.nav.HomeRoute
import de.sprobst.laermwerk.ui.theme.LaermwerkTheme

class MainActivity : ComponentActivity() {
    private val container by lazy { AppContainer.create(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        val startDestination = startDestination(intent, debuggable)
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

        /**
         * Debug entry point, starts directly in the diagnostics screen (debuggable builds only, because
         * the exported launcher activity would otherwise let any app open the microphone capture):
         * `adb shell am start -n de.sprobst.laermwerk/.MainActivity --es screen diagnostics
         *   [--es diag_source UNPROCESSED|VOICE_RECOGNITION] [--ez diag_autostart true]`
         */
        fun startDestination(intent: Intent?, debuggable: Boolean): Any =
            if (debuggable && intent?.getStringExtra(EXTRA_SCREEN) == "diagnostics") {
                DiagnosticsRoute(
                    source = intent.getStringExtra(EXTRA_DIAG_SOURCE),
                    autoStart = intent.getBooleanExtra(EXTRA_DIAG_AUTOSTART, false),
                )
            } else {
                HomeRoute
            }
    }
}
