package com.mijian.keepass.core.security

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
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
}
