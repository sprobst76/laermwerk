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

    /** Bypass attempts: the host the request really goes to must be the one that is checked. */
    private val bypasses = mapOf(
        // userinfo: the real host is after '@'
        "http://192.168.1.5@evil.example.com" to false,
        "http://evil.example.com@192.168.1.5" to true,
        "http://user:pw@ha.local:8123" to true,
        // leading zeros can be read as octal by some resolvers (010 = 8 -> public 8.x.x.x)
        "http://010.1.1.1" to false,
        "http://192.168.001.010" to false,
        "http://0x0a.1.1.1" to false,
        "http://167772161" to false, // 10.0.0.1 as a decimal integer
        "http://10.0.0.1.nip.io" to false,
        // IPv6 (including IPv4-mapped) is not treated as local; https stays allowed
        "http://[fd00::1]" to false,
        "http://[::ffff:8.8.8.8]" to false,
        "https://[fd00::1]:8123" to true,
        // IDN / punycode: only the suffix counts, a public name stays public
        "http://xn--bcher-kva.example" to false,
        "http://bücher.local" to true,
        "http://ha.local." to true,
        "http://localhost" to false,
        "http://127.0.0.1" to false,
    )

    @Test
    fun bypassAttempts() {
        for ((url, expected) in bypasses) {
            assertEquals("url=$url", expected, UrlGuard.isAllowed(url))
        }
    }

    @Test
    fun distinguishesRejections() {
        assertEquals(UrlGuard.Result.CleartextNotAllowed, UrlGuard.check("http://example.com"))
        assertEquals(UrlGuard.Result.Malformed, UrlGuard.check("nonsense"))
    }

    private fun assertRefused(block: () -> Unit) {
        try {
            block()
        } catch (_: java.net.UnknownHostException) {
            return
        }
        org.junit.Assert.fail("expected UnknownHostException")
    }

    @Test
    fun guardedDnsRejectsLocalNameResolvingToPublicAddress() {
        fun dns(vararg ip: String) = okhttp3.Dns { _ -> ip.map { java.net.InetAddress.getByName(it) } }
        // private answers pass
        assertEquals(1, UrlGuard.guardedDns(dns("192.168.1.10")).lookup("ha.local").size)
        assertEquals(1, UrlGuard.guardedDns(dns("fd12:3456::1")).lookup("ha.home.arpa").size)
        // rebinding: a local name answering with a public address (alone or mixed) is refused
        assertRefused { UrlGuard.guardedDns(dns("8.8.8.8")).lookup("ha.local") }
        assertRefused {
            UrlGuard.guardedDns(dns("192.168.1.10", "8.8.8.8")).lookup("ha.local.")
        }
        // public https hosts are not restricted
        assertEquals(1, UrlGuard.guardedDns(dns("8.8.8.8")).lookup("example.org").size)
    }
}
