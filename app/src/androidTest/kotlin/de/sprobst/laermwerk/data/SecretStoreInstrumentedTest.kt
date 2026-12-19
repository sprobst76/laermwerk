package de.sprobst.laermwerk.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.Base64
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class SecretStoreInstrumentedTest {
    private lateinit var file: File
    private lateinit var ds: DataStore<Preferences>
    private lateinit var store: KeystoreSecretStore

    @Before fun setUp() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        file = File(ctx.cacheDir, "secret_test_${System.nanoTime()}.preferences_pb")
        ds = PreferenceDataStoreFactory.create { file }
        store = KeystoreSecretStore(ds, KeystoreCipher("laermwerk_secrets_test"))
    }

    @After fun tearDown() {
        file.delete()
    }

    private fun raw(id: SecretId): String? =
        runBlocking { ds.data.first()[stringPreferencesKey(id.prefName)] }

    @Test fun roundtripAndClear() = runBlocking {
        assertNull(store.get(SecretId.HA_TOKEN))
        store.set(SecretId.HA_TOKEN, "abc.def")
        assertEquals("abc.def", store.get(SecretId.HA_TOKEN))
        assertNull(store.get(SecretId.WEBHOOK_ID))
        store.clear(SecretId.HA_TOKEN)
        assertNull(store.get(SecretId.HA_TOKEN))
    }

    @Test fun twoWritesUseDifferentIvs() = runBlocking {
        store.set(SecretId.HA_TOKEN, "same")
        val a = Base64.getDecoder().decode(raw(SecretId.HA_TOKEN)).copyOfRange(0, 12)
        store.set(SecretId.HA_TOKEN, "same")
        val b = Base64.getDecoder().decode(raw(SecretId.HA_TOKEN)).copyOfRange(0, 12)
        assertNotEquals(a.toList(), b.toList())
    }

    @Test fun corruptedCiphertextYieldsNull() = runBlocking {
        store.set(SecretId.WEBHOOK_ID, "hook")
        val bytes = Base64.getDecoder().decode(raw(SecretId.WEBHOOK_ID))
        bytes[bytes.size - 1] = (bytes.last().toInt() xor 0x01).toByte()
        ds.edit { it[stringPreferencesKey(SecretId.WEBHOOK_ID.prefName)] = Base64.getEncoder().encodeToString(bytes) }
        assertNull(store.get(SecretId.WEBHOOK_ID))
        ds.edit { it[stringPreferencesKey(SecretId.WEBHOOK_ID.prefName)] = "garbage!!" }
        assertNull(store.get(SecretId.WEBHOOK_ID))
    }
}
