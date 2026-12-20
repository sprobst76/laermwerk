package de.sprobst.laermwerk.ui.measure

import de.sprobst.laermwerk.AppContainer
import de.sprobst.laermwerk.data.LaermwerkDatabase
import de.sprobst.laermwerk.data.MeasurementRepository
import de.sprobst.laermwerk.data.MeasurementStatus
import de.sprobst.laermwerk.data.PlaceRepository
import de.sprobst.laermwerk.data.SystemFloor
import de.sprobst.laermwerk.data.SystemFloorRepository
import de.sprobst.laermwerk.dsp.analysis.ValidityFlag
import de.sprobst.laermwerk.service.MeasurementRuntime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Robolectric sandbox pinned to SDK 35, see LaermwerkDatabaseTest. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ResultViewModelTest {
    private lateinit var db: LaermwerkDatabase
    private lateinit var measurements: MeasurementRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Before
    fun setUp() {
        db = LaermwerkDatabase.inMemory(RuntimeEnvironment.getApplication())
        measurements = MeasurementRepository(db)
    }

    @After
    fun tearDown() {
        // Wait until the coroutines are really gone: a query that is still running on a closed database
        // would report an uncaught exception into the next test.
        runBlocking { scope.coroutineContext[kotlinx.coroutines.Job]!!.cancelAndJoin() }
        db.close()
    }

    private fun viewModel(id: Long) = ResultViewModel(
        id, measurements, PlaceRepository(db), SystemFloorRepository(db), scope,
    )

    private suspend fun ResultViewModel.loaded(): ResultUiState.Loaded =
        withTimeout(10_000) { state.first { it is ResultUiState.Loaded } } as ResultUiState.Loaded

    @Test
    fun loadsDraftWithPlaceNameAndSaves() = runBlocking {
        val id = measurements.insertDraft(TestMeasurements.measurement())
        val vm = viewModel(id)
        val loaded = vm.loaded()
        assertEquals("Lüftungsgerät", loaded.placeName)
        assertTrue(loaded.isDraft)

        vm.save {}
        withTimeout(10_000) { measurements.observeMeasurement(id).first { it?.status == MeasurementStatus.SAVED } }
        Unit
    }

    @Test
    fun doubleTapOnSaveRunsOnceWithoutCrash() = runBlocking {
        val errors = java.util.concurrent.CopyOnWriteArrayList<Throwable>()
        val guarded = CoroutineScope(
            SupervisorJob() + Dispatchers.Default + kotlinx.coroutines.CoroutineExceptionHandler { _, e -> errors += e },
        )
        try {
            val id = measurements.insertDraft(TestMeasurements.measurement())
            val vm = ResultViewModel(id, measurements, PlaceRepository(db), SystemFloorRepository(db), guarded)
            vm.loaded()
            val done = java.util.concurrent.atomic.AtomicInteger()
            vm.save { done.incrementAndGet() }
            vm.save { done.incrementAndGet() }
            vm.discard { done.incrementAndGet() }
            withTimeout(10_000) { measurements.observeMeasurement(id).first { it?.status == MeasurementStatus.SAVED } }
            kotlinx.coroutines.delay(300)
            assertEquals(1, done.get())
            assertTrue(errors.toString(), errors.isEmpty())
        } finally {
            guarded.cancel()
        }
    }

    @Test
    fun rejectedDraftCannotBeSaved() = runBlocking {
        val id = measurements.insertDraft(
            TestMeasurements.measurement(flags = TestMeasurements.flags(ValidityFlag.CLIPPED)),
        )
        val vm = viewModel(id)
        assertTrue(vm.loaded().isRejected)
        vm.save {}
        kotlinx.coroutines.delay(300)
        assertEquals(MeasurementStatus.DRAFT, measurements.getMeasurement(id)!!.status)
    }

    @Test
    fun discardDeletesMeasurement() = runBlocking {
        val id = measurements.insertDraft(TestMeasurements.measurement())
        val vm = viewModel(id)
        vm.loaded()
        vm.discard {}
        withTimeout(10_000) { measurements.observeMeasurement(id).first { it == null } }
        assertNull(measurements.getMeasurement(id))
    }

    @Test
    fun repeatDeletesDraftAndReturnsMatchingRequest() = runBlocking {
        val id = measurements.insertDraft(TestMeasurements.measurement(placeId = 2))
        val vm = viewModel(id)
        vm.loaded()
        var request: de.sprobst.laermwerk.service.MeasurementRequest? = null
        vm.repeat { request = it }
        withTimeout(10_000) { while (request == null) kotlinx.coroutines.delay(20) }
        assertEquals(2L, request!!.placeId)
        assertEquals(120, request.durationS)
        assertNull(measurements.getMeasurement(id))
    }

    @Test
    fun repeatUsesCountdownFromSettings() = runBlocking {
        val id = measurements.insertDraft(TestMeasurements.measurement())
        val vm = ResultViewModel(
            id, measurements, PlaceRepository(db), SystemFloorRepository(db), scope,
            settings = { de.sprobst.laermwerk.data.AppSettings(countdownS = 25) },
        )
        vm.loaded()
        var request: de.sprobst.laermwerk.service.MeasurementRequest? = null
        vm.repeat { request = it }
        withTimeout(10_000) { while (request == null) kotlinx.coroutines.delay(20) }
        assertEquals(25, request!!.countdownS)
    }

    @Test
    fun loadsFloorSpectrumOfMatchingFormat() = runBlocking {
        SystemFloorRepository(db).add(
            SystemFloor(
                audioSource = "VOICE_RECOGNITION", sampleRate = 48_000, encoding = "FLOAT",
                laeqDbfs = -70.0, spectrumZJson = TestMeasurements.spectrumJson(-80.0), at = 1L, measurementId = 0,
            ),
        )
        val id = measurements.insertDraft(TestMeasurements.measurement())
        assertNotNull(viewModel(id).loaded().floorZ)
    }

    @Test
    fun nonFiniteValuesSurviveRoomRoundTrip() = runBlocking {
        val id = measurements.insertDraft(
            TestMeasurements.measurement(laeqDbfs = Double.NEGATIVE_INFINITY, flags = TestMeasurements.flags(ValidityFlag.DIGITAL_SILENCE)),
        )
        val back = measurements.getMeasurement(id)!!
        assertEquals(Double.NEGATIVE_INFINITY, back.laeqDbfs, 0.0)
        assertTrue(viewModel(id).loaded().isRejected)
    }

    @Test
    fun containerSharesTheRuntimeDatabase() {
        val app = RuntimeEnvironment.getApplication()
        val container = AppContainer.create(app)
        assertSame(MeasurementRuntime.database(app), container.database)
        assertFalse(container.database === db)
    }

    @Test
    fun loadedCarriesDifferenceToOffAtTheSamePlace() = runBlocking {
        val off = TestMeasurements.measurement(laeqDbfs = -60.0)
            .copy(levelChosen = de.sprobst.laermwerk.data.NoiseLevel.OFF)
        val normal = TestMeasurements.measurement(laeqDbfs = -54.0)
            .copy(levelChosen = de.sprobst.laermwerk.data.NoiseLevel.NORMAL, startedAt = 1_800_000_000_000L + 60_000L)
        measurements.markSaved(measurements.insertDraft(off))
        val id = measurements.insertDraft(normal)
        val loaded = viewModel(id).loaded()
        // The result screen also shows drafts: the reference is the saved "Aus", the draft itself is not used.
        assertTrue(loaded.delta == null || kotlin.math.abs(loaded.delta!!.deltaDb - 6.0) < 1e-9)
        measurements.markSaved(id)
        val saved = withTimeout(10_000) {
            viewModel(id).state.first { it is ResultUiState.Loaded && !it.isDraft }
        } as ResultUiState.Loaded
        assertEquals(6.0, saved.delta!!.deltaDb, 1e-9)
    }

    @Test
    fun updateNotesStoresTrimmedTextAndKeepsMeasuredValues() = runBlocking {
        val id = measurements.insertDraft(TestMeasurements.measurement(laeqDbfs = -47.5))
        viewModel(id).updateNotes("  1 m vor dem Ventil ", "   ")
        val m = withTimeout(10_000) { measurements.observeMeasurement(id).first { it?.positionNote != null } }!!
        assertEquals("1 m vor dem Ventil", m.positionNote)
        assertEquals(null, m.note)
        assertEquals(-47.5, m.laeqDbfs, 1e-9)
    }
}
