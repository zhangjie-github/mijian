package com.mijian.keepass.spike

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties

fun main(args: Array<String>) {
    require(args.size in 1..2) { "Usage: crypto-spike <fixture.kdbx> [output.kdbx]" }
    val fixtureName = args[0]
    val fixtureDir = Path.of("fixtures", "kdbx")
    val manifest = Properties().apply {
        Files.newBufferedReader(fixtureDir.resolve("manifest.properties"), StandardCharsets.UTF_8).use(::load)
    }
    val prefix = "fixture.${fixtureName.removeSuffix(".kdbx")}"
    val credential = KdbxCredential(
        password = manifest.getProperty("$prefix.password"),
        keyFileData = manifest.getProperty("$prefix.keyfile")?.let { it.hexBytes() }
    )
    val original = Files.readAllBytes(fixtureDir.resolve(fixtureName))
    val decrypted = KdbxSpikeCodec.decrypt(original, credential)
    val xml = decrypted.xml.toString(StandardCharsets.UTF_8)
    println("${decrypted.header.majorVersion}.${decrypted.header.minorVersion} ${decrypted.header.cipher} ${decrypted.header.kdfUuid?.hex()}")
    println("XML bytes: ${decrypted.xml.size}, marker: ${manifest.getProperty("$prefix.marker") in xml}")
    args.getOrNull(1)?.let { outputPath ->
        val encoded = KdbxSpikeCodec.encrypt(decrypted, credential)
        Files.write(Path.of(outputPath), encoded)
        println("Saved: $outputPath (${encoded.size} bytes)")
    }
}
