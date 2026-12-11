package com.mijian.keepass.crypto.bc

import com.kunzisoft.encrypt.CryptoProvider
import com.kunzisoft.encrypt.HashManager
import com.kunzisoft.encrypt.StreamCipher
import com.kunzisoft.encrypt.argon2.Argon2Type
import org.bouncycastle.crypto.engines.ChaCha7539Engine
import org.bouncycastle.crypto.engines.Salsa20Engine
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.ParametersWithIV
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.io.IOException
import java.security.InvalidKeyException
import javax.crypto.Cipher
import javax.crypto.ShortBufferException
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-JVM [CryptoProvider] backed by JCA and an isolated [BouncyCastleProvider]
 * instance (never mutating the global JCA provider list).
 */
class BouncyCastleCryptoProvider : CryptoProvider {

    override val name: String = "bouncy-castle-jvm"

    override fun getAES(opmode: Int, key: ByteArray, iv: ByteArray): Cipher {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(opmode, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher
    }

    override fun getTwofish(
        opmode: Int,
        key: ByteArray,
        iv: ByteArray,
        forceCompatibility: Boolean
    ): Cipher {
        val cipher = Cipher.getInstance(
            if (forceCompatibility) "Twofish/CBC/NoPadding" else "Twofish/CBC/PKCS7Padding",
            bouncyCastle
        )
        cipher.init(opmode, SecretKeySpec(key, "Twofish"), IvParameterSpec(iv))
        return cipher
    }

    override fun getChacha20(opmode: Int, key: ByteArray, iv: ByteArray): Cipher {
        val cipher = Cipher.getInstance("Chacha7539", bouncyCastle)
        cipher.init(opmode, SecretKeySpec(key, "ChaCha7539"), IvParameterSpec(iv))
        return cipher
    }

    override fun getSalsa20Stream(key: ByteArray): StreamCipher {
        val key32 = HashManager.sha256(key)
        val engine = Salsa20Engine()
        engine.init(true, ParametersWithIV(KeyParameter(key32), SALSA20_IV))
        return BcStreamCipher(engine)
    }

    override fun getChaCha20Stream(key: ByteArray): StreamCipher {
        val hash = HashManager.sha512(key)
        val key32 = hash.copyOfRange(0, 32)
        val iv = hash.copyOfRange(32, 44)
        val engine = ChaCha7539Engine()
        engine.init(true, ParametersWithIV(KeyParameter(key32), iv))
        return BcStreamCipher(engine)
    }

    override fun transformAesKey(seed: ByteArray, key: ByteArray, rounds: ULong): ByteArray {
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

    override fun transformArgon2Key(
        type: Argon2Type,
        password: ByteArray,
        salt: ByteArray,
        parallelism: UInt,
        memoryKiB: UInt,
        iterations: UInt,
        version: Int
    ): ByteArray {
        require(version == ARGON2_VERSION_10 || version == ARGON2_VERSION_13) {
            "Unsupported Argon2 version: 0x${version.toString(16)}"
        }
        val argonType = when (type) {
            Argon2Type.ARGON2_I -> Argon2Parameters.ARGON2_i
            Argon2Type.ARGON2_D -> Argon2Parameters.ARGON2_d
            Argon2Type.ARGON2_ID -> Argon2Parameters.ARGON2_id
        }
        val generator = Argon2BytesGenerator()
        generator.init(
            Argon2Parameters.Builder(argonType)
                .withVersion(version)
                .withIterations(iterations.toInt())
                .withMemoryAsKB(memoryKiB.toInt())
                .withParallelism(parallelism.toInt())
                .withSalt(salt)
                .build()
        )
        return ByteArray(32).also { generator.generateBytes(password, it) }
    }

    private class BcStreamCipher(
        private val engine: org.bouncycastle.crypto.StreamCipher
    ) : StreamCipher {
        override fun processBytes(data: ByteArray): ByteArray {
            val out = ByteArray(data.size)
            engine.processBytes(data, 0, data.size, out, 0)
            return out
        }
    }

    private companion object {
        const val ARGON2_VERSION_10 = 0x10
        const val ARGON2_VERSION_13 = 0x13

        val bouncyCastle = BouncyCastleProvider()

        val SALSA20_IV = byteArrayOf(
            0xE8.toByte(),
            0x30,
            0x09,
            0x4B,
            0x97.toByte(),
            0x20,
            0x5D,
            0x2A
        )
    }
}
