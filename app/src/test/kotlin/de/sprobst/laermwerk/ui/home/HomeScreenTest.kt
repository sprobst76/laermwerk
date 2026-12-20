package de.sprobst.laermwerk.ui.home

import androidx.compose.ui.test.assertCountEquals
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import de.sprobst.laermwerk.ui.measure.TestMeasurements
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import de.sprobst.laermwerk.data.LaermwerkDatabase
import de.sprobst.laermwerk.data.MeasurementRepository
import de.sprobst.laermwerk.data.PlaceRepository
import de.sprobst.laermwerk.ui.theme.LaermwerkTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Robolectric sandbox pinned to SDK 35, see LaermwerkDatabaseTest. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp")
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
        composeRule.onNodeWithText("Mehr").performClick()
        composeRule.onNodeWithText("Export").performClick()
        assertEquals(1, exports)
    }

    /** K1: the headline is the difference to "Aus" at the same place, not the raw relative level. */
    @Test
    fun statusCardShowsDifferenceToOff() {
        val repo = MeasurementRepository(db)
        kotlinx.coroutines.runBlocking {
            val off = TestMeasurements.measurement(laeqDbfs = -60.0, placeId = 1)
                .copy(levelChosen = de.sprobst.laermwerk.data.NoiseLevel.OFF)
            val normal = TestMeasurements.measurement(laeqDbfs = -54.0, placeId = 1)
                .copy(levelChosen = de.sprobst.laermwerk.data.NoiseLevel.NORMAL, startedAt = 1_800_000_000_000L + 60_000L)
            repo.markSaved(repo.insertDraft(off))
            repo.markSaved(repo.insertDraft(normal))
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
            composeRule.onAllNodesWithText("+6 dB über „Aus“", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText("etwa: deutlich (Faustregel)").assertCountEquals(1)
    }

    /** K1: "Zu laut" is a large touch target (>= 64 dp, here 88 dp) and a single tap triggers it. */
    @Test
    fun loudButtonIsLargeAndTriggersWithOneTap() {
        var taps = 0
        val vm = HomeViewModel(MeasurementRepository(db), PlaceRepository(db))
        composeRule.setContent {
            LaermwerkTheme {
                HomeScreen(
                    viewModel = vm,
                    onMeasure = {}, onLoudMark = { taps++ }, onCompare = {}, onOpenResult = {},
                    onSettings = {}, onHelp = {},
                )
            }
        }
        val node = composeRule.onNodeWithText("Zu laut")
        val heightDp = node.fetchSemanticsNode().boundsInRoot.height /
            composeRule.activity.resources.displayMetrics.density
        assertTrue("height $heightDp dp", heightDp >= 64f)
        node.performClick()
        assertEquals(1, taps)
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

    /** F6: Home shows the latest five; the full history is one tap away and lists every saved measurement. */
    @Test
    fun historyListsEveryMeasurementAndHomeLinksToIt() {
        val repo = MeasurementRepository(db)
        kotlinx.coroutines.runBlocking {
            repeat(7) { i ->
                repo.markSaved(
                    repo.insertDraft(
                        TestMeasurements.measurement(laeqDbfs = -50.0 - i)
                            .copy(startedAt = 1_800_000_000_000L + i * 60_000L),
                    ),
                )
            }
        }
        val vm = HomeViewModel(repo, PlaceRepository(db))
        var historyOpened = 0
        composeRule.setContent {
            LaermwerkTheme {
                HomeScreen(
                    viewModel = vm,
                    onMeasure = {}, onLoudMark = {}, onCompare = {}, onOpenResult = {},
                    onSettings = {}, onHelp = {}, onHistory = { historyOpened++ },
                )
            }
        }
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithText("LAeq", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(androidx.compose.ui.test.hasScrollAction())
            .performScrollToNode(androidx.compose.ui.test.hasText("Alle Messungen anzeigen"))
        composeRule.onNodeWithText("Alle Messungen anzeigen").performClick()
        assertEquals(1, historyOpened)
        assertEquals(5, vm.recent.value.size)
    }

    @Test
    fun historyScreenListsEverySavedMeasurement() {
        val repo = MeasurementRepository(db)
        kotlinx.coroutines.runBlocking {
            repeat(7) { i ->
                repo.markSaved(
                    repo.insertDraft(
                        TestMeasurements.measurement(laeqDbfs = -50.0 - i)
                            .copy(startedAt = 1_800_000_000_000L + i * 60_000L),
                    ),
                )
            }
            repo.insertDraft(TestMeasurements.measurement()) // drafts stay out of the history
        }
        val vm = HomeViewModel(repo, PlaceRepository(db))
        composeRule.setContent {
            LaermwerkTheme { HistoryScreen(viewModel = vm, onBack = {}, onOpenResult = {}) }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("LAeq", substring = true).fetchSemanticsNodes().size == 7
        }
    }
}
