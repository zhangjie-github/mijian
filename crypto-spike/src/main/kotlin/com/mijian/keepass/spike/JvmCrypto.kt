package com.mijian.keepass.spike

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.security.MessageDigest
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

enum class SpikeCipher {
    AES,
    TWOFISH,
    CHACHA20
}

object JvmCrypto {
    private val bouncyCastle = BouncyCastleProvider()

    fun sha256(vararg values: ByteArray?): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        values.filterNotNull().forEach(digest::update)
        return digest.digest()
    }

    fun sha512(vararg values: ByteArray?): ByteArray {
        val digest = MessageDigest.getInstance("SHA-512")
        values.filterNotNull().forEach(digest::update)
        return digest.digest()
    }

    fun hmacSha256(key: ByteArray, vararg values: ByteArray): ByteArray {
        val mac = javax.crypto.Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        values.forEach(mac::update)
        return mac.doFinal()
    }

    fun aesKdf(seed: ByteArray, key: ByteArray, rounds: Long): ByteArray {
        require(seed.size == 32) { "AES-KDF seed must be 32 bytes" }
        require(key.size == 32) { "AES-KDF key must be 32 bytes" }
        require(rounds >= 0) { "AES-KDF rounds must not be negative" }
        val cipher = Cipher.getInstance("AES/ECB/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(seed, "AES"))
        var current = key.copyOf()
        var remaining = rounds
        while (remaining-- > 0) {
            val next = ByteArray(32)
            cipher.update(current, 0, current.size, next)
            current.fill(0)
            current = next
        }
        return sha256(current).also { current.fill(0) }
    }

    fun argon2(
        type: Argon2Type,
        password: ByteArray,
        salt: ByteArray,
        parallelism: Int,
        memoryKiB: Int,
        iterations: Int,
        version: Int
    ): ByteArray {
        val argonType = when (type) {
            Argon2Type.D -> Argon2Parameters.ARGON2_d
            Argon2Type.ID -> Argon2Parameters.ARGON2_id
        }
        val parameters = Argon2Parameters.Builder(argonType)
            .withVersion(version)
            .withIterations(iterations)
            .withMemoryAsKB(memoryKiB)
            .withParallelism(parallelism)
            .withSalt(salt)
            .build()
        return Argon2BytesGenerator().run {
            init(parameters)
            ByteArray(32).also { output -> generateBytes(password, output) }
        }
    }

    fun cipher(
        algorithm: SpikeCipher,
        mode: Int,
        key: ByteArray,
        iv: ByteArray,
        twofishNoPadding: Boolean = false
    ): Cipher {
        val transformation = when (algorithm) {
            SpikeCipher.AES -> "AES/CBC/PKCS5Padding"
            SpikeCipher.TWOFISH -> if (mode == Cipher.DECRYPT_MODE && twofishNoPadding) {
                "Twofish/CBC/NoPadding"
            } else {
                "Twofish/CBC/PKCS7Padding"
            }
            SpikeCipher.CHACHA20 -> "Chacha7539"
        }
        val keyAlgorithm = when (algorithm) {
            SpikeCipher.AES -> "AES"
            SpikeCipher.TWOFISH -> "Twofish"
            SpikeCipher.CHACHA20 -> "ChaCha7539"
        }
        val cipher = when (algorithm) {
            SpikeCipher.AES -> Cipher.getInstance(transformation)
            SpikeCipher.TWOFISH, SpikeCipher.CHACHA20 -> Cipher.getInstance(transformation, bouncyCastle)
        }
        cipher.init(mode, SecretKeySpec(key, keyAlgorithm), IvParameterSpec(iv))
        return cipher
    }
}

enum class Argon2Type {
    D,
    ID
}

internal fun ByteArray.hex(): String = joinToString("") { "%02X".format(Locale.ROOT, it) }

internal fun String.hexBytes(): ByteArray {
    require(length % 2 == 0) { "Hex string must have an even length" }
    return chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
