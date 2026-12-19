package de.sprobst.laermwerk.ha

import org.junit.Assert.assertEquals
import org.junit.Test

class UrlGuardTest {
    private val table = mapOf(
        "http://192.168.1.5" to true,
        "http://192.168.1.5:8123" to true,
        "http://10.1.2.3" to true,
        "http://172.16.0.1" to true,
        "http://172.31.255.1" to true,
        "http://172.32.0.1" to false,
        "http://172.15.0.1" to false,
        "http://169.254.1.1" to true,
        "http://192.169.1.1" to false,
        "http://8.8.8.8" to false,
        "http://ha.local" to true,
        "http://ha.local:8123" to true,
        "http://homeassistant.home.arpa" to true,
        "http://example.com" to false,
        "http://evil.local.example.com" to false,
        "https://example.com" to true,
        "https://8.8.8.8" to true,
        "ftp://192.168.1.5" to false,
        "not a url" to false,
        "" to false,
    )

    @Test
    fun table() {
        for ((url, expected) in table) {
            assertEquals("url=$url", expected, UrlGuard.isAllowed(url))
        }
    }

    @Test
    fun distinguishesRejections() {
        assertEquals(UrlGuard.Result.CleartextNotAllowed, UrlGuard.check("http://example.com"))
        assertEquals(UrlGuard.Result.Malformed, UrlGuard.check("nonsense"))
    }
}
