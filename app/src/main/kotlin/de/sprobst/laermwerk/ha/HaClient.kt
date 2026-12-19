package de.sprobst.laermwerk.ha

import de.sprobst.laermwerk.data.SecretId
import de.sprobst.laermwerk.data.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/** Parsed `GET /api/states/{entity}` response. */
data class HaState(
    val state: String,
    val attributes: JsonObject,
    val lastChanged: String?,
)

enum class HaError {
    /** No token stored. */
    NOT_CONFIGURED,

    /** Base URL malformed or cleartext to a non-local host. */
    INVALID_URL,

    /** HTTP 401/403. */
    UNAUTHORIZED,

    /** HTTP 404: entity id wrong. */
    ENTITY_NOT_FOUND,
    TIMEOUT,

    /** Connection refused, DNS failure, no route. */
    UNREACHABLE,

    /** Other HTTP status or unparsable body. */
    UNEXPECTED_RESPONSE,
}

sealed interface HaResult {
    data class Success(val state: HaState) : HaResult
    data class Failure(val error: HaError) : HaResult
}

/**
 * Minimal read-only Home Assistant REST client. Never throws for network/HTTP problems and never
 * logs or exposes the token. [baseUrl] and [token] are suppliers so settings changes apply at once.
 */
class HaClient(
    private val baseUrl: suspend () -> String?,
    private val token: suspend () -> String?,
    httpClient: OkHttpClient = OkHttpClient(),
    connectTimeoutMs: Long = 3_000,
    readTimeoutMs: Long = 5_000,
) {
    constructor(baseUrl: suspend () -> String?, secrets: SecretStore) :
        this(baseUrl, { secrets.get(SecretId.HA_TOKEN) })

    private val client: OkHttpClient = httpClient.newBuilder()
        .connectTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS)
        .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
        .callTimeout(connectTimeoutMs + readTimeoutMs, TimeUnit.MILLISECONDS)
        .followRedirects(false)
        .dns(UrlGuard.guardedDns(httpClient.dns))
        .build()

    suspend fun getState(entityId: String): HaResult {
        val tok = token()?.takeIf { it.isNotBlank() } ?: return HaResult.Failure(HaError.NOT_CONFIGURED)
        val raw = baseUrl()?.takeIf { it.isNotBlank() } ?: return HaResult.Failure(HaError.NOT_CONFIGURED)
        val base = when (val g = UrlGuard.check(raw)) {
            is UrlGuard.Result.Ok -> g.url
            else -> return HaResult.Failure(HaError.INVALID_URL)
        }
        val url = base.newBuilder()
            .addPathSegment("api")
            .addPathSegment("states")
            .addPathSegment(entityId)
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $tok")
            .header("Accept", "application/json")
            .get()
            .build()
        return withContext(Dispatchers.IO) {
            try {
                client.newCall(request).execute().use { resp ->
                    when (resp.code) {
                        200 -> parse(resp.body.string())
                        401, 403 -> HaResult.Failure(HaError.UNAUTHORIZED)
                        404 -> HaResult.Failure(HaError.ENTITY_NOT_FOUND)
                        else -> HaResult.Failure(HaError.UNEXPECTED_RESPONSE)
                    }
                }
            } catch (_: SocketTimeoutException) {
                HaResult.Failure(HaError.TIMEOUT)
            } catch (e: IOException) {
                // OkHttp reports callTimeout as InterruptedIOException("timeout").
                if (e is java.io.InterruptedIOException) {
                    HaResult.Failure(HaError.TIMEOUT)
                } else {
                    HaResult.Failure(HaError.UNREACHABLE)
                }
            }
        }
    }

    private fun parse(body: String): HaResult = try {
        val obj = Json.parseToJsonElement(body).jsonObject
        val state = obj["state"]?.jsonPrimitive?.contentOrNull
        if (state == null) {
            HaResult.Failure(HaError.UNEXPECTED_RESPONSE)
        } else {
            HaResult.Success(
                HaState(
                    state = state,
                    attributes = obj["attributes"] as? JsonObject ?: JsonObject(emptyMap()),
                    lastChanged = obj["last_changed"]?.jsonPrimitive?.contentOrNull,
                ),
            )
        }
    } catch (_: IllegalArgumentException) {
        HaResult.Failure(HaError.UNEXPECTED_RESPONSE)
    }
}
