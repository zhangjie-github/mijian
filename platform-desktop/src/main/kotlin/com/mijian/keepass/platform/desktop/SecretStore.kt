package com.mijian.keepass.platform.desktop

import com.sun.jna.platform.win32.Crypt32Util
import java.util.Base64

/**
 * Encrypts short secrets with Windows DPAPI in the current user's scope.
 *
 * On non-Windows platforms every call returns null, so callers fall back to not
 * persisting the secret at all instead of writing it in clear.
 */
object SecretStore {

    fun isAvailable(): Boolean =
        System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)

    fun protect(plain: String): String? {
        if (plain.isEmpty() || !isAvailable()) return null
        return runCatching {
            val encrypted = Crypt32Util.cryptProtectData(plain.toByteArray(Charsets.UTF_8))
            Base64.getEncoder().encodeToString(encrypted)
        }.getOrNull()
    }

    fun unprotect(encoded: String?): String? {
        if (encoded.isNullOrEmpty() || !isAvailable()) return null
        return runCatching {
            val bytes = Base64.getDecoder().decode(encoded)
            String(Crypt32Util.cryptUnprotectData(bytes), Charsets.UTF_8)
        }.getOrNull()
    }
}
