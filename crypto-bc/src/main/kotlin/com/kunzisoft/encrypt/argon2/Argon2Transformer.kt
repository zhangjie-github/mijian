package com.kunzisoft.encrypt.argon2

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters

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
                .withMemoryAsKB(memory.toInt())
                .withParallelism(parallelism.toInt())
                .withSalt(salt)
                .build()
        )
        return ByteArray(32).also { generator.generateBytes(password, it) }
    }
}
