package de.sprobst.laermwerk.ui.compare

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.dsp.analysis.Audibility
import de.sprobst.laermwerk.dsp.analysis.Correction
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CompareScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val off = CompareRow(1, "Gerät", NoiseLevel.OFF, -50.0, 0.1, 3, false, true, null, null)
    private val normal = CompareRow(
        1, "Gerät", NoiseLevel.NORMAL, -40.0, 0.2, 2, false, true,
        Background(-50.0, 0.1, 3, false, stale = true),
        Comparison(10.0, Bound.EXACT, Correction.Negligible(-40.0), Audibility.DOMINANT, robust = true),
    )

    @Test
    fun showsTableValuesAndHints() {
        rule.setContent {
            CompareContent(CompareUiState(listOf(off, normal), loaded = true), onSelectLevel = {})
        }
        rule.onNodeWithText("n<3: zu wenige Wiederholungen").assertExists()
        rule.onNodeWithText("dominant").assertExists()
        rule.onNodeWithText("belastbar").assertExists()
        rule.onNodeWithText("Hintergrund veraltet (älter als 60 Minuten)").assertExists()
        rule.onNodeWithText("Differenz zu „Aus“: 10,0 dB").assertExists()
    }

    @Test
    fun emptyStateAndLevelSelection() {
        var selected: NoiseLevel? = null
        rule.setContent {
            CompareContent(CompareUiState(emptyList(), NoiseLevel.NORMAL, true), onSelectLevel = { selected = it })
        }
        rule.onNodeWithText("Noch keine gespeicherten Messungen zum Vergleichen.").assertExists()
        rule.onNodeWithText("Stufe Normal: Orte im Vergleich").assertExists()
        rule.onNodeWithText("Party").performClick()
        assert(selected == NoiseLevel.PARTY)
    }
}
