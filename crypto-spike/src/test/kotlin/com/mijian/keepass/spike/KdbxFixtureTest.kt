package com.mijian.keepass.spike

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets

class KdbxFixtureTest {
    @Test
    fun `all fixtures decrypt with the pure JVM spike`() {
        val cases = FixtureCatalog.load()
        assertEquals(9, cases.size)
        for (fixture in cases) {
            val decrypted = KdbxSpikeCodec.decrypt(FixtureCatalog.loadBytes(fixture.fileName), fixture.credential)
            val xml = decrypted.xml.toString(StandardCharsets.UTF_8)
            assertEquals(fixture.version, "${decrypted.header.majorVersion}.${decrypted.header.minorVersion}")
            assertEquals(fixture.cipher, decrypted.header.cipher.displayName)
            assertTrue(xml.contains(fixture.marker), "${fixture.fileName} does not contain ${fixture.marker}")
        }
    }

    @Test
    fun `wrong password is rejected`() {
        val fixture = FixtureCatalog.load().first { it.fileName == "kdbx4-argon2id.kdbx" }
        val bytes = FixtureCatalog.loadBytes(fixture.fileName)
        val error = runCatching {
            KdbxSpikeCodec.decrypt(bytes, KdbxCredential("wrong-password"))
        }.exceptionOrNull()
        assertTrue(error != null, "Wrong password must not decrypt the fixture")
    }
}

private val SpikeCipher.displayName: String
    get() = when (this) {
        SpikeCipher.AES -> "AES"
        SpikeCipher.TWOFISH -> "Twofish"
        SpikeCipher.CHACHA20 -> "ChaCha20"
    }
