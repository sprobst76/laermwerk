package de.sprobst.laermwerk.ui.calibration

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import de.sprobst.laermwerk.data.CalibrationMethod
import de.sprobst.laermwerk.data.CalibrationRepository
import de.sprobst.laermwerk.data.LaermwerkDatabase
import de.sprobst.laermwerk.data.MeasurementRepository
import de.sprobst.laermwerk.data.SystemFloorRepository
import de.sprobst.laermwerk.dsp.analysis.ValidityFlag
import de.sprobst.laermwerk.data.MeasurementPurpose
import de.sprobst.laermwerk.service.MeasurementRequest
import de.sprobst.laermwerk.ui.measure.ResultContent
import de.sprobst.laermwerk.ui.measure.TestMeasurements
import de.sprobst.laermwerk.ui.theme.LaermwerkTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
class CalibrationTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: LaermwerkDatabase
    private lateinit var measurements: MeasurementRepository
    private lateinit var floors: SystemFloorRepository
    private lateinit var calibrations: CalibrationRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Before
    fun setUp() {
        db = LaermwerkDatabase.inMemory(RuntimeEnvironment.getApplication())
        measurements = MeasurementRepository(db)
        floors = SystemFloorRepository(db)
        calibrations = CalibrationRepository(db)
    }

    @After
    fun tearDown() {
        composeRule.activityRule.scenario.close() // dispose composition/ViewModels before the DB goes away
        scope.cancel()
        db.close()
    }

    private fun viewModel(id: Long) =
        CalibrationResultViewModel(id, measurements, floors, calibrations, { 42L }, scope)

    private suspend fun CalibrationResultViewModel.loaded() =
        withTimeout(10_000) { state.first { it is CalibrationResultState.Loaded } }

    private suspend fun await(block: (CompletableDeferred<Unit>) -> Unit) =
        withTimeout(10_000) { CompletableDeferred<Unit>().also(block).await() }

    // --- pure logic ---

    @Test
    fun offsetIsReferenceMinusMeasuredDbfs() {
        assertEquals(97.3, CalibrationModel.offset(62.3, -35.0), 1e-9)
        assertEquals("+97,3 dB", CalibrationModel.formatOffset(97.3))
    }

    @Test
    fun referenceParsingAcceptsCommaAndRejectsGarbage() {
        assertEquals(62.5, CalibrationModel.parseReference("62,5")!!, 1e-9)
        assertEquals(62.5, CalibrationModel.parseReference(" 62.5 ")!!, 1e-9)
        assertNull(CalibrationModel.parseReference(""))
        assertNull(CalibrationModel.parseReference("abc"))
        assertNull(CalibrationModel.parseReference("5"))
        assertNull(CalibrationModel.parseReference("NaN"))
    }

    @Test
    fun markerRequestsCarryPurposeAndSurviveJson() {
        val floor = CalibrationModel.floorRequest(3)
        val cal = CalibrationModel.calibrationRequest(3)
        assertEquals(MeasurementPurpose.FLOOR, MeasurementRequest.fromJson(floor.toJson()).purpose)
        assertEquals(30, cal.durationS)
        assertEquals(MeasurementPurpose.CALIBRATION, MeasurementRequest.fromJson(cal.toJson()).purpose)
        // Requests persisted before the purpose field existed stay normal.
        val legacy = """{"placeId":1,"level":"NORMAL","durationS":120,"countdownS":10}"""
        assertEquals(MeasurementPurpose.NORMAL, MeasurementRequest.fromJson(legacy).purpose)
    }

    // --- persistence ---

    @Test
    fun savingFloorStoresItForItsFormatAndRemovesDraft() = runBlocking {
        val id = measurements.insertDraft(TestMeasurements.measurement(laeqDbfs = -62.0))
        val vm = viewModel(id)
        vm.loaded()
        await { done -> vm.saveFloor { done.complete(Unit) } }
        val floor = floors.observeLatest("VOICE_RECOGNITION", 48_000, "FLOAT").first()
        assertNotNull(floor)
        assertEquals(-62.0, floor!!.laeqDbfs, 1e-9)
        assertNull(floors.observeLatest("VOICE_RECOGNITION", 44_100, "FLOAT").first())
        assertNull(measurements.getMeasurement(id))
        assertEquals(1, floors.observeAllLatest().first().size)
    }

    @Test
    fun savingCalibrationAppliesOnlyToMatchingFormat() = runBlocking {
        val id = measurements.insertDraft(TestMeasurements.measurement(laeqDbfs = -35.0))
        val vm = viewModel(id)
        vm.loaded()
        assertTrue(vm.saveCalibration("62,3", CalibrationMethod.CLASS2_METER) {})
        val active = withTimeout(10_000) {
            calibrations.observeActive("VOICE_RECOGNITION", 48_000, "FLOAT").first { it != null }
        }!!
        assertEquals(97.3, active.offsetDb, 1e-9)
        assertEquals(62.3, active.reference, 1e-9)
        assertEquals(CalibrationMethod.CLASS2_METER, active.method)
        assertNull(calibrations.observeActive("VOICE_RECOGNITION", 44_100, "FLOAT").first())
        assertNull(calibrations.observeActive("UNPROCESSED", 48_000, "FLOAT").first())
        assertNull(calibrations.observeActive("VOICE_RECOGNITION", 48_000, "PCM_16").first())
    }

    @Test
    fun newCalibrationReplacesTheActiveOne() = runBlocking {
        repeat(2) { i ->
            val id = measurements.insertDraft(TestMeasurements.measurement(laeqDbfs = -40.0))
            val vm = viewModel(id)
            vm.loaded()
            await { done -> vm.saveCalibration("${60 + i}", CalibrationMethod.CLASS2_METER) { done.complete(Unit) } }
        }
        val all = calibrations.observeAllActive().first()
        assertEquals(1, all.size)
        assertEquals(61.0, all.single().reference, 1e-9)
    }

    @Test
    fun rejectedRunAndInvalidReferenceAreNotStored() = runBlocking {
        val bad = measurements.insertDraft(
            TestMeasurements.measurement(flags = TestMeasurements.flags(ValidityFlag.CLIPPED)),
        )
        val vm = viewModel(bad)
        vm.loaded()
        assertFalse(vm.saveCalibration("60", CalibrationMethod.CLASS2_METER) {})
        vm.saveFloor {}

        val ok = measurements.insertDraft(TestMeasurements.measurement())
        val vm2 = viewModel(ok)
        vm2.loaded()
        assertFalse(vm2.saveCalibration("abc", CalibrationMethod.CLASS2_METER) {})
        kotlinx.coroutines.delay(300)
        assertTrue(floors.observeAllLatest().first().isEmpty())
        assertTrue(calibrations.observeAllActive().first().isEmpty())
    }

    // --- compose ---

    @Test
    fun referenceAppShowsWarningAndSaveNeedsValidReference() {
        composeRule.setContent {
            LaermwerkTheme {
                CalibrationResultContent(
                    purpose = MeasurementPurpose.CALIBRATION,
                    measurement = TestMeasurements.measurement(laeqDbfs = -35.0),
                    onSaveFloor = {},
                    onSaveCalibration = { _, _ -> },
                    onDiscard = {},
                )
            }
        }
        composeRule.onNodeWithText("Kalibrierung speichern").assertIsNotEnabled()
        composeRule.onNodeWithText("Referenzpegel in dB(A)").performTextInput("62,3")
        composeRule.onNodeWithText("Kalibrierung speichern").assertIsEnabled()
        composeRule.onNodeWithText("Offset: +97,3 dB").assertExists()
        composeRule.onNodeWithText("Warnung: Eine Referenz-App", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Referenz-App (grob)").performClick()
        composeRule.onNodeWithText("Warnung: Eine Referenz-App", substring = true).assertExists()
    }

    @Test
    fun resultSwitchesFromRelativeToCalibratedOnceCalibrationApplies() {
        var offset: Double? by mutableStateOf(null)
        composeRule.setContent {
            LaermwerkTheme {
                ResultContent(
                    measurement = TestMeasurements.measurement(calibrationOffsetDb = offset),
                    placeName = "Schlafzimmer",
                    floorZ = null,
                    onSave = {},
                    onDiscard = {},
                    onRepeat = {},
                )
            }
        }
        composeRule.onNodeWithText("Werte in dB(A) relativ, nicht kalibriert").assertExists()
        offset = 97.3
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Werte in dB(A), kalibriert").assertExists()
    }
}
