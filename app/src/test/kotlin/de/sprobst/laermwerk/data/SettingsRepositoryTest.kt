package de.sprobst.laermwerk.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SettingsRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun newRepository(): SettingsRepository {
        val store: DataStore<Preferences> = PreferenceDataStoreFactory.create(
            produceFile = { tmp.newFile("settings-${System.nanoTime()}.preferences_pb") },
        )
        return SettingsRepository(store)
    }

    @Test fun emptyStoreYieldsDefaults() = runBlocking {
        assertEquals(AppSettings(), newRepository().observe().first())
    }

    @Test fun saveAndReadBackAllFields() = runBlocking {
        val repo = newRepository()
        val saved = AppSettings(
            haBaseUrl = "https://ha.example.org",
            levelEntityId = "sensor.laermwerk_stufe",
            relVentEntityId = "sensor.lueftung_rel",
            bypassEntityId = "binary_sensor.bypass",
            indoorTempEntityId = "sensor.innen_temp",
            outdoorTempEntityId = null,
            levelStates = mapOf(NoiseLevel.OFF to "off", NoiseLevel.PARTY to "party"),
            measurementDurationS = 300,
            countdownS = 30,
            webhookEnabled = true,
        )
        repo.save(saved)
        assertEquals(saved, repo.observe().first())
    }

    @Test fun clearingAFieldRemovesIt() = runBlocking {
        val repo = newRepository()
        repo.save(AppSettings(levelEntityId = "sensor.a", levelStates = mapOf(NoiseLevel.NORMAL to "normal")))
        repo.save(AppSettings())
        val loaded = repo.observe().first()
        assertNull(loaded.levelEntityId)
        assertEquals(emptyMap<NoiseLevel, String>(), loaded.levelStates)
    }
}
