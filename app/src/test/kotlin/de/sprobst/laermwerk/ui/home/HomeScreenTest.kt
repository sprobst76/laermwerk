package de.sprobst.laermwerk.ui.home

import androidx.compose.ui.test.assertCountEquals
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import de.sprobst.laermwerk.ui.measure.TestMeasurements
import androidx.compose.ui.test.performClick
import de.sprobst.laermwerk.data.LaermwerkDatabase
import de.sprobst.laermwerk.data.MeasurementRepository
import de.sprobst.laermwerk.data.PlaceRepository
import de.sprobst.laermwerk.ui.theme.LaermwerkTheme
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
class HomeScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val db = LaermwerkDatabase.inMemory(RuntimeEnvironment.getApplication())

    @After
    fun tearDown() {
        composeRule.activityRule.scenario.close() // dispose composition/ViewModels before the DB goes away
        db.close()
    }

    /** Plan C12/E4: the list shows raw dBFS + offset, labelled "relativ" without calibration. */
    @Test
    fun recentListAppliesCalibrationOffsetAndRelativeLabel() {
        val repo = MeasurementRepository(db)
        kotlinx.coroutines.runBlocking {
            val cal = repo.insertDraft(TestMeasurements.measurement(laeqDbfs = -60.0, calibrationOffsetDb = 95.0))
            val rel = repo.insertDraft(TestMeasurements.measurement(laeqDbfs = -50.0).copy(startedAt = 1_000L))
            repo.markSaved(cal)
            repo.markSaved(rel)
        }
        val vm = HomeViewModel(repo, PlaceRepository(db))
        composeRule.setContent {
            LaermwerkTheme {
                HomeScreen(
                    viewModel = vm,
                    onMeasure = {}, onLoudMark = {}, onCompare = {}, onOpenResult = {},
                    onSettings = {}, onHelp = {},
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("LAeq 35,0 dB(A)", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("LAeq -50,0 dB(A) relativ", substring = true).assertExists()
    }

    /** Spec 3.4: CSV/JSON export must be reachable from the UI (ExportShare.exportAll is tested in ExportTest). */
    @Test
    fun exportButtonTriggersExport() {
        var exports = 0
        val vm = HomeViewModel(MeasurementRepository(db), PlaceRepository(db))
        composeRule.setContent {
            LaermwerkTheme {
                HomeScreen(
                    viewModel = vm,
                    onMeasure = {}, onLoudMark = {}, onCompare = {}, onOpenResult = {},
                    onSettings = {}, onHelp = {}, onExport = { exports++ },
                )
            }
        }
        composeRule.onNodeWithText("Export").performClick()
        assertEquals(1, exports)
    }

    /** M1: unconfirmed measurements are announced on Home and lead to the drafts list. */
    @Test
    fun draftHintShowsCountAndOpensDrafts() {
        val repo = MeasurementRepository(db)
        kotlinx.coroutines.runBlocking {
            repo.insertDraft(TestMeasurements.measurement())
            repo.insertDraft(TestMeasurements.measurement())
            repo.markSaved(repo.insertDraft(TestMeasurements.measurement()))
        }
        var opened = 0
        val vm = HomeViewModel(repo, PlaceRepository(db))
        composeRule.setContent {
            LaermwerkTheme {
                HomeScreen(
                    viewModel = vm,
                    onMeasure = {}, onLoudMark = {}, onCompare = {}, onOpenResult = {},
                    onSettings = {}, onHelp = {}, onDrafts = { opened++ },
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("2 unbestätigte Messungen").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("2 unbestätigte Messungen").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun noDraftHintWithoutDrafts() {
        val vm = HomeViewModel(MeasurementRepository(db), PlaceRepository(db))
        composeRule.setContent {
            LaermwerkTheme {
                HomeScreen(
                    viewModel = vm,
                    onMeasure = {}, onLoudMark = {}, onCompare = {}, onOpenResult = {},
                    onSettings = {}, onHelp = {},
                )
            }
        }
        composeRule.onAllNodesWithText("unbestätigte", substring = true).assertCountEquals(0)
    }
}
