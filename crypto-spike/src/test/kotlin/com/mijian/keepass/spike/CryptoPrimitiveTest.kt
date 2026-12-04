package com.mijian.keepass.spike

import org.bouncycastle.crypto.params.Argon2Parameters
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Test
import javax.crypto.Cipher

class CryptoPrimitiveTest {
    @Test
    fun `AES CBC matches NIST SP 800-38A vector`() {
        val key = "2B7E151628AED2A6ABF7158809CF4F3C".hexBytes()
        val iv = "000102030405060708090A0B0C0D0E0F".hexBytes()
        val plaintext = (
            "6BC1BEE22E409F96E93D7E117393172A" +
                "AE2D8A571E03AC9C9EB76FAC45AF8E51"
            ).hexBytes()
        val expected = (
            "7649ABAC8119B246CEE98E9B12E9197D" +
                "5086CB9B507219EE95DB113A917678B2"
            ).hexBytes()
        val cipher = Cipher.getInstance("AES/CBC/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, javax.crypto.spec.SecretKeySpec(key, "AES"), javax.crypto.spec.IvParameterSpec(iv))
        assertArrayEquals(expected, cipher.doFinal(plaintext))
    }

    @Test
    fun `Argon2id matches reference vector`() {
        val actual = JvmCrypto.argon2(
            type = Argon2Type.ID,
            password = "password".toByteArray(Charsets.UTF_8),
            salt = "somesalt".toByteArray(Charsets.UTF_8),
            parallelism = 1,
            memoryKiB = 65536,
            iterations = 2,
            version = Argon2Parameters.ARGON2_VERSION_13
        )
        assertArrayEquals("09316115D5CF24ED5A15A31A3BA326E5CF32EDC24702987C02B6566F61913CF7".hexBytes(), actual)
    }

    @Test
    fun `Twofish and ChaCha20 round trip`() {
        val key = ByteArray(32) { it.toByte() }
        val plaintext = "Mijian multi-platform crypto spike".toByteArray(Charsets.UTF_8)
        for (algorithm in listOf(SpikeCipher.TWOFISH, SpikeCipher.CHACHA20)) {
            val iv = ByteArray(if (algorithm == SpikeCipher.CHACHA20) 12 else 16) { (it + 1).toByte() }
            val encrypted = JvmCrypto.cipher(algorithm, Cipher.ENCRYPT_MODE, key, iv).doFinal(plaintext)
            val decrypted = JvmCrypto.cipher(algorithm, Cipher.DECRYPT_MODE, key, iv).doFinal(encrypted)
            assertArrayEquals(plaintext, decrypted)
        }
    }
}
