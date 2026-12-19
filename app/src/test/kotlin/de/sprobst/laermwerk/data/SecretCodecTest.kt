package de.sprobst.laermwerk.data

import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Fake cipher: XOR with a fixed pad, random 12-byte IV, 1-byte "tag" checked on decrypt. */
private class FakeCipher : SecretCipher {
    private val rnd = SecureRandom()
    override fun encrypt(plain: ByteArray): Pair<ByteArray, ByteArray> {
        val iv = ByteArray(SecretCodec.IV_BYTES).also { rnd.nextBytes(it) }
        return iv to (plain.map { (it.toInt() xor 0x5A).toByte() } + 0x7F.toByte()).toByteArray()
    }

    override fun decrypt(iv: ByteArray, ciphertext: ByteArray): ByteArray {
        if (iv.size != SecretCodec.IV_BYTES || ciphertext.isEmpty() || ciphertext.last() != 0x7F.toByte()) {
            throw GeneralSecurityException("bad tag")
        }
        return ciphertext.copyOfRange(0, ciphertext.size - 1).map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
    }
}

class SecretCodecTest {
    private val cipher = FakeCipher()

    @Test fun roundtrip() {
        val enc = SecretCodec.encode(cipher, "tökén-123")
        assertEquals("tökén-123", SecretCodec.decode(cipher, enc))
    }

    @Test fun ivIsPrefixAndDiffersPerWrite() {
        val a = Base64.getDecoder().decode(SecretCodec.encode(cipher, "x"))
        val b = Base64.getDecoder().decode(SecretCodec.encode(cipher, "x"))
        assertNotEquals(a.copyOfRange(0, 12).toList(), b.copyOfRange(0, 12).toList())
        assertEquals(12 + 2, a.size)
        assertArrayEquals(byteArrayOf((('x'.code) xor 0x5A).toByte(), 0x7F), a.copyOfRange(12, a.size))
    }

    @Test fun malformedInputReturnsNull() {
        assertNull(SecretCodec.decode(cipher, "!!!not base64!!!"))
        assertNull(SecretCodec.decode(cipher, ""))
        assertNull(SecretCodec.decode(cipher, Base64.getEncoder().encodeToString(ByteArray(12))))
        val raw = Base64.getDecoder().decode(SecretCodec.encode(cipher, "abc"))
        raw[raw.size - 1] = 0
        assertNull(SecretCodec.decode(cipher, Base64.getEncoder().encodeToString(raw)))
    }
}
