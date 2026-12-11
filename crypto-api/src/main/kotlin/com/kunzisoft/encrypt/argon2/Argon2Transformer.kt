package com.kunzisoft.encrypt.argon2

import com.kunzisoft.encrypt.CryptoRegistry

object Argon2Transformer {

    fun transformKey(
        type: Argon2Type,
        password: ByteArray?,
        salt: ByteArray?,
        parallelism: UInt,
        memory: UInt,
        iterations: UInt,
        version: Int
    ): ByteArray {
        requireNotNull(password) { "Password must not be null" }
        requireNotNull(salt) { "Salt must not be null" }
        return CryptoRegistry.provider.transformArgon2Key(
            type = type,
            password = password,
            salt = salt,
            parallelism = parallelism,
            memoryKiB = memory,
            iterations = iterations,
            version = version
        )
    }
}
