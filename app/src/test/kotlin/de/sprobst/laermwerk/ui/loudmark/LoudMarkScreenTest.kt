package de.sprobst.laermwerk.ui.loudmark

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import de.sprobst.laermwerk.data.LaermwerkDatabase
import de.sprobst.laermwerk.data.LoudMarkRepository
import de.sprobst.laermwerk.data.PlaceRepository
import de.sprobst.laermwerk.ui.theme.LaermwerkTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Robolectric sandbox pinned to SDK 35, see LaermwerkDatabaseTest. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LoudMarkScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var db: LaermwerkDatabase
    private lateinit var marks: LoudMarkRepository
    private val fixedNow: Long = Instant.parse("2026-12-19T10:00:00Z").toEpochMilli()

    @Before
    fun setUp() {
        db = LaermwerkDatabase.inMemory(RuntimeEnvironment.getApplication())
        marks = LoudMarkRepository(db)
        val viewModel = LoudMarkViewModel(marks, PlaceRepository(db), now = { fixedNow })
        composeRule.setContent {
            LaermwerkTheme {
                LoudMarkScreen(viewModel = viewModel, onBack = {})
            }
        }
    }

    @After
    fun tearDown() {
        db.close()
    }

    /** F3: even in a short window the buttons sit outside the scrolling form and stay visible. */
    @Test
    @Config(sdk = [35], qualifiers = "w640dp-h300dp-land")
    fun saveButtonStaysDisplayedInShortWindow() {
        composeRule.onNodeWithText("Zu laut markieren").performClick()
        composeRule.onNodeWithText("Speichern").assertIsDisplayed()
        composeRule.onNodeWithText("Abbrechen").assertIsDisplayed()
    }

    @Test
    fun savingWithoutOptionsCreatesTimestampedEntryThatIsListed() {
        composeRule.onNodeWithText("Noch keine Markierungen.").assertIsDisplayed()

        composeRule.onNodeWithText("Zu laut markieren").performClick()
        composeRule.onNodeWithText("Speichern").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("ohne Ort", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        val stored = runBlocking { marks.observeAll().first() }
        assertEquals(1, stored.size)
        assertEquals(fixedNow, stored.single().at)
        assertNull(stored.single().placeId)
        assertNull(stored.single().rating)
        assertNull(stored.single().note)

        val expectedTime = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.GERMANY)
            .format(Instant.ofEpochMilli(fixedNow).atZone(ZoneId.systemDefault()))
        composeRule.onNodeWithText("$expectedTime, ohne Ort").assertIsDisplayed()
    }

    @Test
    fun ratingAndNoteAreStoredAndShown() {
        composeRule.onNodeWithText("Zu laut markieren").performClick()
        composeRule.onNodeWithText("4").performScrollTo().performClick()
        composeRule.onNode(hasSetTextAction()).performScrollTo().performTextInput("  Nachbar  ")
        composeRule.onNodeWithText("Speichern").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Bewertung 4 von 5").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Nachbar").assertIsDisplayed()
        val stored = runBlocking { marks.observeAll().first() }.single()
        assertEquals(4, stored.rating)
        assertEquals("Nachbar", stored.note)
    }
}
