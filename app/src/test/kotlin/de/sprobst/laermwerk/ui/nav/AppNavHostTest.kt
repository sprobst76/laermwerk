package de.sprobst.laermwerk.ui.nav

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import de.sprobst.laermwerk.AppContainer
import de.sprobst.laermwerk.data.LaermwerkDatabase
import de.sprobst.laermwerk.ui.theme.LaermwerkTheme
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
    val composeRule = createComposeRule()

    private lateinit var db: LaermwerkDatabase

    @Before
    fun setUp() {
        db = LaermwerkDatabase.inMemory(RuntimeEnvironment.getApplication())
        composeRule.setContent {
            LaermwerkTheme {
                AppNavHost(container = AppContainer(db))
            }
        }
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun homeToSetupAndBack() {
        composeRule.onNodeWithText("Letzte Messungen").assertIsDisplayed()
        composeRule.onNodeWithText("Vergleich").assertIsDisplayed()
        composeRule.onNodeWithText("Zu laut").assertIsDisplayed()

        composeRule.onNodeWithText("Messung").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Messung vorbereiten").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Messung vorbereiten").assertIsDisplayed()
        composeRule.onNodeWithText("Messung starten").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithText("Zurück").performClick()
        composeRule.onNodeWithText("Letzte Messungen").assertIsDisplayed()
    }

    @Test
    fun setupShowsDefaultPlaceAndDuration() {
        composeRule.onNodeWithText("Messung").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Gerät").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Dauer: 2:00 min").assertIsDisplayed()
        composeRule.onNodeWithText("Wie in HA").assertIsDisplayed()
        composeRule.onNodeWithText("Messung starten").performScrollTo().assertIsDisplayed()
    }
}
