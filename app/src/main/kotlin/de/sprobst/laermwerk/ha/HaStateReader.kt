package de.sprobst.laermwerk.ha

import de.sprobst.laermwerk.data.AppSettings
import de.sprobst.laermwerk.data.HaStatus
import de.sprobst.laermwerk.data.SecretStore
import de.sprobst.laermwerk.service.HaSnapshot
import de.sprobst.laermwerk.service.HaStateSource
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.time.Instant

/**
 * Reads the configured level / relative ventilation / bypass entities (plan 2.7). Never throws for
 * network problems; a failure is reported through [HaSnapshot.status] so the measurement continues
 * with the HA_UNKNOWN flag. Values that could be read are kept even if another entity failed.
 */
class HaStateReader(
    private val settings: suspend () -> AppSettings,
    private val fetch: suspend (AppSettings, String) -> HaResult,
    /** False when ACCESS_LOCAL_NETWORK was denied (API 37+): HA counts as disabled. */
    private val localNetworkAllowed: () -> Boolean = { true },
) : HaStateSource {

    constructor(
        settings: suspend () -> AppSettings,
        secrets: SecretStore,
        localNetworkAllowed: () -> Boolean = { true },
    ) : this(
        settings,
        { s, entity -> HaClient({ s.haBaseUrl }, secrets).getState(entity) },
        localNetworkAllowed,
    )

    override suspend fun read(): HaSnapshot {
        val s = settings()
        val level = s.levelEntityId
        val relVent = s.relVentEntityId
        val bypass = s.bypassEntityId
        if (s.haBaseUrl.isNullOrBlank() || (level == null && relVent == null && bypass == null)) {
            return HaSnapshot.DISABLED
        }
        if (!localNetworkAllowed()) return HaSnapshot.DISABLED

        val (levelRes, relVentRes, bypassRes) = coroutineScope {
            val l = level?.let { async { fetch(s, it) } }
            val r = relVent?.let { async { fetch(s, it) } }
            val b = bypass?.let { async { fetch(s, it) } }
            Triple(l?.await(), r?.await(), b?.await())
        }
        val results = listOfNotNull(levelRes, relVentRes, bypassRes)
        val failure = results.filterIsInstance<HaResult.Failure>().firstOrNull()

        val levelState = (levelRes as? HaResult.Success)?.state
        return HaSnapshot(
            status = failure?.let { statusFor(it.error) } ?: HaStatus.OK,
            level = levelState?.state?.takeUnless { isUnavailable(it) }?.let { mapLevel(s, it) },
            // toDoubleOrNull() accepts "NaN"/"Infinity"; those would break the webhook JSON.
            relVent = (relVentRes as? HaResult.Success)?.state?.state?.toDoubleOrNull()?.takeIf { it.isFinite() },
            bypass = (bypassRes as? HaResult.Success)?.state?.state?.let(::parseBool),
            levelLastChanged = levelState?.lastChanged
                ?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() },
        )
    }

    companion object {
        /** Mapped noise level name (e.g. "NORMAL") for a configured HA state string, else the raw state. */
        fun mapLevel(s: AppSettings, haState: String): String =
            s.levelStates.entries.firstOrNull { it.value.equals(haState, ignoreCase = true) }?.key?.name
                ?: haState

        fun statusFor(error: HaError): HaStatus = when (error) {
            HaError.UNAUTHORIZED -> HaStatus.UNAUTHORIZED
            HaError.TIMEOUT -> HaStatus.TIMEOUT
            HaError.UNREACHABLE -> HaStatus.UNREACHABLE
            else -> HaStatus.UNKNOWN
        }

        private fun isUnavailable(state: String) =
            state.equals("unavailable", ignoreCase = true) || state.equals("unknown", ignoreCase = true)

        private fun parseBool(state: String): Boolean? = when (state.lowercase()) {
            "on", "true", "open", "home", "active" -> true
            "off", "false", "closed", "not_home", "inactive" -> false
            else -> null
        }
    }
}

/** Result of testing one configured entity from the settings screen. */
data class HaEntityTest(val entityId: String, val result: HaResult)

/** "Verbindung testen": reads every configured entity once using the (unsaved) form settings. */
class HaConnectionTester(
    private val fetch: suspend (AppSettings, String) -> HaResult,
) {
    constructor(secrets: SecretStore) : this({ s, entity -> HaClient({ s.haBaseUrl }, secrets).getState(entity) })

    /** Empty list means nothing to test (no entity configured). */
    suspend fun test(s: AppSettings): List<HaEntityTest> {
        val ids = listOfNotNull(
            s.levelEntityId, s.relVentEntityId, s.bypassEntityId, s.indoorTempEntityId, s.outdoorTempEntityId,
        ).distinct()
        return coroutineScope {
            ids.map { id -> async { HaEntityTest(id, fetch(s, id)) } }.map { it.await() }
        }
    }
}
