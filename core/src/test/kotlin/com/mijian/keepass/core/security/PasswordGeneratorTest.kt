package com.mijian.keepass.core.security

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class PasswordGeneratorTest {

    @Test
    fun `respects the requested length`() {
        listOf(8, 20, 64).forEach { length ->
            val password = PasswordGenerator.generate(
                PasswordGenerator.Options(length = length)
            )
            assertEquals(length, password.length)
        }
    }

    @Test
    fun `contains every enabled character class`() {
        repeat(50) {
            val password = PasswordGenerator.generate(
                PasswordGenerator.Options(length = 12)
            )
            assertTrue(password.any { it.isUpperCase() }, "missing upper: $password")
            assertTrue(password.any { it.isLowerCase() }, "missing lower: $password")
            assertTrue(password.any { it.isDigit() }, "missing digit: $password")
            assertTrue(
                password.any { !it.isLetterOrDigit() },
                "missing symbol: $password"
            )
        }
    }

    @Test
    fun `omits disabled classes`() {
        val password = PasswordGenerator.generate(
            PasswordGenerator.Options(
                length = 40,
                useSymbols = false,
                useDigits = false
            )
        )
        assertFalse(password.any { it.isDigit() }, "digits must be absent: $password")
        assertFalse(
            password.any { !it.isLetterOrDigit() },
            "symbols must be absent: $password"
        )
    }

    @Test
    fun `drops ambiguous characters when asked`() {
        val password = PasswordGenerator.generate(
            PasswordGenerator.Options(length = 64, avoidAmbiguous = true)
        )
        listOf('I', 'l', '1', 'O', '0', 'o').forEach { ambiguous ->
            assertFalse(
                password.contains(ambiguous),
                "found ambiguous '$ambiguous' in $password"
            )
        }
    }

    @Test
    fun `grows the length when it is shorter than the class count`() {
        val password = PasswordGenerator.generate(
            PasswordGenerator.Options(length = 2)
        )
        assertEquals(4, password.length)
    }

    @Test
    fun `rejects an empty character set`() {
        assertThrows<IllegalArgumentException> {
            PasswordGenerator.generate(
                PasswordGenerator.Options(
                    useUpper = false,
                    useLower = false,
                    useDigits = false,
                    useSymbols = false
                )
            )
        }
    }

    @Test
    fun `entropy grows with length`() {
        val short = PasswordGenerator.entropyBits(PasswordGenerator.Options(length = 8))
        val long = PasswordGenerator.entropyBits(PasswordGenerator.Options(length = 24))
        assertTrue(long > short, "24 chars must carry more entropy than 8")
    }

    @Test
    fun `pool size shrinks when a class is disabled`() {
        val all = PasswordGenerator.poolSize(PasswordGenerator.Options())
        val noSymbols = PasswordGenerator.poolSize(PasswordGenerator.Options(useSymbols = false))
        val noSymbolsNoDigits = PasswordGenerator.poolSize(
            PasswordGenerator.Options(useSymbols = false, useDigits = false)
        )
        assertTrue(noSymbols < all, "dropping symbols must shrink the pool")
        assertTrue(noSymbolsNoDigits < noSymbols, "dropping digits must shrink it further")
    }

    @Test
    fun `avoiding ambiguous characters shrinks the pool`() {
        val kept = PasswordGenerator.poolSize(
            PasswordGenerator.Options(avoidAmbiguous = false)
        )
        val stripped = PasswordGenerator.poolSize(
            PasswordGenerator.Options(avoidAmbiguous = true)
        )
        assertTrue(stripped < kept)
    }

    @Test
    fun `strength label follows entropy`() {
        assertEquals(
            "较弱",
            PasswordGenerator.strengthLabel(PasswordGenerator.Options(length = 6))
        )
        assertNotEquals(
            "较弱",
            PasswordGenerator.strengthLabel(
                PasswordGenerator.Options(length = 32, avoidAmbiguous = false)
            )
        )
    }

    @Test
    fun `progress stays within bounds`() {
        listOf(4, 8, 20, 64, 128).forEach { length ->
            val progress = PasswordGenerator.strengthProgress(
                PasswordGenerator.Options(length = length)
            )
            assertTrue(
                progress in 0.05f..1.0f,
                "progress for length $length out of range: $progress"
            )
        }
    }
}
