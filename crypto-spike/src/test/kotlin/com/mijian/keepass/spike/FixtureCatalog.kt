package com.mijian.keepass.spike

import java.util.Properties

data class FixtureCase(
    val fileName: String,
    val version: String,
    val cipher: String,
    val kdf: String,
    val password: String,
    val keyFileHex: String?,
    val marker: String
) {
    val credential: KdbxCredential
        get() = KdbxCredential(password, keyFileHex?.let { it.hexBytes() })
}

object FixtureCatalog {
    fun load(): List<FixtureCase> {
        val properties = Properties()
        FixtureCatalog::class.java.getResourceAsStream("/manifest.properties").use { input ->
            requireNotNull(input) { "manifest.properties not found" }
            properties.load(input)
        }
        return properties.stringPropertyNames()
            .filter { it.startsWith("fixture.") && it.endsWith(".version") }
            .map { versionKey ->
                val prefix = versionKey.removeSuffix(".version")
                val fileName = prefix.removePrefix("fixture.") + ".kdbx"
                FixtureCase(
                    fileName = fileName,
                    version = properties.getProperty(versionKey),
                    cipher = properties.getProperty("$prefix.cipher"),
                    kdf = properties.getProperty("$prefix.kdf"),
                    password = properties.getProperty("$prefix.password"),
                    keyFileHex = properties.getProperty("$prefix.keyfile"),
                    marker = properties.getProperty("$prefix.marker")
                )
            }
            .sortedBy { it.fileName }
    }

    fun loadBytes(fileName: String): ByteArray {
        val stream = FixtureCatalog::class.java.getResourceAsStream("/$fileName")
        requireNotNull(stream) { "Fixture $fileName not found" }
        return stream.use { it.readBytes() }
    }
}
