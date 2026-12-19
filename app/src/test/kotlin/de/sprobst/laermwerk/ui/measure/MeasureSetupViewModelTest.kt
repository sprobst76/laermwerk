package de.sprobst.laermwerk.ui.measure

import de.sprobst.laermwerk.data.AppSettings
import de.sprobst.laermwerk.data.HaStatus
import kotlinx.coroutines.flow.flowOf
import de.sprobst.laermwerk.data.LaermwerkDatabase
import de.sprobst.laermwerk.data.NoiseLevel
import de.sprobst.laermwerk.data.PlaceRepository
import de.sprobst.laermwerk.service.HaSnapshot
import de.sprobst.laermwerk.service.HaStateSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicReference
import android.os.Looper
import org.robolectric.Shadows.shadowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
class MeasureSetupViewModelTest {
    private lateinit var db: LaermwerkDatabase
    private lateinit var places: PlaceRepository

    @Before
    fun setUp() {
        db = LaermwerkDatabase.inMemory(RuntimeEnvironment.getApplication())
        places = PlaceRepository(db)
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
    }

    private fun vm(timeoutMs: Long = 4_000L, ha: HaStateSource) = MeasureSetupViewModel(places, ha, timeoutMs)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val latest = AtomicReference(MeasureSetupState())

    /** viewModelScope runs on the (paused) Robolectric main looper: pump it while polling. */
    private fun MeasureSetupViewModel.await(predicate: (MeasureSetupState) -> Boolean): MeasureSetupState {
        scope.launch { state.collect { latest.set(it) } }
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            latest.get().takeIf(predicate)?.let { return it }
            Thread.sleep(10)
        }
        error("timeout, last state ${latest.get()}")
    }

    private fun MeasureSetupViewModel.settled() = await { it.haLookup != HaLevelLookup.LOADING }

    @Test
    fun haLevelIsPreselected() = run {
        val model = vm { HaSnapshot(HaStatus.OK, level = "REDUCED") }
        val s = model.settled()
        assertEquals(HaLevelLookup.AVAILABLE, s.haLookup)
        assertTrue(s.useHa)
        assertEquals(NoiseLevel.REDUCED, s.level)
    }

    @Test
    fun haFailureDisablesOptionAndKeepsNormal() = run {
        val model = vm { HaSnapshot(HaStatus.UNREACHABLE) }
        val s = model.settled()
        assertEquals(HaLevelLookup.UNAVAILABLE, s.haLookup)
        assertFalse(s.useHa)
        assertEquals(NoiseLevel.NORMAL, s.level)
        model.selectHaLevel()
        assertEquals(NoiseLevel.NORMAL, model.await { it.haLookup != HaLevelLookup.LOADING }.level)
    }

    @Test
    fun haTimeoutIsNotBlocking() = run {
        val model = vm(timeoutMs = 50) { CompletableDeferred<HaSnapshot>().await() }
        assertEquals(HaLevelLookup.UNAVAILABLE, model.settled().haLookup)
    }

    @Test
    fun startIsPossibleWhileHaIsStillLoadingOrFailed() = run {
        val id = runBlocking { places.observeAll().first().first().id }
        val model = vm { HaSnapshot.DISABLED }
        model.settled()
        val request = model.buildRequest()
        assertNotNull(request)
        assertEquals(id, request!!.placeId)
        assertEquals(NoiseLevel.NORMAL, request.level)
    }

    @Test
    fun durationAndCountdownComeFromSettings() = run {
        val settings = AppSettings(measurementDurationS = 60, countdownS = 20)
        val model = MeasureSetupViewModel(places, { HaSnapshot.DISABLED }, 4_000L, flowOf(settings))
        val s = model.await { it.durationS == 60 && it.selectedPlaceId != null }
        assertEquals(20, s.countdownS)
        val request = model.buildRequest()!!
        assertEquals(60, request.durationS)
        assertEquals(20, request.countdownS)
    }

    @Test
    fun manualOverrideWinsAndHaCanBeReselected() = run {
        val model = vm { HaSnapshot(HaStatus.OK, level = "PARTY") }
        model.settled()
        model.selectLevel(NoiseLevel.OFF)
        val manual = model.await { !it.useHa }
        assertEquals(NoiseLevel.OFF, manual.level)
        assertEquals(NoiseLevel.OFF, model.buildRequest()!!.level)
        model.selectHaLevel()
        val again = model.await { it.useHa }
        assertEquals(NoiseLevel.PARTY, again.level)
        assertEquals(NoiseLevel.PARTY, model.buildRequest()!!.level)
    }
}
