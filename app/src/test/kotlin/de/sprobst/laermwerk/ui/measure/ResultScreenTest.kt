package de.sprobst.laermwerk.ui.measure

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import de.sprobst.laermwerk.R
import de.sprobst.laermwerk.data.Measurement
import de.sprobst.laermwerk.data.MeasurementStatus
import de.sprobst.laermwerk.dsp.analysis.ValidityFlag
import de.sprobst.laermwerk.ui.help.helpTextRes
import de.sprobst.laermwerk.ui.theme.LaermwerkTheme
import org.junit.Assert.assertEquals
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
class ResultScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var shown by mutableStateOf(TestMeasurements.measurement())
    private var floorZ: DoubleArray? by mutableStateOf(null)
    private var delta: Delta? by mutableStateOf(null)
    private var notes: Pair<String?, String?>? = null
    private var saves = 0
    private var discards = 0
    private var repeats = 0

    @Before
    fun setUp() {
        composeRule.setContent {
            LaermwerkTheme {
                ResultContent(
                    measurement = shown,
                    placeName = "Schlafzimmer",
                    floorZ = floorZ,
                    delta = delta,
                    onNotes = { p, n -> notes = p to n },
                    onSave = { saves++ },
                    onDiscard = { discards++ },
                    onRepeat = { repeats++ },
                )
            }
        }
    }

    private fun show(m: Measurement) {
        shown = m
        composeRule.waitForIdle()
    }

    private fun text(res: Int): String = RuntimeEnvironment.getApplication().getString(res)

    private fun assertNoSaveButton() = composeRule.onAllNodesWithText("Speichern").assertCountEquals(0)

    @Test
    fun everyRejectingFlagShowsErrorAndNoSaveButton() {
        ValidityFlag.entries.filter { it.rejecting }.forEach { flag ->
            show(TestMeasurements.measurement(flags = TestMeasurements.flags(flag)))
            composeRule.onNodeWithText("Messung abgelehnt").assertExists()
            composeRule.onNodeWithText(text(flag.helpTextRes())).assertExists()
            assertNoSaveButton()
            composeRule.onNodeWithText("Wiederholen").assertExists()
            composeRule.onNodeWithText("Verwerfen").assertExists()
        }
    }

    @Test
    fun rejectingFlagWinsOverWarnings() {
        show(
            TestMeasurements.measurement(
                flags = TestMeasurements.flags(ValidityFlag.CLIPPED, ValidityFlag.UNCALIBRATED, ValidityFlag.UNSTABLE),
            ),
        )
        composeRule.onNodeWithText("Messung abgelehnt").assertExists()
        assertNoSaveButton()
    }

    @Test
    fun everyWarningFlagShowsHintAndKeepsSaveButton() {
        ValidityFlag.entries.filter { !it.rejecting }.forEach { flag ->
            show(TestMeasurements.measurement(flags = TestMeasurements.flags(flag), floorLaeqDbfs = -55.0))
            composeRule.onNodeWithText(text(flag.helpTextRes())).assertExists()
            composeRule.onNodeWithText("Speichern").assertExists()
            composeRule.onAllNodesWithText("Messung abgelehnt").assertCountEquals(0)
        }
    }

    @Test
    fun allWarningsAtOnce() {
        val all = ValidityFlag.entries.filter { !it.rejecting }
        show(TestMeasurements.measurement(flags = TestMeasurements.flags(*all.toTypedArray()), floorLaeqDbfs = -55.0))
        all.forEach { composeRule.onNodeWithText(text(it.helpTextRes())).assertExists() }
        composeRule.onNodeWithText("Speichern").assertExists()
    }

    @Test
    fun uncalibratedShowsRelativeLabelCalibratedShowsDbA() {
        show(TestMeasurements.measurement())
        composeRule.onNodeWithText("Werte in dB(A) relativ, nicht kalibriert").assertExists()
        composeRule.onNodeWithText("-50,0").assertExists()

        show(TestMeasurements.measurement(calibrationOffsetDb = 94.0))
        composeRule.onNodeWithText("Werte in dB(A), kalibriert").assertExists()
        composeRule.onNodeWithText("44,0").assertExists()
    }

    @Test
    fun nearFloorShowsUpperBound() {
        show(
            TestMeasurements.measurement(
                flags = TestMeasurements.flags(ValidityFlag.NEAR_FLOOR),
                calibrationOffsetDb = 94.0,
                floorLaeqDbfs = -55.0,
            ),
        )
        composeRule.onNodeWithText("≤ 42,0").assertExists()
        composeRule.onNodeWithText(text(R.string.result_near_floor_note)).assertExists()
    }

    @Test
    fun nonFiniteValuesRenderAsDashWithoutCrash() {
        val nullBands = (0 until 27).joinToString(prefix = "[", postfix = "]") { "null" }
        show(
            TestMeasurements.measurement(
                laeqDbfs = Double.NEGATIVE_INFINITY,
                spectrumZJson = nullBands,
                peakHz = Double.NaN,
                peakProminenceDb = Double.POSITIVE_INFINITY,
            ),
        )
        composeRule.onAllNodesWithText(ResultModel.DASH).assertCountEquals(4) // LAeq, LAFmax, LAFmin, L95
        show(TestMeasurements.measurement(laeqDbfs = Double.NaN, spectrumZJson = "not json"))
        composeRule.onNodeWithText("Kein Spektrum verfügbar.").assertExists()
        show(TestMeasurements.measurement(laeqDbfs = Double.NEGATIVE_INFINITY, floorLaeqDbfs = Double.NEGATIVE_INFINITY,
            flags = TestMeasurements.flags(ValidityFlag.NEAR_FLOOR)))
        composeRule.onNodeWithText("LAeq").assertExists()
    }

    @Test
    fun spectrumToggleAndPeakHint() {
        show(TestMeasurements.measurement(peakHz = 1000.0, peakProminenceDb = 12.5))
        composeRule.onNodeWithText("Tonspitze bei 1000 Hz, 12,5 dB über der Umgebung").assertExists()
        composeRule.onNodeWithText("Z (unbewertet)").assertIsSelected()
        composeRule.onNodeWithText("A-bewertet").performScrollTo().performClick()
        composeRule.onNodeWithText("A-bewertet").assertIsSelected()
        composeRule.onNodeWithText("Terzspektrum").assertExists()
    }

    @Test
    fun nearFloorBandsFromFloorSpectrumDoNotCrash() {
        floorZ = DoubleArray(27) { -62.0 }
        show(TestMeasurements.measurement(floorLaeqDbfs = -55.0))
        composeRule.onNodeWithText("Terzspektrum").assertExists()
    }

    @Test
    fun savedMeasurementOffersDeleteNotSave() {
        show(TestMeasurements.measurement(status = MeasurementStatus.SAVED))
        assertNoSaveButton()
        composeRule.onNodeWithText("Löschen").assertExists()
        composeRule.onNodeWithText("Gespeichert").assertExists()
    }

    @Test
    fun buttonsInvokeCallbacksAndDetailsExpand() {
        show(TestMeasurements.measurement())
        composeRule.onNodeWithText("Speichern").performScrollTo().performClick()
        composeRule.onNodeWithText("Wiederholen").performScrollTo().performClick()
        composeRule.onNodeWithText("Verwerfen").performScrollTo().performClick()
        assertEquals(listOf(1, 1, 1), listOf(saves, repeats, discards))

        composeRule.onNodeWithText("Details anzeigen").performScrollTo().performClick()
        composeRule.onNodeWithText("Quelle: VOICE_RECOGNITION").assertExists()
        composeRule.onNodeWithText("Format: 48000 Hz, FLOAT, effektiv 16 Bit").assertExists()
    }

    /** K1: the headline is the difference to "Aus"; without a reference the hint says what is missing. */
    @Test
    fun headlineShowsDifferenceToOffOrTheMissingReference() {
        show(TestMeasurements.measurement())
        composeRule.onNodeWithText("Noch kein Vergleich: „Aus“ am selben Ort fehlt").assertExists()

        delta = Delta(deltaDb = 6.2, audibility = de.sprobst.laermwerk.dsp.analysis.Audibility.CLEARLY, offCount = 2, atLeast = false)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("+6 dB über „Aus“").assertExists()
        composeRule.onNodeWithText("etwa: deutlich (Faustregel)").assertExists()

        delta = Delta(deltaDb = 4.0, audibility = de.sprobst.laermwerk.dsp.analysis.Audibility.PERCEPTIBLE, offCount = 1, atLeast = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("mindestens +4 dB über „Aus“").assertExists()
    }

    /** F11: position and note can be typed; they are handed over together with the confirmation. */
    @Test
    fun notesAreHandedOverWithSave() {
        show(TestMeasurements.measurement(status = de.sprobst.laermwerk.data.MeasurementStatus.DRAFT))
        composeRule.onNodeWithText("Notiz").performScrollTo().performTextInput("Ventil klappert")
        composeRule.onNodeWithText("Speichern").performScrollTo().performClick()
        assertEquals(1, saves)
        assertEquals("" to "Ventil klappert", notes)
    }
}
