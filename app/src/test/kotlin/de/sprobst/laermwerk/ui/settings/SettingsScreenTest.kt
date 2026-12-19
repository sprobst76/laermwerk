package de.sprobst.laermwerk.ui.settings

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import de.sprobst.laermwerk.data.AppSettings
import de.sprobst.laermwerk.data.LaermwerkDatabase
import de.sprobst.laermwerk.data.PlaceRepository
import de.sprobst.laermwerk.data.SecretId
import de.sprobst.laermwerk.data.SecretStore
import de.sprobst.laermwerk.data.SettingsRepository
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** In-memory secret store; keeps the clear value so the test can check it never reaches the UI. */
private class FakeSecretStore : SecretStore {
    val values = mutableMapOf<SecretId, String>()
    override suspend fun get(key: SecretId): String? = values[key]
    override suspend fun set(key: SecretId, value: String) { values[key] = value }
    override suspend fun clear(key: SecretId) { values.remove(key) }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var db: LaermwerkDatabase

    @Before
    fun setUp() {
        db = LaermwerkDatabase.inMemory(RuntimeEnvironment.getApplication())
    }

    @After
    fun tearDown() {
        rule.activityRule.scenario.close() // dispose composition/ViewModels before the DB goes away
        db.close()
    }

    @Test
    fun durationBelowRangeDisablesSave() {
        rule.setContent {
            SettingsContent(
                settings = AppSettings(),
                secrets = SecretsState(tokenSet = false, webhookIdSet = false),
                places = emptyList(),
                onSave = {},
                onSecretSet = { _, _ -> },
                onSecretClear = {},
                onPlaceAdd = {},
                onPlaceRename = { _, _ -> },
                onPlaceDelete = {},
            )
        }
        rule.onNodeWithText("Speichern").assertIsEnabled()
        rule.onNodeWithText("120").performTextReplacement("29")
        rule.onNodeWithText("Messdauer in s (30–300)", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Messdauer: ganze Zahl von 30 bis 300 s.").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Speichern").assertIsNotEnabled()
    }

    @Test
    fun tokenValueNeverAppearsInClearText() {
        val secrets = FakeSecretStore().apply { values[SecretId.HA_TOKEN] = "geheim-token-42" }
        val settings = SettingsRepository(
            PreferenceDataStoreFactory.create(produceFile = { tmp.newFile("s.preferences_pb") }),
        )
        val places = PlaceRepository(db)

        rule.setContent {
            SettingsScreen(settings, places, secrets)
        }
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText("(gesetzt)", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("geheim-token-42", substring = true).assertDoesNotExist()
        rule.onAllNodesWithText("Ändern")[0].assertIsDisplayed()
    }
}
