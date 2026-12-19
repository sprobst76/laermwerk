package de.sprobst.laermwerk.ha

import de.sprobst.laermwerk.data.AppSettings
import de.sprobst.laermwerk.data.LoudMark
import de.sprobst.laermwerk.data.Measurement
import de.sprobst.laermwerk.data.SecretId
import de.sprobst.laermwerk.data.SecretStore
import de.sprobst.laermwerk.data.SettingsRepository
import de.sprobst.laermwerk.dsp.analysis.Validity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

enum class WebhookType(val wire: String) {
    MEASUREMENT("measurement"),
    LOUD_MARK("loud_mark"),
}

/**
 * Body of the optional Home Assistant webhook (plan 2.7). Null fields are sent as JSON `null`.
 * `laeq`/`lamax` are dB(A) when [calibrated] is true; otherwise they are relative (dB(A) relativ, C12).
 */
data class WebhookPayload(
    val type: WebhookType,
    /** Epoch milliseconds. */
    val at: Long,
    val place: String?,
    val level: String?,
    val laeq: Double?,
    val lamax: Double?,
    val peakHz: Double?,
    val relVent: Double?,
    val calibrated: Boolean?,
    val valid: Boolean?,
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("type", type.wire)
        put("at", at)
        put("place", place)
        put("level", level)
        put("laeq", laeq)
        put("lamax", lamax)
        put("peak_hz", peakHz)
        put("rel_vent", relVent)
        put("calibrated", calibrated)
        put("valid", valid)
    }

    companion object {
        /** Stored values are dBFS; the calibration offset (C11) is added when present. */
        fun forMeasurement(m: Measurement, placeName: String?): WebhookPayload {
            val offset = m.calibrationOffsetDb ?: 0.0
            return WebhookPayload(
                type = WebhookType.MEASUREMENT,
                at = m.endedAt,
                place = placeName,
                level = m.levelChosen.name,
                laeq = m.laeqDbfs + offset,
                lamax = m.lafmaxDbfs + offset,
                peakHz = m.peakHz,
                relVent = m.relVentEnd ?: m.relVentStart,
                calibrated = m.calibrationOffsetDb != null,
                valid = !Validity.isRejected(m.flags),
            )
        }

        fun forLoudMark(mark: LoudMark, placeName: String?): WebhookPayload = WebhookPayload(
            type = WebhookType.LOUD_MARK,
            at = mark.at,
            place = placeName,
            level = mark.haLevel,
            laeq = null,
            lamax = null,
            peakHz = null,
            relVent = mark.relVent,
            calibrated = null,
            valid = null,
        )
    }
}

sealed interface WebhookResult {
    /** HTTP 2xx from Home Assistant. Delivery is only confirmed in HA's logbook (C18). */
    data object Sent : WebhookResult

    /** Toggle is off; no request was made. */
    data object Disabled : WebhookResult

    data class Failed(val reason: WebhookFailure, val httpCode: Int? = null) : WebhookResult
}

enum class WebhookFailure {
    /** Toggle on, but base URL or webhook ID missing. */
    NOT_CONFIGURED,

    /** Base URL rejected by [UrlGuard]. */
    INVALID_URL,

    /** Non-2xx response (including redirects, which are not followed). */
    REJECTED,
    TIMEOUT,
    UNREACHABLE,
}

/**
 * Best-effort POST of a [WebhookPayload] to `{base}/api/webhook/{id}` (plan 2.7, C18).
 * No retry queue. Never throws, never logs the webhook ID or the URL. Uses no auth header:
 * the webhook ID in the path is the credential.
 */
class WebhookPusher(
    private val settings: suspend () -> AppSettings,
    private val secrets: SecretStore,
    httpClient: OkHttpClient = OkHttpClient(),
    connectTimeoutMs: Long = 3_000,
    readTimeoutMs: Long = 5_000,
) {
    constructor(settings: SettingsRepository, secrets: SecretStore) :
        this({ settings.observe().first() }, secrets)

    private val client: OkHttpClient = httpClient.newBuilder()
        .connectTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS)
        .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
        .callTimeout(connectTimeoutMs + readTimeoutMs, TimeUnit.MILLISECONDS)
        .followRedirects(false)
        .dns(UrlGuard.guardedDns(httpClient.dns))
        .build()

    suspend fun push(payload: WebhookPayload): WebhookResult {
        val s = settings()
        if (!s.webhookEnabled) return WebhookResult.Disabled
        val raw = s.haBaseUrl?.takeIf { it.isNotBlank() }
            ?: return WebhookResult.Failed(WebhookFailure.NOT_CONFIGURED)
        val id = secrets.get(SecretId.WEBHOOK_ID)?.takeIf { it.isNotBlank() }
            ?: return WebhookResult.Failed(WebhookFailure.NOT_CONFIGURED)
        val base = when (val g = UrlGuard.check(raw)) {
            is UrlGuard.Result.Ok -> g.url
            else -> return WebhookResult.Failed(WebhookFailure.INVALID_URL)
        }
        val url = base.newBuilder()
            .addPathSegment("api")
            .addPathSegment("webhook")
            .addPathSegment(id)
            .build()
        val body = payload.toJson().toString().toRequestBody(JSON_MEDIA_TYPE)
        val request = Request.Builder().url(url).post(body).build()
        return withContext(Dispatchers.IO) {
            try {
                client.newCall(request).execute().use { resp ->
                    if (resp.isSuccessful) {
                        WebhookResult.Sent
                    } else {
                        WebhookResult.Failed(WebhookFailure.REJECTED, resp.code)
                    }
                }
            } catch (_: SocketTimeoutException) {
                WebhookResult.Failed(WebhookFailure.TIMEOUT)
            } catch (e: IOException) {
                // OkHttp reports callTimeout as InterruptedIOException("timeout").
                if (e is InterruptedIOException) {
                    WebhookResult.Failed(WebhookFailure.TIMEOUT)
                } else {
                    WebhookResult.Failed(WebhookFailure.UNREACHABLE)
                }
            }
        }
    }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
