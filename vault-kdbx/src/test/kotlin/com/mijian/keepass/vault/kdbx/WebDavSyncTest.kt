package com.mijian.keepass.vault.kdbx

import com.kunzisoft.keepass.database.element.node.NodeIdUUID
import com.mijian.keepass.core.vault.DatabaseRef
import com.mijian.keepass.core.vault.EntryDraft
import com.mijian.keepass.core.vault.FieldDraft
import com.mijian.keepass.core.vault.UnlockCredential
import com.mijian.keepass.core.vault.VaultRepositoryImpl
import com.mijian.keepass.core.webdav.WebDavClient
import com.mijian.keepass.core.webdav.WebDavConfig
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID

/**
 * End-to-end check of the desktop flow: download from WebDAV, edit through the
 * shared repository, upload back, then download again and read the change.
 */
class WebDavSyncTest {

    @TempDir
    lateinit var tempDir: Path

    private lateinit var server: HttpServer
    private var port = 0
    private val remoteFiles = mutableMapOf<String, ByteArray>()

    @BeforeEach
    fun setUp() {
        val fixture = requireNotNull(javaClass.getResourceAsStream("/kdbx4-argon2id.kdbx"))
        remoteFiles["/test.kdbx"] = fixture.use { it.readBytes() }

        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        port = server.address.port
        server.createContext("/") { exchange -> handle(exchange) }
        server.start()
    }

    @AfterEach
    fun tearDown() {
        server.stop(0)
    }

    @Test
    fun `edited entry survives the round trip through webdav`(): Unit = runBlocking {
        val client = WebDavClient()
        val engine = KdbxVaultEngine(tempDir.resolve("cache").toFile())
        val repository = VaultRepositoryImpl(engine)
        val config = WebDavConfig("http://127.0.0.1:$port", "test.kdbx", "", "")

        val local = tempDir.resolve("test.kdbx").toFile()
        client.download(config, local)

        val ref = DatabaseRef("test.kdbx", "test", local.absolutePath)
        repository.unlock(ref, UnlockCredential("kdbxrs".toCharArray()))
        val entry = repository.snapshot().entries.first { it.title == "Basic Entry" }

        val password = entry.let { "new-password".toCharArray() }
        try {
            repository.updateEntry(
                entry.id,
                EntryDraft(
                    groupId = null,
                    title = "EDITED-BY-DESKTOP",
                    username = "desktop-user",
                    password = password,
                    url = "https://example.org",
                    notes = "written from the desktop test",
                    standardIconId = null,
                    extraFields = null
                )
            )
        } finally {
            password.fill('\u0000')
        }

        client.upload(config, local)
        repository.lock()

        val check = tempDir.resolve("check.kdbx").toFile()
        client.download(config, check)

        val reopened = KdbxVaultEngine(tempDir.resolve("cache2").toFile())
        val session = reopened.unlock(
            DatabaseRef("check.kdbx", "check", check.absolutePath),
            UnlockCredential("kdbxrs".toCharArray())
        )
        val titles = reopened.snapshot(session).entries.map { it.title }
        assertTrue(
            titles.contains("EDITED-BY-DESKTOP"),
            "uploaded file must contain the edited title, got $titles"
        )
        reopened.lock(session)
    }

    @Test
    fun `updating with null extra fields keeps custom fields`(): Unit = runBlocking {
        val engine = KdbxVaultEngine(tempDir.resolve("cache").toFile())
        val repository = VaultRepositoryImpl(engine)
        val file = tempDir.resolve("custom.kdbx").toFile()
        requireNotNull(javaClass.getResourceAsStream("/kdbx4-argon2id.kdbx")).use { input ->
            file.outputStream().use { input.copyTo(it) }
        }

        repository.unlock(
            DatabaseRef("custom.kdbx", "custom", file.absolutePath),
            UnlockCredential("kdbxrs".toCharArray())
        )

        val createPassword = "initial".toCharArray()
        val created = try {
            repository.createEntry(
                EntryDraft(
                    groupId = null,
                    title = "WITH-CUSTOM-FIELD",
                    username = "user",
                    password = createPassword,
                    url = "",
                    notes = "",
                    standardIconId = null,
                    extraFields = listOf(FieldDraft("API_KEY", "secret-value", false))
                )
            )
        } finally {
            createPassword.fill('\u0000')
        }

        val updatePassword = "changed".toCharArray()
        try {
            repository.updateEntry(
                created.id,
                EntryDraft(
                    groupId = null,
                    title = "RENAMED",
                    username = "user",
                    password = updatePassword,
                    url = "",
                    notes = "",
                    standardIconId = null,
                    // null means: leave the custom fields alone.
                    extraFields = null
                )
            )
        } finally {
            updatePassword.fill('\u0000')
        }

        val session = repository.currentSession() as KdbxVaultSession
        val databaseEntry = session.database.getEntryById(
            NodeIdUUID(UUID.fromString(created.id))
        )
        val fieldNames = databaseEntry?.getExtraFields()?.map { it.name }.orEmpty()
        assertTrue(
            fieldNames.contains("API_KEY"),
            "custom field must survive a partial update, got $fieldNames"
        )

        repository.lock()
    }

    private fun handle(exchange: HttpExchange) {
        val path = exchange.requestURI.path
        when (exchange.requestMethod) {
            "GET" -> {
                val data = remoteFiles[path]
                if (data == null) {
                    exchange.sendResponseHeaders(404, -1)
                    exchange.close()
                    return
                }
                exchange.sendResponseHeaders(200, data.size.toLong())
                exchange.responseBody.use { it.write(data) }
            }

            "PUT" -> {
                val body = exchange.requestBody.use { it.readBytes() }
                remoteFiles[path] = body
                exchange.sendResponseHeaders(201, -1)
                exchange.close()
            }

            "HEAD" -> {
                val data = remoteFiles[path]
                if (data == null) {
                    exchange.sendResponseHeaders(404, -1)
                    exchange.close()
                    return
                }
                exchange.sendResponseHeaders(200, data.size.toLong())
                exchange.close()
            }

            "PROPFIND" -> {
                val items = remoteFiles.entries.joinToString("") { (filePath, data) ->
                    """<D:response><D:href>$filePath</D:href><D:propstat><D:prop>
<D:displayname>${filePath.trimStart('/')}</D:displayname>
<D:resourcetype></D:resourcetype>
<D:getcontentlength>${data.size}</D:getcontentlength>
</D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response>"""
                }
                val body = (
                    """<?xml version="1.0" encoding="utf-8"?>""" +
                        """<D:multistatus xmlns:D="DAV:">$items</D:multistatus>"""
                    ).toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/xml; charset=utf-8")
                exchange.sendResponseHeaders(207, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }

            else -> {
                exchange.sendResponseHeaders(405, -1)
                exchange.close()
            }
        }
    }
}
