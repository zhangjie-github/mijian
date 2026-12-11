package com.kunzisoft.encrypt

import com.kunzisoft.encrypt.argon2.Argon2Type
import javax.crypto.Cipher

/**
 * Pluggable cryptographic backend for KDBX ciphers, random streams, and KDFs.
 *
 * Implementations register themselves via [java.util.ServiceLoader]
 * (`META-INF/services/com.kunzisoft.encrypt.CryptoProvider`) or explicitly via
 * [CryptoRegistry.register].
 */
interface CryptoProvider {
    val name: String

    fun getAES(opmode: Int, key: ByteArray, iv: ByteArray): Cipher

    fun getTwofish(
        opmode: Int,
        key: ByteArray,
        iv: ByteArray,
        forceCompatibility: Boolean = false
    ): Cipher

    fun getChacha20(opmode: Int, key: ByteArray, iv: ByteArray): Cipher

    fun getSalsa20Stream(key: ByteArray): StreamCipher

    fun getChaCha20Stream(key: ByteArray): StreamCipher

    fun transformAesKey(seed: ByteArray, key: ByteArray, rounds: ULong): ByteArray

    fun transformArgon2Key(
        type: Argon2Type,
        password: ByteArray,
        salt: ByteArray,
        parallelism: UInt,
        memoryKiB: UInt,
        iterations: UInt,
        version: Int
    ): ByteArray
}
