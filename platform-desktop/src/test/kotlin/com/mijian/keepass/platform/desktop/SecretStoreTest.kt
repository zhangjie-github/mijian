package com.mijian.keepass.platform.desktop

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test

class SecretStoreTest {

    @Test
    fun `round trips a secret with dpapi`() {
        assumeTrue(SecretStore.isAvailable(), "DPAPI is only available on Windows")

        val encrypted = SecretStore.protect("s3cret-value")
        assertNotNull(encrypted, "protect must return ciphertext")
        assertNotEquals("s3cret-value", encrypted, "ciphertext must differ from plain text")
        assertEquals("s3cret-value", SecretStore.unprotect(encrypted))
    }

    @Test
    fun `protects the same value differently each time`() {
        assumeTrue(SecretStore.isAvailable(), "DPAPI is only available on Windows")

        val first = SecretStore.protect("same-value")
        val second = SecretStore.protect("same-value")
        assertNotNull(first)
        assertNotNull(second)
        // DPAPI uses a random salt, so ciphertexts should not be identical.
        assertNotEquals(first, second)
    }

    @Test
    fun `returns null for empty or missing input`() {
        assertNull(SecretStore.protect(""))
        assertNull(SecretStore.unprotect(null))
        assertNull(SecretStore.unprotect(""))
    }

    @Test
    fun `returns null for corrupted ciphertext`() {
        assumeTrue(SecretStore.isAvailable(), "DPAPI is only available on Windows")
        assertNull(SecretStore.unprotect("not-base64-@@@"))
    }
}
