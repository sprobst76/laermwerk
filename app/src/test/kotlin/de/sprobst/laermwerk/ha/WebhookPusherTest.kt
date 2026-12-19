package de.sprobst.laermwerk.ha

import de.sprobst.laermwerk.data.AppSettings
import de.sprobst.laermwerk.data.SecretId
import de.sprobst.laermwerk.data.SecretStore
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WebhookPusherTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private class MemorySecrets(private val map: MutableMap<SecretId, String> = mutableMapOf()) : SecretStore {
        override suspend fun get(key: SecretId): String? = map[key]
        override suspend fun set(key: SecretId, value: String) { map[key] = value }
        override suspend fun clear(key: SecretId) { map.remove(key) }
    }

    private fun pusher(
        enabled: Boolean = true,
        webhookId: String? = "hook-id",
        baseUrl: String? = "http://ha.local:${server.port}",
        readMs: Long = 5_000,
    ): WebhookPusher {
        val secrets = MemorySecrets(listOfNotNull(webhookId?.let { SecretId.WEBHOOK_ID to it }).toMap().toMutableMap())
        val settings = AppSettings(haBaseUrl = baseUrl, webhookEnabled = enabled)
        return WebhookPusher(
            settings = { settings },
            secrets = secrets,
            httpClient = okhttp3.OkHttpClient.Builder()
                .dns(object : okhttp3.Dns {
                    override fun lookup(hostname: String) = listOf(java.net.InetAddress.getByName("127.0.0.1"))
                })
                .build(),
            readTimeoutMs = readMs,
        )
    }

    private val payload = WebhookPayload(
        type = WebhookType.MEASUREMENT,
        at = 1_766_000_000_000L,
        place = "Wohnzimmer",
        level = "PARTY",
        laeq = 52.5,
        lamax = 61.0,
        peakHz = 120.0,
        relVent = 40.0,
        calibrated = true,
        valid = false,
    )

    @Test
    fun post_sendsJsonPayloadToWebhookPath() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200))
        assertEquals(WebhookResult.Sent, pusher().push(payload))

        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/api/webhook/hook-id", req.path)
        assertTrue(req.getHeader("Content-Type")!!.startsWith("application/json"))
        assertEquals(null, req.getHeader("Authorization"))

        val body = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
        assertEquals(
            setOf("type", "at", "place", "level", "laeq", "lamax", "peak_hz", "rel_vent", "calibrated", "valid"),
            body.keys,
        )
        assertEquals("measurement", body["type"]!!.jsonPrimitive.content)
        assertEquals("1766000000000", body["at"]!!.jsonPrimitive.content)
        assertEquals("Wohnzimmer", body["place"]!!.jsonPrimitive.content)
        assertEquals("PARTY", body["level"]!!.jsonPrimitive.content)
        assertEquals("52.5", body["laeq"]!!.jsonPrimitive.content)
        assertEquals("61.0", body["lamax"]!!.jsonPrimitive.content)
        assertEquals("120.0", body["peak_hz"]!!.jsonPrimitive.content)
        assertEquals("40.0", body["rel_vent"]!!.jsonPrimitive.content)
        assertEquals("true", body["calibrated"]!!.jsonPrimitive.content)
        assertEquals("false", body["valid"]!!.jsonPrimitive.content)
    }

    @Test
    fun loudMark_sendsNullForMeasurementOnlyFields() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200))
        val mark = WebhookPayload(
            type = WebhookType.LOUD_MARK, at = 5L, place = null, level = "normal",
            laeq = null, lamax = null, peakHz = null, relVent = null, calibrated = null, valid = null,
        )
        assertEquals(WebhookResult.Sent, pusher().push(mark))
        val body = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals("loud_mark", body["type"]!!.jsonPrimitive.content)
        assertEquals(JsonNull, body["laeq"])
        assertEquals(JsonNull, body["place"])
    }

    @Test
    fun toggleOff_makesNoRequest() = runBlocking {
        assertEquals(WebhookResult.Disabled, pusher(enabled = false).push(payload))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun missingSecretOrUrl_makesNoRequest() = runBlocking {
        assertEquals(
            WebhookResult.Failed(WebhookFailure.NOT_CONFIGURED),
            pusher(webhookId = null).push(payload),
        )
        assertEquals(
            WebhookResult.Failed(WebhookFailure.NOT_CONFIGURED),
            pusher(baseUrl = null).push(payload),
        )
        assertEquals(
            WebhookResult.Failed(WebhookFailure.INVALID_URL),
            pusher(baseUrl = "http://example.com").push(payload),
        )
        assertEquals(0, server.requestCount)
    }

    @Test
    fun non2xx_isRejectedWithCode() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))
        assertEquals(
            WebhookResult.Failed(WebhookFailure.REJECTED, 404),
            pusher().push(payload),
        )
    }

    @Test
    fun timeout() = runBlocking {
        server.enqueue(MockResponse().setBody("{}").setSocketPolicy(SocketPolicy.NO_RESPONSE))
        assertEquals(
            WebhookResult.Failed(WebhookFailure.TIMEOUT),
            pusher(readMs = 300).push(payload),
        )
    }

    @Test
    fun connectionRefused_isUnreachable() = runBlocking {
        val p = pusher()
        server.shutdown()
        assertEquals(WebhookResult.Failed(WebhookFailure.UNREACHABLE), p.push(payload))
    }
}
