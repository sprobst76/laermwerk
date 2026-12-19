package de.sprobst.laermwerk.ha

import de.sprobst.laermwerk.data.AppSettings
import de.sprobst.laermwerk.data.HaStatus
import de.sprobst.laermwerk.data.NoiseLevel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class HaStateReaderTest {
    private val settings = AppSettings(
        haBaseUrl = "http://ha.local:8123",
        levelEntityId = "select.stufe",
        relVentEntityId = "sensor.rel",
        bypassEntityId = "binary_sensor.bypass",
        levelStates = mapOf(NoiseLevel.NORMAL to "Normal", NoiseLevel.OFF to "Aus"),
    )

    private fun ok(state: String, changed: String? = null) =
        HaResult.Success(HaState(state, JsonObject(emptyMap()), changed))

    private fun reader(
        s: AppSettings = settings,
        allowed: Boolean = true,
        fetch: (String) -> HaResult,
    ) = HaStateReader({ s }, { _, e -> fetch(e) }, { allowed })

    @Test
    fun `reads level, ventilation, bypass and last_changed`() = runBlocking {
        val snap = reader {
            when (it) {
                "select.stufe" -> ok("normal", "2026-12-19T10:00:00+00:00")
                "sensor.rel" -> ok("42.5")
                else -> ok("on")
            }
        }.read()
        assertEquals(HaStatus.OK, snap.status)
        assertEquals("NORMAL", snap.level)
        assertEquals(42.5, snap.relVent!!, 0.0)
        assertEquals(true, snap.bypass)
        assertEquals(Instant.parse("2026-12-19T10:00:00Z").toEpochMilli(), snap.levelLastChanged)
    }

    /** NaN/Infinity would end up as invalid JSON in the webhook body and in exports. */
    @Test
    fun `non-finite ventilation values are dropped`() = runBlocking {
        for (raw in listOf("NaN", "Infinity", "-Infinity")) {
            val snap = reader { if (it == "sensor.rel") ok(raw) else ok("normal") }.read()
            assertNull("relVent for $raw", snap.relVent)
        }
    }

    @Test
    fun `unmapped state is kept raw and unavailable becomes null`() = runBlocking {
        assertEquals("Party", reader { ok("Party") }.read().level)
        assertNull(reader { ok("unavailable") }.read().level)
    }

    @Test
    fun `failures map to status and keep readable values`() = runBlocking {
        val snap = reader {
            if (it == "sensor.rel") HaResult.Failure(HaError.TIMEOUT) else ok("normal")
        }.read()
        assertEquals(HaStatus.TIMEOUT, snap.status)
        assertEquals("NORMAL", snap.level)
        assertNull(snap.relVent)
        assertEquals(HaStatus.UNAUTHORIZED, reader { HaResult.Failure(HaError.UNAUTHORIZED) }.read().status)
        assertEquals(HaStatus.UNREACHABLE, reader { HaResult.Failure(HaError.UNREACHABLE) }.read().status)
        assertEquals(HaStatus.UNKNOWN, reader { HaResult.Failure(HaError.ENTITY_NOT_FOUND) }.read().status)
    }

    @Test
    fun `disabled without url, without entities or without local network permission`() = runBlocking {
        val fail = { _: String -> error("must not be called") as HaResult }
        assertEquals(HaStatus.DISABLED, reader(AppSettings(), fetch = fail).read().status)
        assertEquals(HaStatus.DISABLED, reader(AppSettings(haBaseUrl = "http://ha.local"), fetch = fail).read().status)
        assertEquals(HaStatus.DISABLED, reader(allowed = false, fetch = fail).read().status)
    }

    @Test
    fun `connection tester reports every configured entity`() = runBlocking {
        val report = HaConnectionTester { _, e ->
            if (e == "sensor.rel") HaResult.Failure(HaError.ENTITY_NOT_FOUND) else ok("x")
        }.test(settings)
        assertEquals(3, report.size)
        assertTrue(report.single { it.entityId == "sensor.rel" }.result is HaResult.Failure)
        assertTrue(HaConnectionTester { _, _ -> ok("x") }.test(AppSettings()).isEmpty())
    }
}
