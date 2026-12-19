package de.sprobst.laermwerk.ha

import kotlinx.coroutines.runBlocking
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
class HaClientTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    // UrlGuard rejects 127.0.0.1 over http, so the client targets a fake .local host that the
    // custom DNS below resolves to the local MockWebServer.
    private fun client(token: String? = "tok", readMs: Long = 5_000) = HaClient(
        baseUrl = { "http://ha.local:${server.port}" },
        token = { token },
        httpClient = rerouting(),
        readTimeoutMs = readMs,
    )

    /** Rewrites the (guard-approved) fake .local host to the local MockWebServer. */
    private fun rerouting() = okhttp3.OkHttpClient.Builder()
        .dns(object : okhttp3.Dns {
            override fun lookup(hostname: String) = listOf(java.net.InetAddress.getByName("127.0.0.1"))
        })
        .build()

    @Test
    fun ok_parsesStateAndAttributes() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"entity_id":"sensor.x","state":"3","attributes":{"unit":"lvl"},"last_changed":"2026-12-19T10:00:00+00:00"}""",
            ),
        )
        val r = client().getState("sensor.x")
        val s = (r as HaResult.Success).state
        assertEquals("3", s.state)
        assertEquals("lvl", s.attributes["unit"]!!.jsonPrimitive.content)
        assertEquals("2026-12-19T10:00:00+00:00", s.lastChanged)
        val req = server.takeRequest()
        assertEquals("/api/states/sensor.x", req.path)
        assertEquals("Bearer tok", req.getHeader("Authorization"))
    }

    @Test
    fun unauthorized() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401))
        assertEquals(HaResult.Failure(HaError.UNAUTHORIZED), client().getState("sensor.x"))
    }

    @Test
    fun entityNotFound() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))
        assertEquals(HaResult.Failure(HaError.ENTITY_NOT_FOUND), client().getState("sensor.x"))
    }

    @Test
    fun timeout() = runBlocking {
        server.enqueue(MockResponse().setBody("{}").setSocketPolicy(SocketPolicy.NO_RESPONSE))
        assertEquals(HaResult.Failure(HaError.TIMEOUT), client(readMs = 300).getState("sensor.x"))
    }

    @Test
    fun connectionRefused() = runBlocking {
        val c = client()
        server.shutdown()
        assertEquals(HaResult.Failure(HaError.UNREACHABLE), c.getState("sensor.x"))
    }

    @Test
    fun garbageBody() = runBlocking {
        server.enqueue(MockResponse().setBody("<html>"))
        assertEquals(HaResult.Failure(HaError.UNEXPECTED_RESPONSE), client().getState("sensor.x"))
    }

    @Test
    fun noTokenAndBadUrlMakeNoRequest() = runBlocking {
        assertEquals(HaResult.Failure(HaError.NOT_CONFIGURED), client(token = null).getState("sensor.x"))
        val bad = HaClient(baseUrl = { "http://example.com" }, token = { "t" })
        assertEquals(HaResult.Failure(HaError.INVALID_URL), bad.getState("sensor.x"))
        assertTrue(server.requestCount == 0)
    }
}
