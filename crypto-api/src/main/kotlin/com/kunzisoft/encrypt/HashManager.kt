package com.kunzisoft.encrypt

import java.io.IOException
import java.security.InvalidKeyException
import java.security.Key
import java.security.MessageDigest
import java.security.NoSuchAlgorithmException
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Manager for hash, HMAC, random bytes, and KDBX inner stream cipher creation.
 */
object HashManager {

    fun generateRandom(size: Int): ByteArray {
        val random = SecureRandom()
        val bytes = ByteArray(size)
        random.nextBytes(bytes)
        return bytes
    }

    fun getSha256(): MessageDigest {
        return try {
            MessageDigest.getInstance("SHA-256")
        } catch (e: NoSuchAlgorithmException) {
            throw IOException("SHA-256 not implemented here.", e)
        }
    }

    fun sha256(vararg data: ByteArray?): ByteArray {
        val hash: MessageDigest = getSha256()
        for (byteArray in data) {
            if (byteArray != null) hash.update(byteArray)
        }
        return hash.digest()
    }

    fun getHmacSha256(key: ByteArray): Mac =
        getHmacSha256(SecretKeySpec(key, "HmacSHA256"))

    fun getHmacSha256(key: Key): Mac {
        val hmac: Mac = try {
            Mac.getInstance("HmacSHA256")
        } catch (e: NoSuchAlgorithmException) {
            throw IOException("HmacSHA256 not implemented here.", e)
        }
        try {
            hmac.init(key)
        } catch (e: InvalidKeyException) {
            throw IOException("Invalid Hmac Key", e)
        }
        return hmac
    }

    fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray =
        getHmacSha256(key).doFinal(data)

    fun getSha512(): MessageDigest {
        return try {
            MessageDigest.getInstance("SHA-512")
        } catch (e: NoSuchAlgorithmException) {
            throw IOException("SHA-512 not implemented here.", e)
        }
    }

    fun sha512(vararg data: ByteArray?): ByteArray {
        val hash: MessageDigest = getSha512()
        for (byteArray in data) {
            if (byteArray != null) hash.update(byteArray)
        }
        return hash.digest()
    }

    fun getSalsa20(key: ByteArray): StreamCipher =
        CryptoRegistry.provider.getSalsa20Stream(key)

    fun getChaCha20(key: ByteArray): StreamCipher =
        CryptoRegistry.provider.getChaCha20Stream(key)
}
