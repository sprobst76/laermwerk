package de.sprobst.laermwerk.ui.permissions

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PermissionGateTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun missingPermissionShowsExplanationInsteadOfContent() {
        rule.setContent {
            PermissionGate(AppPermission.RecordAudio) { Text("protected") }
        }
        rule.onNodeWithText(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().getString(AppPermission.RecordAudio.explanation)).assertIsDisplayed()
        rule.onNodeWithText("Berechtigung erteilen").assertIsDisplayed()
        rule.onNodeWithText("protected").assertDoesNotExist()
    }

    @Test
    fun permanentlyDeniedOffersAppSettings() {
        rule.setContent {
            PermissionExplanation(AppPermission.RecordAudio, permanentlyDenied = true, onRequest = {}, onOpenSettings = {})
        }
        rule.onNodeWithText("App-Einstellungen öffnen").assertIsDisplayed()
    }

    @Test
    fun localNetworkIsOnlyApplicableFromApi37() {
        assertFalse(AppPermission.LocalNetwork.isApplicable(36))
        assertTrue(AppPermission.LocalNetwork.isApplicable(37))
        assertFalse(AppPermission.PostNotifications.isApplicable(32))
        assertTrue(AppPermission.PostNotifications.isApplicable(33))
    }
}
