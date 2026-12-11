package com.mijian.keepass.crypto.bc

import com.kunzisoft.encrypt.CipherFactory
import com.kunzisoft.encrypt.CryptoRegistry
import com.kunzisoft.encrypt.HashManager
import com.kunzisoft.encrypt.aes.AESTransformer
import com.kunzisoft.encrypt.argon2.Argon2Transformer
import com.kunzisoft.encrypt.argon2.Argon2Type
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import javax.crypto.Cipher

class BouncyCastleCryptoProviderTest {

    @Test
    fun `discovers BouncyCastleCryptoProvider via ServiceLoader`() {
        CryptoRegistry.clearExplicit()
        assertEquals("bouncy-castle-jvm", CryptoRegistry.provider.name)
    }

    @Test
    fun `round trips AES, Twofish, and ChaCha20 ciphers`() {
        val key = ByteArray(32) { it.toByte() }
        val iv16 = ByteArray(16) { (it + 1).toByte() }
        val iv12 = ByteArray(12) { (it + 2).toByte() }
        val plain = "mijian-keepass-crypto-round-trip".toByteArray(Charsets.UTF_8)

        val aesCt = CipherFactory.getAES(Cipher.ENCRYPT_MODE, key, iv16).doFinal(plain)
        assertArrayEquals(plain, CipherFactory.getAES(Cipher.DECRYPT_MODE, key, iv16).doFinal(aesCt))

        val twofishCt = CipherFactory.getTwofish(Cipher.ENCRYPT_MODE, key, iv16).doFinal(plain)
        assertArrayEquals(plain, CipherFactory.getTwofish(Cipher.DECRYPT_MODE, key, iv16).doFinal(twofishCt))

        val chachaCt = CipherFactory.getChacha20(Cipher.ENCRYPT_MODE, key, iv12).doFinal(plain)
        assertArrayEquals(plain, CipherFactory.getChacha20(Cipher.DECRYPT_MODE, key, iv12).doFinal(chachaCt))
    }

    @Test
    fun `round trips Salsa20 and ChaCha20 inner random streams`() {
        val key = "stream-key".toByteArray(Charsets.UTF_8)
        val plain = "protected-secret".toByteArray(Charsets.UTF_8)

        val salsaEnc = HashManager.getSalsa20(key).processBytes(plain)
        val salsaDec = HashManager.getSalsa20(key).processBytes(salsaEnc)
        assertArrayEquals(plain, salsaDec)

        val chachaEnc = HashManager.getChaCha20(key).processBytes(plain)
        val chachaDec = HashManager.getChaCha20(key).processBytes(chachaEnc)
        assertArrayEquals(plain, chachaDec)
    }

    @Test
    fun `supports AES-KDF and Argon2d and Argon2id versions 0x10 and 0x13`() {
        val seed = ByteArray(32) { 0x11 }
        val key = ByteArray(32) { 0x22 }
        val aesDerived = AESTransformer.transformKey(seed, key, 10uL)
        assertEquals(32, aesDerived.size)

        val salt = ByteArray(16) { 0x33 }
        val d13 = Argon2Transformer.transformKey(Argon2Type.ARGON2_D, key, salt, 1u, 1024u, 1u, 0x13)
        val id10 = Argon2Transformer.transformKey(Argon2Type.ARGON2_ID, key, salt, 1u, 1024u, 1u, 0x10)
        assertEquals(32, d13.size)
        assertEquals(32, id10.size)

        assertThrows(IllegalArgumentException::class.java) {
            Argon2Transformer.transformKey(Argon2Type.ARGON2_ID, key, salt, 1u, 1024u, 1u, 0x11)
        }
    }
}
