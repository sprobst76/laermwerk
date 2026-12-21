package de.sprobst.laermwerk.data

import de.sprobst.laermwerk.ui.measure.TestMeasurements
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SeriesRepositoryTest {
    private lateinit var db: LaermwerkDatabase
    private var now = 1_000L
    private lateinit var repo: SeriesRepository
    private var placeId = 0L

    @Before
    fun setUp() {
        db = LaermwerkDatabase.inMemory(RuntimeEnvironment.getApplication())
        repo = SeriesRepository(db) { now }
        placeId = runBlocking { db.placeDao().insert(Place(name = "Schlafzimmer", sortOrder = 9, builtIn = false)) }
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun startedSeriesIsRunningAndOfferedForResuming() = runBlocking {
        val id = repo.start(placeId, "{}", "  1 m vor dem Ventil ")
        val running = repo.observeRunning().first()
        assertEquals(id, running?.id)
        assertEquals("1 m vor dem Ventil", running?.positionNote)
        assertNull(running?.endedAt)
    }

    @Test
    fun startingANewSeriesClosesTheOldOneButKeepsItsMeasurements() = runBlocking {
        val first = repo.start(placeId, "{}")
        db.measurementDao().insert(
            TestMeasurements.measurement(placeId = placeId, status = MeasurementStatus.SAVED).copy(seriesId = first, seriesStep = 0),
        )
        now = 2_000L
        val second = repo.start(placeId, "{}")

        assertEquals(SeriesState.ABORTED, repo.get(first)?.state)
        assertEquals(2_000L, repo.get(first)?.endedAt)
        assertEquals(second, repo.observeRunning().first()?.id)
        assertEquals(1, repo.observeMeasurements(first).first().size)
    }

    @Test
    fun finishSetsTerminalStateOnceAndRejectsRunning() = runBlocking {
        val id = repo.start(placeId, "{}")
        now = 5_000L
        repo.finish(id, SeriesState.DONE)
        now = 9_000L
        repo.finish(id, SeriesState.ABORTED) // already terminal: ignored
        assertEquals(SeriesState.DONE, repo.get(id)?.state)
        assertEquals(5_000L, repo.get(id)?.endedAt)
        assertNull(repo.observeRunning().first())
        assertThrows(IllegalArgumentException::class.java) { runBlocking { repo.finish(id, SeriesState.RUNNING) } }
        Unit
    }

    @Test
    fun changesAreListedNewestFirstAndBlankTextIsRejected() = runBlocking {
        repo.addChange("  Filter getauscht ", at = 100L)
        repo.addChange("Ventil neu eingestellt", at = 200L)
        val list = repo.observeChanges().first()
        assertEquals(listOf("Ventil neu eingestellt", "Filter getauscht"), list.map { it.text })
        assertNotNull(list.first().id)
        assertThrows(IllegalArgumentException::class.java) { runBlocking { repo.addChange("   ") } }
        Unit
    }

    @Test
    fun deletedChangeIsGone() = runBlocking {
        repo.addChange("Filter getauscht", at = 100L)
        repo.addChange("Ventil neu eingestellt", at = 200L)
        val first = repo.observeChanges().first().last()
        repo.deleteChange(first)
        assertEquals(listOf("Ventil neu eingestellt"), repo.observeChanges().first().map { it.text })
        Unit
    }
}
