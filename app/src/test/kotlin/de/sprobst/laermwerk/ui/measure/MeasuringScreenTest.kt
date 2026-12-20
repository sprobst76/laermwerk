package de.sprobst.laermwerk.ui.measure

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.test.core.app.ActivityScenario
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.sprobst.laermwerk.service.FailureReason
import de.sprobst.laermwerk.service.MeasurementState
import de.sprobst.laermwerk.ui.theme.LaermwerkTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Robolectric sandbox pinned to SDK 35, see LaermwerkDatabaseTest. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MeasuringScreenTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    /** Stands in for the app-wide controller: lives outside the activity, like the real singleton. */
    private val state = MutableStateFlow<MeasurementState>(MeasurementState.Countdown(10, 10))
    private var aborts = 0
    private var closes = 0
    private var finishedId: Long? = null

    private lateinit var scenario: ActivityScenario<ComponentActivity>

    /** Like an activity's onCreate: every (re)created activity renders the same screen from the same flow. */
    private fun render() {
        scenario.onActivity { activity ->
            activity.setContent {
                LaermwerkTheme {
                    MeasuringScreen(
                        stateFlow = state,
                        onAbort = { aborts++ },
                        onFinished = { finishedId = it },
                        onClose = { closes++ },
                        onNewMeasurement = {},
                    )
                }
            }
        }
    }

    @Before
    fun setUp() {
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        render()
    }

    @After
    fun tearDown() = scenario.close()

    @Test
    fun countdownShowsSecondsAndAbort() {
        composeRule.onNodeWithText("Messung startet in").assertExists()
        composeRule.onNodeWithText("10").assertExists()
        state.value = MeasurementState.Countdown(7, 10)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("7").assertExists()
        composeRule.onNodeWithText("Abbrechen").performClick()
        assertEquals(1, aborts)
    }

    @Test
    fun runningShowsRelativeLevelAndRemainingTime() {
        state.value = MeasurementState.Running(30.2, 120, -42.34, null)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("-42").assertExists()
        composeRule.onNodeWithText("Vergleichswert (dB, unkalibriert): zählt nur im Vergleich mit „Aus“").assertExists()
        composeRule.onNodeWithText("Noch 90 s").assertExists()
    }

    @Test
    fun runningWithOffsetShowsCalibratedLevel() {
        state.value = MeasurementState.Running(0.0, 30, -50.0, 94.0)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("44").assertExists()
        composeRule.onNodeWithText("dB(A), aktueller Pegel (Fast)").assertExists()
    }

    @Test
    fun runningWithoutDataYetShowsDash() {
        state.value = MeasurementState.Running(0.0, 30, Double.NEGATIVE_INFINITY, null)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(ResultModel.DASH).assertExists()
    }

    @Test
    fun failureReasonsShowTextAndHideAbort() {
        FailureReason.entries.forEach { reason ->
            state.value = MeasurementState.Failed(reason, null)
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Messung fehlgeschlagen").assertExists()
            composeRule.onAllNodesWithText("Abbrechen").assertCountEquals(0)
        }
        state.value = MeasurementState.Failed(FailureReason.SILENCED, null)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Zurück zur Startseite").performClick()
        assertEquals(1, closes)
    }

    @Test
    fun finishedReportsMeasurementId() {
        state.value = MeasurementState.Finished(42)
        composeRule.waitForIdle()
        assertEquals(42L, finishedId)
    }

    @Test
    fun rotationKeepsCountdownAndRunningState() {
        state.value = MeasurementState.Countdown(6, 10)
        composeRule.waitForIdle()
        scenario.recreate()
        render()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("6").assertExists()
        assertEquals("no abort caused by recreation", 0, aborts)

        state.value = MeasurementState.Running(10.0, 60, -40.0, null)
        composeRule.waitForIdle()
        scenario.recreate()
        render()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Noch 50 s").assertExists()
        composeRule.onNodeWithText("-40").assertExists()
        assertEquals(0, aborts)

        // The measurement goes on after recreation: new values reach the new activity.
        state.value = MeasurementState.Running(20.0, 60, -35.0, null)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Noch 40 s").assertExists()
    }
}
