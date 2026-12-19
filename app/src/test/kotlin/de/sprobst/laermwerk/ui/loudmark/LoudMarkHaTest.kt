package de.sprobst.laermwerk.ui.loudmark

import de.sprobst.laermwerk.data.HaStatus
import de.sprobst.laermwerk.data.LaermwerkDatabase
import de.sprobst.laermwerk.data.LoudMarkRepository
import de.sprobst.laermwerk.data.PlaceRepository
import de.sprobst.laermwerk.ha.WebhookPayload
import de.sprobst.laermwerk.ha.WebhookResult
import de.sprobst.laermwerk.ha.WebhookType
import de.sprobst.laermwerk.service.HaSnapshot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import android.os.Looper
import androidx.lifecycle.viewmodel.initializer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LoudMarkHaTest {
    private lateinit var db: LaermwerkDatabase
    private lateinit var marks: LoudMarkRepository

    @Before
    fun setUp() {
        db = LaermwerkDatabase.inMemory(RuntimeEnvironment.getApplication())
        marks = LoudMarkRepository(db)
    }

    @After
    fun tearDown() = db.close()

    private fun pumpUntil(cond: () -> Boolean) {
        repeat(200) {
            shadowOf(Looper.getMainLooper()).idle()
            if (cond()) return
            Thread.sleep(25)
        }
    }

    private fun awaitMarks() = runBlocking {
        pumpUntil { runBlocking { marks.observeAll().first() }.isNotEmpty() }
        marks.observeAll().first()
    }

    @Test
    fun `mark stores HA state and pushes webhook`() {
        val pushed = mutableListOf<WebhookPayload>()
        val vm = LoudMarkViewModel(
            marks, PlaceRepository(db), now = { 1_000L },
            ha = { HaSnapshot(HaStatus.OK, level = "NORMAL", relVent = 40.0, bypass = true) },
            webhook = { pushed += it; WebhookResult.Sent },
        )
        vm.save(null, 3, "laut")
        val mark = awaitMarks().single()
        assertEquals(HaStatus.OK, mark.haStatus)
        assertEquals("NORMAL", mark.haLevel)
        assertEquals(40.0, mark.relVent!!, 0.0)
        assertEquals(true, mark.bypass)
        pumpUntil { vm.webhookResult.value != null }
        assertEquals(WebhookResult.Sent, vm.webhookResult.value)
        assertEquals(WebhookType.LOUD_MARK, pushed.single().type)
    }

    @Test
    fun `mark is stored even if the screen is left during the HA read`() {
        val store = androidx.lifecycle.ViewModelStore()
        val factory = androidx.lifecycle.viewmodel.viewModelFactory {
            initializer {
                LoudMarkViewModel(
                    marks, PlaceRepository(db), now = { 2_000L },
                    ha = {
                        // Slow HA read off the (paused) main looper.
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Thread.sleep(300) }
                        HaSnapshot(HaStatus.OK, level = "PARTY")
                    },
                )
            }
        }
        val vm = androidx.lifecycle.ViewModelProvider.create(store, factory)[LoudMarkViewModel::class]
        vm.save(null, null, null)
        store.clear() // back navigation clears the ViewModel while HA is still being read
        val mark = awaitMarks().single()
        assertEquals(2_000L, mark.at)
        assertEquals("PARTY", mark.haLevel)
    }

    @Test
    fun `unreachable HA still stores the mark and disabled webhook shows nothing`() {
        val vm = LoudMarkViewModel(
            marks, PlaceRepository(db), now = { 1_000L },
            ha = { HaSnapshot(HaStatus.TIMEOUT) },
            webhook = { WebhookResult.Disabled },
        )
        vm.save(null, null, null)
        val mark = awaitMarks().single()
        assertEquals(HaStatus.TIMEOUT, mark.haStatus)
        assertNull(mark.haLevel)
        pumpUntil { false }
        assertTrue(vm.webhookResult.value == null)
    }

    @Test
    fun `quick save stores only the time and details can be added afterwards`() {
        val vm = LoudMarkViewModel(marks, PlaceRepository(db), now = { 3_000L })
        vm.quickSave()
        val quick = awaitMarks().single()
        assertEquals(3_000L, quick.at)
        assertNull(quick.placeId)
        assertNull(quick.rating)
        assertNull(quick.note)

        vm.update(quick.id, placeId = null, rating = 4, note = "  Ventil laut  ")
        pumpUntil { runBlocking { marks.observeAll().first() }.single().rating == 4 }
        val updated = runBlocking { marks.observeAll().first() }.single()
        assertEquals(quick.id, updated.id)
        assertEquals(3_000L, updated.at) // timestamp is kept
        assertEquals(4, updated.rating)
        assertEquals("Ventil laut", updated.note)
        assertEquals(quick.haStatus, updated.haStatus)
    }
}
