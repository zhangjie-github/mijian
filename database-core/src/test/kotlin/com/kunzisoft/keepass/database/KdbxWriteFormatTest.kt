package com.kunzisoft.keepass.database

import com.kunzisoft.keepass.database.crypto.EncryptionAlgorithm
import com.kunzisoft.keepass.database.crypto.kdf.Limits
import com.kunzisoft.keepass.database.element.Database
import com.kunzisoft.keepass.database.element.MasterCredential
import com.kunzisoft.keepass.database.element.database.CompressionAlgorithm
import com.mijian.keepass.spike.KdbxCredential
import com.mijian.keepass.spike.KdbxSpikeCodec
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties

/**
 * Regression tests for the KDBX4 block format written by the real [Database] API.
 *
 * The saved files are decrypted with the independent pure-JVM spike codec, which follows
 * the KeePass block format: every block is encrypted independently and the HMAC covers
 * the ciphertext.
 */
class KdbxWriteFormatTest {

    @TempDir
    lateinit var tempDir: Path

    private val limits = Limits(
        isMemorySufficient = { _, _ -> true },
        parallelism = Runtime.getRuntime().availableProcessors().toLong()
    )

    private data class Fixture(
        val fileName: String,
        val password: String,
        val keyFileData: ByteArray?,
        val marker: String
    )

    @Test
    fun `stale KDBX4 meta header hash is tolerated`() {
        val fixture = loadFixtures().first { it.fileName == "kdbx4-argon2id.kdbx" }
        val original = readFixture(fixture.fileName)
        val credential = KdbxCredential(fixture.password)
        val decrypted = KdbxSpikeCodec.decrypt(original, credential)

        val xml = String(decrypted.xml, StandardCharsets.UTF_8)
        val staleHash = java.util.Base64.getEncoder().encodeToString(ByteArray(32))
        val modifiedXml = if (xml.contains("<HeaderHash>")) {
            xml.replace(
                Regex("<HeaderHash>[^<]*</HeaderHash>"),
                "<HeaderHash>$staleHash</HeaderHash>"
            )
        } else {
            xml.replaceFirst("<Meta>", "<Meta><HeaderHash>$staleHash</HeaderHash>")
        }
        assertTrue(modifiedXml != xml, "unable to inject a stale HeaderHash element")

        val modified = decrypted.copy(xml = modifiedXml.toByteArray(StandardCharsets.UTF_8))
        val encoded = KdbxSpikeCodec.encrypt(modified, credential)

        // KeePass/KeePassXC use the post-header hash for KDBX4 and ignore the
        // legacy <HeaderHash> meta element, which some writers leave stale.
        val database = openDatabase(
            encoded,
            MasterCredential(fixture.password.toCharArray())
        )
        assertTrue(database.name.isNotEmpty())
        database.clearAndClose(tempDir.toFile())
    }

    @Test
    fun `all fixtures survive a real database API round trip`() {
        val fixtures = loadFixtures()
        assertEquals(9, fixtures.size)
        fixtures.forEach { fixture ->
            val originalBytes = readFixture(fixture.fileName)
            val credential = MasterCredential(
                fixture.password.toCharArray(),
                fixture.keyFileData
            )

            val database = openDatabase(originalBytes, credential)
            val originalName = database.name
            val originalRootTitle = database.rootGroup?.title
            val savedBytes = saveDatabase(database, credential, fixture.fileName)

            // Independent standard decoder must accept the file we wrote.
            val decoded = try {
                KdbxSpikeCodec.decrypt(
                    savedBytes,
                    KdbxCredential(fixture.password, fixture.keyFileData)
                )
            } finally {
                credential.clear()
            }
            val xml = String(decoded.xml, StandardCharsets.UTF_8)
            assertTrue(
                xml.contains(fixture.marker),
                "${fixture.fileName}: saved XML does not contain '${fixture.marker}'"
            )

            val reopened = openDatabase(
                savedBytes,
                MasterCredential(
                    fixture.password.toCharArray(),
                    fixture.keyFileData
                )
            )
            assertEquals(originalName, reopened.name, fixture.fileName)
            assertEquals(originalRootTitle, reopened.rootGroup?.title, fixture.fileName)
            reopened.clearAndClose(tempDir.toFile())
            database.clearAndClose(tempDir.toFile())
        }
    }

    @Test
    fun `large uncompressed databases round trip for every cipher`() {
        EncryptionAlgorithm.values().forEach { algorithm ->
            val password = "multi-block-${algorithm.name}"
            val description = "A".repeat(1_500_000)
            val credential = MasterCredential(password.toCharArray())
            val database = Database().apply {
                createData("multi-block", "root", null)
                compressionAlgorithm = CompressionAlgorithm.NONE
                encryptionAlgorithm = algorithm
                this.description = description
            }

            val savedBytes = saveDatabase(
                database,
                credential,
                "multi-block-${algorithm.name}.kdbx"
            )
            credential.clear()
            database.clearAndClose(tempDir.toFile())

            // The reference decoder must see the complete payload across all blocks.
            val decoded = KdbxSpikeCodec.decrypt(
                savedBytes,
                KdbxCredential(password)
            )
            assertTrue(
                decoded.xml.size > 1_000_000,
                "${algorithm.name}: expected a multi-block payload"
            )
            val xml = String(decoded.xml, StandardCharsets.UTF_8)
            assertTrue(
                xml.contains(description),
                "${algorithm.name}: payload content is truncated"
            )

            // The real Database reader must also read the complete multi-block file.
            val reopened = openDatabase(
                savedBytes,
                MasterCredential(password.toCharArray())
            )
            assertEquals(description, reopened.description, algorithm.name)
            reopened.clearAndClose(tempDir.toFile())
        }
    }

    private fun openDatabase(
        bytes: ByteArray,
        credential: MasterCredential
    ): Database {
        return Database().apply {
            loadData(
                databaseStream = ByteArrayInputStream(bytes),
                masterCredential = credential,
                challengeResponseRetriever = { _, _ -> ByteArray(0) },
                readOnly = false,
                allowUserVerification = false,
                cacheDirectory = tempDir.toFile(),
                limits = limits,
                fixDuplicateUUID = true,
                progressTaskUpdater = null
            )
        }
    }

    private fun saveDatabase(
        database: Database,
        credential: MasterCredential,
        fileName: String
    ): ByteArray {
        val cacheFile = tempDir.resolve("cache-$fileName").toFile()
        val outputFile = tempDir.resolve("saved-$fileName").toFile()
        database.saveData(
            cacheFile = cacheFile,
            databaseOutputStream = { outputFile.outputStream() },
            masterCredential = credential,
            challengeResponseRetriever = { _, _ -> ByteArray(0) },
            limits = limits
        )
        return Files.readAllBytes(outputFile.toPath())
    }

    private fun loadFixtures(): List<Fixture> {
        val properties = Properties()
        val manifest = requireNotNull(
            javaClass.getResourceAsStream("/manifest.properties")
        ) { "manifest.properties not found" }
        manifest.use { properties.load(it) }

        return properties.stringPropertyNames()
            .filter { it.startsWith("fixture.") && it.endsWith(".version") }
            .map { versionKey ->
                val prefix = versionKey.removeSuffix(".version")
                Fixture(
                    fileName = prefix.removePrefix("fixture.") + ".kdbx",
                    password = properties.getProperty("$prefix.password"),
                    keyFileData = properties.getProperty("$prefix.keyfile")?.hexToBytes(),
                    marker = properties.getProperty("$prefix.marker")
                )
            }
            .sortedBy { it.fileName }
    }

    private fun readFixture(fileName: String): ByteArray {
        val stream = requireNotNull(javaClass.getResourceAsStream("/$fileName")) {
            "Fixture $fileName not found"
        }
        return stream.use { it.readBytes() }
    }
}

private fun String.hexToBytes(): ByteArray {
    require(length % 2 == 0) { "Hex string must have an even length" }
    return chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
