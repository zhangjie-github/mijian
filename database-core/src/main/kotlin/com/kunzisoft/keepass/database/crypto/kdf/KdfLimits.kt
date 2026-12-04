package com.kunzisoft.keepass.database.crypto.kdf

import java.io.Serializable

/**
 * Data model for local device resource limits and hardware resource availability.
 */
data class KdfLimits(
    val memory: ULong,
    val parallelism: Long
): Serializable