package de.sprobst.laermwerk.ha

import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.InetAddress
import java.net.UnknownHostException

/**
 * Decides whether a Home Assistant base URL may be used.
 * `https://` is always allowed; plain `http://` only for private/local hosts (plan 2.7).
 */
object UrlGuard {

    sealed interface Result {
        data class Ok(val url: HttpUrl) : Result
        data object Malformed : Result
        data object CleartextNotAllowed : Result
    }

    fun check(raw: String): Result {
        val url = raw.trim().toHttpUrlOrNull() ?: return Result.Malformed
        return when {
            url.isHttps -> Result.Ok(url)
            isLocalHost(url.host) -> Result.Ok(url)
            else -> Result.CleartextNotAllowed
        }
    }

    fun isAllowed(raw: String): Boolean = check(raw) is Result.Ok

    /**
     * DNS-rebinding defence: a `*.local` / `*.home.arpa` name is only trusted for cleartext because it is
     * assumed to be in the LAN, so it must really resolve to private addresses only. Other names
     * (public https hosts) and IP literals are not restricted.
     */
    fun guardedDns(delegate: Dns = Dns.SYSTEM): Dns = Dns { hostname ->
        val addresses = delegate.lookup(hostname)
        if (isLocalName(hostname) && addresses.any { !isPrivateAddress(it) }) {
            throw UnknownHostException("$hostname resolves to a non-private address")
        }
        addresses
    }

    internal fun isPrivateAddress(a: InetAddress): Boolean =
        a.isLoopbackAddress || a.isSiteLocalAddress || a.isLinkLocalAddress ||
            // IPv6 unique local addresses fc00::/7
            (a.address.size == 16 && (a.address[0].toInt() and 0xFE) == 0xFC)

    private fun isLocalName(host: String): Boolean {
        val h = host.lowercase().trimEnd('.')
        return h.endsWith(".local") || h.endsWith(".home.arpa")
    }

    internal fun isLocalHost(host: String): Boolean {
        val h = host.lowercase().trimEnd('.')
        if (isLocalName(h)) return true
        val octets = parseIPv4(h) ?: return false
        val a = octets[0]
        val b = octets[1]
        return a == 10 ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168) ||
            (a == 169 && b == 254)
    }

    private fun parseIPv4(h: String): IntArray? {
        val parts = h.split('.')
        if (parts.size != 4) return null
        val out = IntArray(4)
        for (i in 0 until 4) {
            val p = parts[i]
            if (p.isEmpty() || p.length > 3 || !p.all { it in '0'..'9' }) return null
            // "010" is octal 8 for inet_aton-style resolvers: 010.1.1.1 would really be public 8.1.1.1.
            if (p.length > 1 && p[0] == '0') return null
            val v = p.toInt()
            if (v > 255) return null
            out[i] = v
        }
        return out
    }
}
