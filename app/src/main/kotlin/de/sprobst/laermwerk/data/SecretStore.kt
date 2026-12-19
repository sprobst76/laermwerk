package de.sprobst.laermwerk.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Secrets that must never be logged or shown in clear text. */
enum class SecretId(internal val prefName: String) {
    HA_TOKEN("ha_token"),
    WEBHOOK_ID("webhook_id"),
}

interface SecretStore {
    /** Returns the secret, or null if unset, undecryptable or corrupted (never throws on bad data). */
    suspend fun get(key: SecretId): String?
    suspend fun set(key: SecretId, value: String)
    suspend fun clear(key: SecretId)
}

/** Raw AEAD primitive, abstracted so the encoding can be unit-tested without the Keystore. */
interface SecretCipher {
    /** Returns (iv, ciphertext incl. GCM tag). A fresh IV is generated for every call. */
    fun encrypt(plain: ByteArray): Pair<ByteArray, ByteArray>

    /** Throws [GeneralSecurityException] on bad tag / missing key. */
    fun decrypt(iv: ByteArray, ciphertext: ByteArray): ByteArray
}

/** Encoding: Base64(IV || ciphertext), no line breaks. */
object SecretCodec {
    const val IV_BYTES = 12

    fun encode(cipher: SecretCipher, plain: String): String {
        val (iv, ct) = cipher.encrypt(plain.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(iv + ct)
    }

    /** Returns null for any malformed or undecryptable input. */
    fun decode(cipher: SecretCipher, encoded: String): String? = try {
        val raw = Base64.getDecoder().decode(encoded)
        if (raw.size <= IV_BYTES) {
            null
        } else {
            val plain = cipher.decrypt(raw.copyOfRange(0, IV_BYTES), raw.copyOfRange(IV_BYTES, raw.size))
            String(plain, Charsets.UTF_8)
        }
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

class KeystoreCipher(private val alias: String = KEY_ALIAS) : SecretCipher {
    private fun loadOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(alias, null) as? javax.crypto.SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    override fun encrypt(plain: ByteArray): Pair<ByteArray, ByteArray> {
        val c = Cipher.getInstance(TRANSFORMATION)
        c.init(Cipher.ENCRYPT_MODE, loadOrCreateKey()) // Keystore generates a random IV
        return c.iv to c.doFinal(plain)
    }

    override fun decrypt(iv: ByteArray, ciphertext: ByteArray): ByteArray {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val key = ks.getKey(alias, null) as? javax.crypto.SecretKey
            ?: throw GeneralSecurityException("Key missing")
        val c = Cipher.getInstance(TRANSFORMATION)
        c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return c.doFinal(ciphertext)
    }

    companion object {
        const val KEY_ALIAS = "laermwerk_secrets"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

class KeystoreSecretStore(
    private val dataStore: DataStore<Preferences>,
    private val cipher: SecretCipher = KeystoreCipher(),
) : SecretStore {

    constructor(context: Context) : this(context.applicationContext.secretsDataStore)

    private fun prefKey(key: SecretId) = stringPreferencesKey(key.prefName)

    override suspend fun get(key: SecretId): String? {
        val encoded = dataStore.data.first()[prefKey(key)] ?: return null
        return SecretCodec.decode(cipher, encoded)
    }

    override suspend fun set(key: SecretId, value: String) {
        val encoded = SecretCodec.encode(cipher, value)
        dataStore.edit { it[prefKey(key)] = encoded }
    }

    override suspend fun clear(key: SecretId) {
        dataStore.edit { it.remove(prefKey(key)) }
    }
}

private val Context.secretsDataStore: DataStore<Preferences> by preferencesDataStore(name = "secrets")
