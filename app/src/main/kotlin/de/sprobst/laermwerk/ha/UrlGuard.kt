package de.sprobst.laermwerk.ha

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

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

    internal fun isLocalHost(host: String): Boolean {
        val h = host.lowercase().trimEnd('.')
        if (h.endsWith(".local") || h.endsWith(".home.arpa")) return true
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
