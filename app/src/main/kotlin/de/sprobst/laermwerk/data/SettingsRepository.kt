package de.sprobst.laermwerk.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Non-secret app settings (plan 2.7, C4). Secrets (HA token, webhook ID) live in [SecretStore] only.
 * Invalid values are rejected at construction, so every [AppSettings] instance is valid.
 */
data class AppSettings(
    /** `http://` only for local hosts (UrlGuard, T21); `null` = HA not configured. */
    val haBaseUrl: String? = null,
    val levelEntityId: String? = null,
    val relVentEntityId: String? = null,
    val bypassEntityId: String? = null,
    val indoorTempEntityId: String? = null,
    val outdoorTempEntityId: String? = null,
    /** HA state string per noise level (Level-Mapping, plan 2.7). Missing entries are unmapped. */
    val levelStates: Map<NoiseLevel, String> = emptyMap(),
    val measurementDurationS: Int = DEFAULT_DURATION_S,
    val countdownS: Int = DEFAULT_COUNTDOWN_S,
    val webhookEnabled: Boolean = false,
) {
    init {
        require(haBaseUrl == null || haBaseUrl.startsWith("http://") || haBaseUrl.startsWith("https://")) {
            "HA URL must start with http:// or https://"
        }
        listOf(levelEntityId, relVentEntityId, bypassEntityId, indoorTempEntityId, outdoorTempEntityId).forEach {
            require(it == null || isValidEntityId(it)) { "invalid entity id: $it" }
        }
        require(levelStates.values.all { it.isNotBlank() }) { "HA state strings must not be blank" }
        require(measurementDurationS in DURATION_RANGE_S) { "duration must be in $DURATION_RANGE_S s" }
        require(countdownS in COUNTDOWN_RANGE_S) { "countdown must be in $COUNTDOWN_RANGE_S s" }
    }

    companion object {
        const val DEFAULT_DURATION_S = 120
        const val DEFAULT_COUNTDOWN_S = 10
        val DURATION_RANGE_S = 30..300
        val COUNTDOWN_RANGE_S = 5..30

        private val ENTITY_ID = Regex("^[a-z0-9_]+\\.[a-z0-9_]+$")

        fun isValidEntityId(id: String): Boolean = ENTITY_ID.matches(id)
    }
}

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val dataStore: DataStore<Preferences>) {

    constructor(context: Context) : this(context.applicationContext.settingsDataStore)

    /** Emits the current settings after every change. Invalid stored values fall back to defaults. */
    fun observe(): Flow<AppSettings> = dataStore.data.map { it.toSettings() }

    /** Writes all fields in one transaction. Throws [IllegalArgumentException] for invalid settings. */
    suspend fun save(settings: AppSettings) {
        dataStore.edit { p ->
            p.putOrRemove(KEY_HA_URL, settings.haBaseUrl)
            p.putOrRemove(KEY_ENTITY_LEVEL, settings.levelEntityId)
            p.putOrRemove(KEY_ENTITY_RELVENT, settings.relVentEntityId)
            p.putOrRemove(KEY_ENTITY_BYPASS, settings.bypassEntityId)
            p.putOrRemove(KEY_ENTITY_INDOOR_TEMP, settings.indoorTempEntityId)
            p.putOrRemove(KEY_ENTITY_OUTDOOR_TEMP, settings.outdoorTempEntityId)
            NoiseLevel.entries.forEach { level ->
                p.putOrRemove(stringPreferencesKey("level_state_${level.name}"), settings.levelStates[level])
            }
            p[KEY_DURATION] = settings.measurementDurationS
            p[KEY_COUNTDOWN] = settings.countdownS
            p[KEY_WEBHOOK_ENABLED] = settings.webhookEnabled
        }
    }

    private fun Preferences.toSettings(): AppSettings {
        fun entity(key: Preferences.Key<String>): String? =
            this[key]?.takeIf { AppSettings.isValidEntityId(it) }
        return AppSettings(
            haBaseUrl = this[KEY_HA_URL]?.takeIf { it.startsWith("http://") || it.startsWith("https://") },
            levelEntityId = entity(KEY_ENTITY_LEVEL),
            relVentEntityId = entity(KEY_ENTITY_RELVENT),
            bypassEntityId = entity(KEY_ENTITY_BYPASS),
            indoorTempEntityId = entity(KEY_ENTITY_INDOOR_TEMP),
            outdoorTempEntityId = entity(KEY_ENTITY_OUTDOOR_TEMP),
            levelStates = NoiseLevel.entries.mapNotNull { level ->
                this[stringPreferencesKey("level_state_${level.name}")]?.takeIf { it.isNotBlank() }?.let { level to it }
            }.toMap(),
            measurementDurationS = this[KEY_DURATION]?.takeIf { it in AppSettings.DURATION_RANGE_S }
                ?: AppSettings.DEFAULT_DURATION_S,
            countdownS = this[KEY_COUNTDOWN]?.takeIf { it in AppSettings.COUNTDOWN_RANGE_S }
                ?: AppSettings.DEFAULT_COUNTDOWN_S,
            webhookEnabled = this[KEY_WEBHOOK_ENABLED] ?: false,
        )
    }

    private fun <T> MutablePreferences.putOrRemove(key: Preferences.Key<T>, value: T?) {
        if (value == null) remove(key) else set(key, value)
    }

    private companion object {
        val KEY_HA_URL = stringPreferencesKey("ha_base_url")
        val KEY_ENTITY_LEVEL = stringPreferencesKey("entity_level")
        val KEY_ENTITY_RELVENT = stringPreferencesKey("entity_relvent")
        val KEY_ENTITY_BYPASS = stringPreferencesKey("entity_bypass")
        val KEY_ENTITY_INDOOR_TEMP = stringPreferencesKey("entity_indoor_temp")
        val KEY_ENTITY_OUTDOOR_TEMP = stringPreferencesKey("entity_outdoor_temp")
        val KEY_DURATION = intPreferencesKey("duration_s")
        val KEY_COUNTDOWN = intPreferencesKey("countdown_s")
        val KEY_WEBHOOK_ENABLED = booleanPreferencesKey("webhook_enabled")
    }
}
