package com.mijian.keepass.core.webdav

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path

/**
 * Exercises [WebDavClient] against a minimal in-process WebDAV server so the
 * PROPFIND parsing and GET download path are covered without external services.
 */
class WebDavClientTest {

    private lateinit var server: HttpServer
    private lateinit var root: Path
    private var port = 0

    @BeforeEach
    fun setUp() {
        root = Files.createTempDirectory("webdav-root")
        Files.writeString(root.resolve("test.kdbx"), "kdbx-bytes")
        Files.createDirectories(root.resolve("sub"))

        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        port = server.address.port
        server.createContext("/") { exchange -> handle(exchange) }
        server.start()
    }

    @AfterEach
    fun tearDown() {
        server.stop(0)
        root.toFile().deleteRecursively()
    }

    @Test
    fun `lists directories and kdbx files`() {
        val client = WebDavClient()
        val entries = client.list(WebDavConfig("http://127.0.0.1:$port", "", "", ""))

        assertTrue(
            entries.any { it.name == "test.kdbx" && !it.isDirectory },
            "expected the kdbx file, got ${entries.map { it.name }}"
        )
        assertTrue(
            entries.any { it.isDirectory && it.name == "sub" },
            "expected the sub directory, got ${entries.map { it.name }}"
        )
    }

    @Test
    fun `filters out non kdbx files`() {
        Files.writeString(root.resolve("notes.txt"), "hello")
        val client = WebDavClient()
        val entries = client.list(WebDavConfig("http://127.0.0.1:$port", "", "", ""))

        assertFalse(entries.any { it.name == "notes.txt" }, "non-kdbx files must be filtered")
    }

    @Test
    fun `downloads the selected database`() {
        val client = WebDavClient()
        val target = Files.createTempFile("downloaded", ".kdbx").toFile()
        try {
            client.download(
                WebDavConfig("http://127.0.0.1:$port", "test.kdbx", "", ""),
                target
            )
            assertEquals("kdbx-bytes", target.readText())
        } finally {
            target.delete()
        }
    }

    @Test
    fun `reports a missing directory as an error`() {
        val client = WebDavClient()
        var failed = false
        try {
            client.list(WebDavConfig("http://127.0.0.1:$port", "missing", "", ""))
        } catch (error: Exception) {
            failed = true
        }
        assertTrue(failed, "listing a missing directory must fail")
    }

    private fun handle(exchange: HttpExchange) {
        val path = exchange.requestURI.path
        val target = root.resolve(path.trimStart('/'))

        when (exchange.requestMethod) {
            "PROPFIND" -> {
                if (!Files.isDirectory(target)) {
                    exchange.sendResponseHeaders(404, -1)
                    exchange.close()
                    return
                }
                val items = StringBuilder()
                items.append(itemXml(path, target.fileName?.toString() ?: "/", true, 0))
                Files.list(target).use { stream ->
                    stream.sorted().forEach { child ->
                        val name = child.fileName.toString()
                        val isDirectory = Files.isDirectory(child)
                        val size = if (isDirectory) 0L else Files.size(child)
                        val base = if (path.endsWith("/")) path else "$path/"
                        val href = base + name + if (isDirectory) "/" else ""
                        items.append(itemXml(href, name, isDirectory, size))
                    }
                }
                val body = """<?xml version="1.0" encoding="utf-8"?>
<D:multistatus xmlns:D="DAV:">$items</D:multistatus>""".toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/xml; charset=utf-8")
                exchange.sendResponseHeaders(207, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }

            "GET" -> {
                if (!Files.isRegularFile(target)) {
                    exchange.sendResponseHeaders(404, -1)
                    exchange.close()
                    return
                }
                val data = Files.readAllBytes(target)
                exchange.sendResponseHeaders(200, data.size.toLong())
                exchange.responseBody.use { it.write(data) }
            }

            else -> {
                exchange.sendResponseHeaders(405, -1)
                exchange.close()
            }
        }
    }

    private fun itemXml(
        href: String,
        name: String,
        isDirectory: Boolean,
        size: Long
    ): String {
        val resourceType = if (isDirectory) "<D:collection/>" else ""
        return """<D:response>
<D:href>${escapeXml(href)}</D:href>
<D:propstat><D:prop>
<D:displayname>${escapeXml(name)}</D:displayname>
<D:resourcetype>$resourceType</D:resourcetype>
<D:getcontentlength>$size</D:getcontentlength>
</D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat>
</D:response>"""
    }

    private fun escapeXml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
}
