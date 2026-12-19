package de.sprobst.laermwerk.ui.drafts

import androidx.compose.ui.test.assertCountEquals
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.sprobst.laermwerk.data.LaermwerkDatabase
import de.sprobst.laermwerk.data.MeasurementPurpose
import de.sprobst.laermwerk.data.MeasurementRepository
import de.sprobst.laermwerk.data.PlaceRepository
import de.sprobst.laermwerk.ui.measure.TestMeasurements
import de.sprobst.laermwerk.ui.theme.LaermwerkTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Robolectric sandbox pinned to SDK 35, see LaermwerkDatabaseTest. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DraftsScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val db = LaermwerkDatabase.inMemory(RuntimeEnvironment.getApplication())
    private val repo = MeasurementRepository(db)

    @After
    fun tearDown() {
        composeRule.activityRule.scenario.close() // dispose composition/ViewModels before the DB goes away
        db.close()
    }

    private fun show(onOpen: (DraftItem) -> Unit = {}) {
        val vm = DraftsViewModel(repo, PlaceRepository(db))
        composeRule.setContent {
            LaermwerkTheme { DraftsScreen(viewModel = vm, onBack = {}, onOpen = onOpen) }
        }
    }

    @Test
    fun listsOnlyDraftsMarksPurposeAndOpensByPurpose() {
        runBlocking {
            repo.insertDraft(TestMeasurements.measurement())
            repo.insertDraft(TestMeasurements.measurement().copy(purpose = MeasurementPurpose.FLOOR))
            repo.markSaved(repo.insertDraft(TestMeasurements.measurement()))
        }
        var opened: DraftItem? = null
        show { opened = it }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Ruhemessung", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText("Löschen").assertCountEquals(2)
        composeRule.onNodeWithText("Ruhemessung", substring = true).performClick()
        assertEquals(MeasurementPurpose.FLOOR, opened?.purpose)
    }

    @Test
    fun deleteRemovesDraftAndShowsEmptyText() {
        runBlocking { repo.insertDraft(TestMeasurements.measurement()) }
        show()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Löschen").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Löschen").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Keine unbestätigten Messungen.").fetchSemanticsNodes().isNotEmpty()
        }
    }
}
