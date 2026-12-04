package com.kunzisoft.encrypt.aes

import com.kunzisoft.encrypt.HashManager
import java.io.IOException
import java.security.InvalidKeyException
import javax.crypto.Cipher
import javax.crypto.ShortBufferException
import javax.crypto.spec.SecretKeySpec

object AESTransformer {
    @Throws(IOException::class)
    fun transformKey(seed: ByteArray?, key: ByteArray?, rounds: ULong?): ByteArray {
        if (rounds == null || seed == null || key == null) {
            throw IOException("Invalid AES-KDF parameters")
        }
        return transformKeyInJVM(seed, key, rounds)
    }

    @Throws(IOException::class)
    fun transformKeyInJVM(seed: ByteArray?, key: ByteArray?, rounds: ULong?): ByteArray {
        if (seed == null || key == null || rounds == null) {
            throw IOException("Invalid AES-KDF parameters")
        }
        val cipher = try {
            Cipher.getInstance("AES/ECB/NoPadding")
        } catch (e: Exception) {
            throw IOException("Unable to get the cipher", e)
        }
        try {
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(seed, "AES"))
        } catch (e: InvalidKeyException) {
            throw IOException("Unable to init the cipher", e)
        }
        var current = key.copyOf()
        var remaining = rounds
        while (remaining-- > 0uL) {
            val next = ByteArray(key.size)
            try {
                cipher.update(current, 0, current.size, next)
            } catch (e: ShortBufferException) {
                throw IOException("Short buffer", e)
            }
            current.fill(0)
            current = next
        }
        return HashManager.sha256(current).also { current.fill(0) }
    }
}
