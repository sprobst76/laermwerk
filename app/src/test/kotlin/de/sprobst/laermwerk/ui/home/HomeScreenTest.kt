package de.sprobst.laermwerk.ui.home

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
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
    val composeRule = createComposeRule()

    private val db = LaermwerkDatabase.inMemory(RuntimeEnvironment.getApplication())

    @After
    fun tearDown() = db.close()

    /** Spec 3.4: CSV/JSON export must be reachable from the UI (ExportShare.exportAll is tested in ExportTest). */
    @Test
    fun exportButtonTriggersExport() {
        var exports = 0
        composeRule.setContent {
            LaermwerkTheme {
                HomeScreen(
                    viewModel = HomeViewModel(MeasurementRepository(db), PlaceRepository(db)),
                    onMeasure = {}, onLoudMark = {}, onCompare = {}, onOpenResult = {},
                    onSettings = {}, onHelp = {}, onExport = { exports++ },
                )
            }
        }
        composeRule.onNodeWithText("Export").performClick()
        assertEquals(1, exports)
    }
}
