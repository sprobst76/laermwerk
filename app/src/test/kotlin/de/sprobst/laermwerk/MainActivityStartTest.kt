package de.sprobst.laermwerk

import android.content.Intent
import de.sprobst.laermwerk.ui.nav.DiagnosticsRoute
import de.sprobst.laermwerk.ui.nav.HomeRoute
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MainActivityStartTest {
    private fun diagIntent() = Intent()
        .putExtra(MainActivity.EXTRA_SCREEN, "diagnostics")
        .putExtra(MainActivity.EXTRA_DIAG_SOURCE, "UNPROCESSED")
        .putExtra(MainActivity.EXTRA_DIAG_AUTOSTART, true)

    @Test
    fun diagnosticsIntentWorksInDebuggableBuilds() {
        assertEquals(
            DiagnosticsRoute(source = "UNPROCESSED", autoStart = true),
            MainActivity.startDestination(diagIntent(), debuggable = true),
        )
    }

    @Test
    fun diagnosticsIntentIsIgnoredInReleaseBuilds() {
        assertEquals(HomeRoute, MainActivity.startDestination(diagIntent(), debuggable = false))
    }

    @Test
    fun launcherLabelUsesUmlaut() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        assertEquals("Lärmwerk", app.packageManager.getApplicationLabel(app.applicationInfo).toString())
    }

    @Test
    fun plainLaunchOpensHome() {
        assertEquals(HomeRoute, MainActivity.startDestination(Intent(), debuggable = true))
        assertEquals(HomeRoute, MainActivity.startDestination(null, debuggable = true))
    }
}
