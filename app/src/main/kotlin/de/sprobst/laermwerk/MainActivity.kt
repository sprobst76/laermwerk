package de.sprobst.laermwerk

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import de.sprobst.laermwerk.audio.CaptureSource
import de.sprobst.laermwerk.ui.diagnostics.DiagnosticsScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Debug entry until navigation exists (T14):
        // adb shell am start -n de.sprobst.laermwerk/.MainActivity --es screen diagnostics
        //   [--es diag_source UNPROCESSED|VOICE_RECOGNITION] [--ez diag_autostart true]
        val showDiagnostics = intent?.getStringExtra(EXTRA_SCREEN) == "diagnostics"
        val diagSource = intent?.getStringExtra(EXTRA_DIAG_SOURCE)
            ?.let { name -> CaptureSource.entries.firstOrNull { it.name == name } }
        val diagAutoStart = intent?.getBooleanExtra(EXTRA_DIAG_AUTOSTART, false) ?: false
        setContent {
            MaterialTheme {
                if (showDiagnostics) {
                    DiagnosticsScreen(initialOverride = diagSource, autoStart = diagAutoStart)
                } else {
                    Text("Laermwerk")
                }
            }
        }
    }

    companion object {
        const val EXTRA_SCREEN = "screen"
        const val EXTRA_DIAG_SOURCE = "diag_source"
        const val EXTRA_DIAG_AUTOSTART = "diag_autostart"
    }
}
