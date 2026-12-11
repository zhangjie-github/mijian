package com.mijian.keepass.core.webdav

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Path
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.test.assertIs

class WebDavSyncServiceTest {

    @TempDir
    lateinit var tempDir: Path

    private lateinit var server: HttpServer
    private var port = 0
    private var remoteBytes: ByteArray? = null
    private var remoteEtag: String? = null
    private var remoteLastModified: Long = System.currentTimeMillis()
    private var rejectNextIfMatch = false

    @BeforeEach
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        port = server.address.port
        server.createContext("/") { exchange -> handle(exchange) }
        server.start()
    }

    @AfterEach
    fun tearDown() {
        server.stop(0)
    }

    private fun config() = WebDavConfig("http://127.0.0.1:$port", "vault.kdbx", "", "")

    private fun fakeKdbx(payload: String): ByteArray =
        byteArrayOf(0x03, 0xD9.toByte(), 0xA2.toByte(), 0x9A.toByte(), 0, 0, 0, 0, 0, 0, 0, 0) +
            payload.toByteArray(Charsets.UTF_8)

    @Test
    fun `auto sync detects conflict when both local and remote changed and saves conflict copy`() {
        val initial = fakeKdbx("v1")
        val localFile = tempDir.resolve("vault.kdbx").toFile().apply { writeBytes(initial) }
        remoteBytes = initial
        remoteEtag = "\"etag-v1\""

        val service = WebDavSyncService()
        val baseline = WebDavSyncService.createBaseline(
            localFile,
            RemoteFileInfo(exists = true, lastModified = remoteLastModified, size = initial.size.toLong(), etag = remoteEtag)
        )

        // Both sides diverge independently.
        localFile.writeBytes(fakeKdbx("local-v2"))
        remoteBytes = fakeKdbx("remote-v2")
        remoteEtag = "\"etag-v2\""

        val outcome = service.sync(
            config = config(),
            localFile = localFile,
            direction = SyncDirection.AUTO,
            baseline = baseline
        )

        val conflict = assertIs<SyncOutcome.Conflict>(outcome)
        assertNotNull(conflict.conflictCopy, "conflict must preserve the remote version locally")
        assertTrue(conflict.conflictCopy!!.exists())
        assertTrue(conflict.conflictCopy!!.readBytes().contentEquals(remoteBytes!!))
        // Neither local nor remote was overwritten.
        assertTrue(localFile.readBytes().contentEquals(fakeKdbx("local-v2")))
        assertTrue(remoteBytes!!.contentEquals(fakeKdbx("remote-v2")))
    }

    @Test
    fun `guarded upload respects HTTP 412 If-Match race and preserves both sides`() {
        val initial = fakeKdbx("v1")
        val localFile = tempDir.resolve("vault.kdbx").toFile().apply { writeBytes(initial) }
        remoteBytes = initial
        remoteEtag = "\"etag-v1\""

        val service = WebDavSyncService()
        val baseline = WebDavSyncService.createBaseline(
            localFile,
            RemoteFileInfo(exists = true, lastModified = remoteLastModified, size = initial.size.toLong(), etag = remoteEtag)
        )

        localFile.writeBytes(fakeKdbx("local-edit"))
        rejectNextIfMatch = true

        val outcome = service.sync(
            config = config(),
            localFile = localFile,
            direction = SyncDirection.UPLOAD,
            baseline = baseline
        )

        val conflict = assertIs<SyncOutcome.Conflict>(outcome)
        assertNotNull(conflict.conflictCopy)
        assertTrue(localFile.readBytes().contentEquals(fakeKdbx("local-edit")))
        assertTrue(remoteBytes!!.contentEquals(initial))
    }

    @Test
    fun `auto sync uploads when only local changed and updates baseline`() {
        val initial = fakeKdbx("v1")
        val localFile = tempDir.resolve("vault.kdbx").toFile().apply { writeBytes(initial) }
        remoteBytes = initial
        remoteEtag = "\"etag-v1\""

        val service = WebDavSyncService()
        val baseline = WebDavSyncService.createBaseline(
            localFile,
            RemoteFileInfo(exists = true, lastModified = remoteLastModified, size = initial.size.toLong(), etag = remoteEtag)
        )

        localFile.writeBytes(fakeKdbx("local-v2"))

        val outcome = service.sync(
            config = config(),
            localFile = localFile,
            direction = SyncDirection.AUTO,
            baseline = baseline
        )

        val uploaded = assertIs<SyncOutcome.Uploaded>(outcome)
        assertTrue(remoteBytes!!.contentEquals(fakeKdbx("local-v2")))
        assertEquals(remoteEtag, uploaded.baseline.etag)
        assertEquals(WebDavSyncService.sha256Hex(localFile), uploaded.baseline.localSha256)
    }

    @Test
    fun `auto sync downloads when only remote changed and invokes lock callback`() {
        val initial = fakeKdbx("v1")
        val localFile = tempDir.resolve("vault.kdbx").toFile().apply { writeBytes(initial) }
        remoteBytes = initial
        remoteEtag = "\"etag-v1\""

        val service = WebDavSyncService()
        val baseline = WebDavSyncService.createBaseline(
            localFile,
            RemoteFileInfo(exists = true, lastModified = remoteLastModified, size = initial.size.toLong(), etag = remoteEtag)
        )

        remoteBytes = fakeKdbx("remote-v2")
        remoteEtag = "\"etag-v2\""
        var locked = false

        val outcome = service.sync(
            config = config(),
            localFile = localFile,
            direction = SyncDirection.AUTO,
            baseline = baseline,
            beforeLocalReplace = { locked = true }
        )

        val downloaded = assertIs<SyncOutcome.Downloaded>(outcome)
        assertTrue(locked)
        assertTrue(localFile.readBytes().contentEquals(fakeKdbx("remote-v2")))
        assertEquals("\"etag-v2\"", downloaded.baseline.etag)
        assertTrue(File(localFile.parentFile, "${localFile.name}.bak").exists())
    }

    @Test
    fun `force upload resolves conflict in favor of local copy`() {
        val localFile = tempDir.resolve("vault.kdbx").toFile().apply { writeBytes(fakeKdbx("local-wins")) }
        remoteBytes = fakeKdbx("remote-old")
        remoteEtag = "\"etag-old\""

        val outcome = WebDavSyncService().sync(
            config = config(),
            localFile = localFile,
            direction = SyncDirection.FORCE_UPLOAD
        )

        assertIs<SyncOutcome.Uploaded>(outcome)
        assertTrue(remoteBytes!!.contentEquals(fakeKdbx("local-wins")))
    }

    private fun handle(exchange: HttpExchange) {
        val data = remoteBytes
        when (exchange.requestMethod) {
            "HEAD" -> {
                if (data == null) {
                    exchange.sendResponseHeaders(404, -1)
                } else {
                    remoteEtag?.let { exchange.responseHeaders.add("ETag", it) }
                    exchange.responseHeaders.add("Last-Modified", httpDate(remoteLastModified))
                    exchange.responseHeaders.add("Content-Length", data.size.toString())
                    exchange.sendResponseHeaders(200, -1)
                }
                exchange.close()
            }

            "GET" -> {
                if (data == null) {
                    exchange.sendResponseHeaders(404, -1)
                    exchange.close()
                    return
                }
                remoteEtag?.let { exchange.responseHeaders.add("ETag", it) }
                exchange.responseHeaders.add("Last-Modified", httpDate(remoteLastModified))
                exchange.sendResponseHeaders(200, data.size.toLong())
                exchange.responseBody.use { it.write(data) }
            }

            "PUT" -> {
                val ifMatch = exchange.requestHeaders.getFirst("If-Match")
                if (rejectNextIfMatch || (ifMatch != null && remoteEtag != null && ifMatch != remoteEtag)) {
                    rejectNextIfMatch = false
                    exchange.sendResponseHeaders(412, -1)
                    exchange.close()
                    return
                }
                val incoming = exchange.requestBody.use { it.readBytes() }
                remoteBytes = incoming
                remoteLastModified = System.currentTimeMillis()
                remoteEtag = "\"etag-${incoming.contentHashCode()}\""
                exchange.responseHeaders.add("ETag", remoteEtag!!)
                exchange.responseHeaders.add("Last-Modified", httpDate(remoteLastModified))
                exchange.sendResponseHeaders(204, -1)
                exchange.close()
            }

            else -> {
                exchange.sendResponseHeaders(405, -1)
                exchange.close()
            }
        }
    }

    private fun httpDate(millis: Long): String =
        DateTimeFormatter.RFC_1123_DATE_TIME
            .withLocale(Locale.US)
            .withZone(ZoneOffset.UTC)
            .format(Instant.ofEpochMilli(millis))
}
