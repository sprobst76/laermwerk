package de.sprobst.laermwerk.ui.nav

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import de.sprobst.laermwerk.AppContainer
import de.sprobst.laermwerk.data.LaermwerkDatabase
import de.sprobst.laermwerk.data.SecretId
import de.sprobst.laermwerk.data.SecretStore
import de.sprobst.laermwerk.data.SettingsRepository
import de.sprobst.laermwerk.ui.theme.LaermwerkTheme
import java.io.File
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Robolectric sandbox pinned to SDK 35, see LaermwerkDatabaseTest. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppNavHostTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: LaermwerkDatabase

    @Before
    fun setUp() {
        db = LaermwerkDatabase.inMemory(RuntimeEnvironment.getApplication())
        val settingsStore = PreferenceDataStoreFactory.create(
            produceFile = { File.createTempFile("settings", ".preferences_pb") },
        )
        composeRule.setContent {
            LaermwerkTheme {
                AppNavHost(
                    container = AppContainer(
                        database = db,
                        settingsRepository = SettingsRepository(settingsStore),
                        secretStore = FakeSecretStore(),
                    ),
                )
            }
        }
    }

    /** Keeps secrets in memory; the Keystore is not available under Robolectric. */
    private class FakeSecretStore : SecretStore {
        private val values = mutableMapOf<SecretId, String>()
        override suspend fun get(key: SecretId): String? = values[key]
        override suspend fun set(key: SecretId, value: String) { values[key] = value }
        override suspend fun clear(key: SecretId) { values.remove(key) }
    }

    @Test
    fun homeToSettingsAndBack() {
        composeRule.onNodeWithText("Mehr").performClick()
        composeRule.onNodeWithText("Einstellungen").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Ort hinzufügen").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Ort hinzufügen").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithText("Zurück").performClick()
        composeRule.onNodeWithText("Verlauf").assertIsDisplayed()
    }

    @After
    fun tearDown() {
        composeRule.activityRule.scenario.close() // dispose composition/ViewModels before the DB goes away
        db.close()
    }

    @Test
    fun homeToSetupAndBack() {
        composeRule.onNodeWithText("Verlauf").assertIsDisplayed()
        composeRule.onNodeWithText("Mehr").assertIsDisplayed()
        composeRule.onNodeWithText("Zu laut").assertIsDisplayed()

        composeRule.onNodeWithText("Messung starten").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Messung vorbereiten").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Messung vorbereiten").assertIsDisplayed()
        composeRule.onNodeWithText("Messung starten").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithText("Zurück").performClick()
        composeRule.onNodeWithText("Verlauf").assertIsDisplayed()
    }

    @Test
    fun setupShowsDefaultPlaceAndDuration() {
        composeRule.onNodeWithText("Messung starten").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Lüftungsgerät").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Dauer: 2:00 min").assertIsDisplayed()
        composeRule.onNodeWithText("Wie in HA").assertIsDisplayed()
        composeRule.onNodeWithText("Messung starten").performScrollTo().assertIsDisplayed()
    }
}
