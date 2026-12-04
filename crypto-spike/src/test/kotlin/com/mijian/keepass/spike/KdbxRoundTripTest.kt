package com.mijian.keepass.spike

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class KdbxRoundTripTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `KDBX3 fixture can be decrypted saved and decrypted again`() {
        assertRoundTrip("kdbx31-aes256.kdbx")
    }

    @Test
    fun `KDBX4 fixture can be decrypted saved and decrypted again`() {
        assertRoundTrip("kdbx4-argon2id.kdbx")
    }

    @Test
    fun `all fixtures survive a pure JVM round trip`() {
        FixtureCatalog.load().forEach { fixture ->
            val original = FixtureCatalog.loadBytes(fixture.fileName)
            val decrypted = KdbxSpikeCodec.decrypt(original, fixture.credential)
            val saved = KdbxSpikeCodec.encrypt(decrypted, fixture.credential)
            val reloaded = KdbxSpikeCodec.decrypt(saved, fixture.credential)
            assertArrayEquals(decrypted.xml, reloaded.xml, fixture.fileName)
            assertArrayEquals(decrypted.innerHeader, reloaded.innerHeader, fixture.fileName)
        }
    }

    private fun assertRoundTrip(fileName: String) {
        val fixture = FixtureCatalog.load().first { it.fileName == fileName }
        val original = FixtureCatalog.loadBytes(fileName)
        val decrypted = KdbxSpikeCodec.decrypt(original, fixture.credential)
        val saved = KdbxSpikeCodec.encrypt(decrypted, fixture.credential)
        val output = tempDir.resolve(fileName)
        Files.write(output, saved)
        val reloaded = KdbxSpikeCodec.decrypt(Files.readAllBytes(output), fixture.credential)
        assertArrayEquals(decrypted.xml, reloaded.xml)
        assertArrayEquals(decrypted.innerHeader, reloaded.innerHeader)
    }
}
