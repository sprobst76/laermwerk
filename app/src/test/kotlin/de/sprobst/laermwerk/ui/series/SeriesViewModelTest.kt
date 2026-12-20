package de.sprobst.laermwerk.ui.series

import de.sprobst.laermwerk.data.LaermwerkDatabase
import de.sprobst.laermwerk.data.MeasurementRepository
import de.sprobst.laermwerk.data.MeasurementStatus
import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.data.SeriesRepository
import de.sprobst.laermwerk.data.SeriesState
import de.sprobst.laermwerk.dsp.analysis.ValidityFlag
import de.sprobst.laermwerk.service.FailureReason
import de.sprobst.laermwerk.service.MeasurementRequest
import de.sprobst.laermwerk.service.MeasurementState
import de.sprobst.laermwerk.service.SeriesPlan
import de.sprobst.laermwerk.ui.measure.TestMeasurements
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
class SeriesViewModelTest {
    private lateinit var db: LaermwerkDatabase
    private lateinit var measurements: MeasurementRepository
    private lateinit var series: SeriesRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val controller = MutableStateFlow<MeasurementState>(MeasurementState.Idle)
    private val started = mutableListOf<MeasurementRequest>()
    private var resets = 0
    private var placeId = 0L
    private var seriesId = 0L

    @Before
    fun setUp() {
        db = LaermwerkDatabase.inMemory(RuntimeEnvironment.getApplication())
        measurements = MeasurementRepository(db)
        series = SeriesRepository(db)
        runBlocking {
            placeId = db.placeDao().observeAll().first().first().id
            seriesId = series.start(placeId, SeriesPlan.standard(repeats = 2).toJson(), "1 m vor dem Ventil")
        }
    }

    @After
    fun tearDown() {
        runBlocking { scope.coroutineContext[kotlinx.coroutines.Job]!!.cancelAndJoin() }
        // A Room query started by a cancelled collector may still be queued; let both executors drain first so it
        // cannot report "connection pool is closed" into the next test.
        for (executor in listOf(db.queryExecutor, db.transactionExecutor)) {
            val drained = java.util.concurrent.CountDownLatch(1)
            executor.execute { drained.countDown() }
            drained.await(5, java.util.concurrent.TimeUnit.SECONDS)
        }
        db.close()
    }

    private fun viewModel() = SeriesViewModel(
        seriesId, series, measurements, controller,
        startRun = { started += it },
        onAbort = {},
        resetController = { resets++; controller.value = MeasurementState.Idle },
        countdownS = 10,
        scopeOverride = scope,
    )

    private suspend fun SeriesViewModel.until(predicate: (SeriesUiState) -> Boolean): SeriesUiState =
        withTimeout(10_000) { state.first(predicate) }

    /** What the controller does at the end of a run: insert a tagged DRAFT, then report Finished. */
    private suspend fun finishRun(req: MeasurementRequest, flags: Int = 0): Long {
        val id = measurements.insertDraft(
            TestMeasurements.measurement(placeId = req.placeId, flags = flags)
                .copy(seriesId = req.seriesId, seriesStep = req.seriesStep, levelChosen = req.level),
        )
        controller.value = MeasurementState.Finished(id)
        return id
    }

    @Test
    fun startNextRequestsTheFirstPlannedRunTaggedWithSeriesAndStep() = runBlocking {
        val vm = viewModel()
        vm.until { it.progress != null }
        vm.startNext()
        val req = started.single()
        assertEquals(NoiseLevel.OFF, req.level)
        assertEquals(seriesId, req.seriesId)
        assertEquals(0, req.seriesStep)
        assertEquals(60, req.durationS)
        assertEquals(10, req.countdownS)
        assertEquals("1 m vor dem Ventil", req.positionNote)
    }

    @Test
    fun finishedRunIsSavedAutomaticallyAndTheNextRunFollows() = runBlocking {
        val vm = viewModel()
        vm.until { it.progress != null }
        vm.startNext()
        val id = finishRun(started.single())

        val st = vm.until { it.progress?.completed == 1 }
        assertEquals(MeasurementStatus.SAVED, measurements.getMeasurement(id)!!.status)
        assertEquals(1, st.progress!!.next!!.index)
        assertNull(st.notice)
        assertTrue(resets >= 1)
        vm.startNext()
        assertEquals(1, started.last().seriesStep)
    }

    @Test
    fun rejectedRunIsNotCountedAndTheSameRunIsOfferedAgain() = runBlocking {
        val vm = viewModel()
        vm.until { it.progress != null }
        vm.startNext()
        finishRun(started.single(), flags = TestMeasurements.flags(ValidityFlag.CLIPPED))

        val st = vm.until { it.notice == SeriesNotice.REJECTED }
        assertEquals(0, st.progress!!.completed)
        assertEquals(0, st.progress!!.next!!.index)
        vm.startNext()
        assertEquals(0, started.last().seriesStep)
        assertEquals(2, started.size)
    }

    @Test
    fun failedRunShowsNoticeAndKeepsTheStep() = runBlocking {
        val vm = viewModel()
        vm.until { it.progress != null }
        vm.startNext()
        controller.value = MeasurementState.Failed(FailureReason.SILENCED)
        val st = vm.until { it.notice == SeriesNotice.FAILED }
        assertEquals(0, st.progress!!.next!!.index)
    }

    @Test
    fun startNextIsIgnoredWhileAMeasurementIsActive() = runBlocking {
        val vm = viewModel()
        vm.until { it.progress != null }
        controller.value = MeasurementState.Countdown(5, 10)
        vm.until { it.measuring.isActive }
        vm.startNext()
        assertTrue(started.isEmpty())
    }

    @Test
    fun seriesEndsAsDoneWhenAllRunsAreSavedAndStopSeriesAborts() = runBlocking {
        val vm = viewModel()
        vm.until { it.progress != null }
        val plan = SeriesPlan.standard(repeats = 2)
        for (run in plan.runs) {
            vm.startNext()
            finishRun(started.last())
            vm.until { it.progress?.completed == run.index + 1 }
        }
        vm.until { it.series?.state == SeriesState.DONE }
        assertEquals(SeriesState.DONE, series.get(seriesId)?.state)

        val other = series.start(placeId, plan.toJson())
        val vm2 = SeriesViewModel(
            other, series, measurements, controller, {}, {}, {}, scopeOverride = scope,
        )
        vm2.until { it.progress != null }
        vm2.stopSeries()
        vm2.until { it.series?.state == SeriesState.ABORTED }
        Unit
    }
}
