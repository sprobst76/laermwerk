package de.sprobst.laermwerk.ui.measure

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import de.sprobst.laermwerk.service.MeasurementState
import de.sprobst.laermwerk.ui.theme.LaermwerkTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F2: in a short landscape window the abort button must be reachable by scrolling. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w640dp-h300dp-land")
class MeasuringScreenLandscapeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun abortButtonReachableInLandscape() {
        var aborts = 0
        composeRule.setContent {
            LaermwerkTheme {
                MeasuringContent(
                    state = MeasurementState.Running(10.0, 60, -40.0, null),
                    onAbort = { aborts++ },
                    onClose = {},
                    onNewMeasurement = {},
                )
            }
        }
        composeRule.onNodeWithText("Abbrechen").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(1, aborts)
    }
}
