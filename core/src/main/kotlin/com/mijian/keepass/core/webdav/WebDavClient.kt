package com.mijian.keepass.core.webdav

import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * WebDAV 连接配置。
 */
data class WebDavConfig(
    val serverUrl: String,
    val remotePath: String,
    val username: String,
    val password: String
) {
    val fullUrl: String
        get() {
            val base = serverUrl.trim().trimEnd('/')
            val path = remotePath.trim().trimStart('/')
            return if (path.isEmpty()) base else "$base/$path"
        }

    fun isValid(): Boolean =
        serverUrl.startsWith("http://") || serverUrl.startsWith("https://")
}

data class RemoteFileInfo(
    val exists: Boolean,
    val lastModified: Long?,
    val size: Long?,
    val etag: String? = null
)

data class RemoteEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val size: Long?
)

sealed interface UploadResult {
    data class Uploaded(val info: RemoteFileInfo) : UploadResult
    data class PreconditionFailed(val message: String) : UploadResult
}

/**
 * 极简 WebDAV 客户端：支持 PROPFIND 浏览目录，以及 HEAD / GET / 条件 PUT 同步文件。
 *
 * 纯 JVM 实现，Android 与桌面端共用同一份代码。
 */
class WebDavClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun list(config: WebDavConfig): List<RemoteEntry> =
        list(config.serverUrl, config.username, config.password, config.remotePath)

    fun list(
        serverUrl: String,
        username: String,
        password: String,
        path: String
    ): List<RemoteEntry> {
        val request = authorized(
            Request.Builder()
                .url(directoryUrl(serverUrl, path))
                .header("Depth", "1")
                .method("PROPFIND", PROPFIND_BODY.toRequestBody(XML_MEDIA_TYPE.toMediaType())),
            username,
            password
        ).build()

        client.newCall(request).execute().use { response ->
            when {
                response.code == 401 ->
                    throw IOException("认证失败，请检查账号或应用密码")
                response.code == 404 ->
                    throw IOException("目录不存在：${path.ifBlank { "/" }}")
                response.code == 207 || response.isSuccessful -> Unit
                else ->
                    throw IOException("无法读取目录：HTTP ${response.code}")
            }
            val body = response.body ?: throw IOException("服务器返回空目录")
            return parseList(body.byteStream(), serverUrl, path)
        }
    }

    fun info(config: WebDavConfig): RemoteFileInfo {
        val url = fileUrl(config)
        val request = authorized(Request.Builder().url(url).head(), config).build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) return RemoteFileInfo(false, null, null, null)
            if (response.code == 405 || response.code == 501) {
                return infoWithGet(config)
            }
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}")
            }
            return RemoteFileInfo(
                exists = true,
                lastModified = response.headers.getDate("Last-Modified")?.time,
                size = response.header("Content-Length")?.toLongOrNull(),
                etag = normalizeEtag(response.header("ETag"))
            )
        }
    }

    private fun infoWithGet(config: WebDavConfig): RemoteFileInfo {
        val request = authorized(
            Request.Builder()
                .url(fileUrl(config))
                .header("Range", "bytes=0-0")
                .get(),
            config
        ).build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) return RemoteFileInfo(false, null, null, null)
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            return RemoteFileInfo(
                exists = true,
                lastModified = response.headers.getDate("Last-Modified")?.time,
                size = response.header("Content-Range")?.substringAfter('/')?.toLongOrNull()
                    ?: response.header("Content-Length")?.toLongOrNull(),
                etag = normalizeEtag(response.header("ETag"))
            )
        }
    }

    fun download(config: WebDavConfig, target: File) {
        downloadWithMetadata(config, target)
    }

    fun downloadWithMetadata(config: WebDavConfig, target: File): RemoteFileInfo {
        val request = authorized(Request.Builder().url(fileUrl(config)).get(), config).build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) throw IOException("云端文件不存在")
            if (!response.isSuccessful) throw IOException("下载失败：HTTP ${response.code}")
            val body = response.body ?: throw IOException("云端返回空内容")
            target.outputStream().use { output -> body.byteStream().copyTo(output) }
            return RemoteFileInfo(
                exists = true,
                lastModified = response.headers.getDate("Last-Modified")?.time,
                size = response.header("Content-Length")?.toLongOrNull() ?: target.length(),
                etag = normalizeEtag(response.header("ETag"))
            )
        }
    }

    fun upload(config: WebDavConfig, source: File) {
        when (val result = uploadConditional(config, source, expectedEtag = null)) {
            is UploadResult.Uploaded -> Unit
            is UploadResult.PreconditionFailed -> throw IOException(result.message)
        }
    }

    /**
     * Uploads [source] to WebDAV, sending `If-Match` when [expectedEtag] is provided
     * so concurrent remote updates fail closed with HTTP 412 instead of silently
     * overwriting newer data.
     */
    fun uploadConditional(
        config: WebDavConfig,
        source: File,
        expectedEtag: String? = null
    ): UploadResult {
        val body = source.asRequestBody("application/octet-stream".toMediaType())
        val builder = authorized(Request.Builder().url(fileUrl(config)).put(body), config)
        val cleanEtag = normalizeEtag(expectedEtag)
        if (cleanEtag != null) {
            builder.header("If-Match", cleanEtag)
        }
        client.newCall(builder.build()).execute().use { response ->
            if (response.code == 412) {
                return UploadResult.PreconditionFailed("远端文件已被其他设备修改（HTTP 412）")
            }
            if (!response.isSuccessful) {
                throw IOException("上传失败：HTTP ${response.code}")
            }
            val responseEtag = normalizeEtag(response.header("ETag"))
            val responseLastMod = response.headers.getDate("Last-Modified")?.time
            val info = if (responseEtag != null || responseLastMod != null) {
                RemoteFileInfo(
                    exists = true,
                    lastModified = responseLastMod,
                    size = source.length(),
                    etag = responseEtag
                )
            } else {
                runCatching { info(config) }.getOrElse {
                    RemoteFileInfo(
                        exists = true,
                        lastModified = System.currentTimeMillis(),
                        size = source.length(),
                        etag = null
                    )
                }
            }
            return UploadResult.Uploaded(info)
        }
    }

    fun test(config: WebDavConfig): String {
        val info = info(config)
        return if (info.exists) {
            "连接成功，云端文件 ${formatSize(info.size)}"
        } else {
            "连接成功，云端尚无该文件，首次同步将上传"
        }
    }

    private fun normalizeEtag(raw: String?): String? =
        raw?.trim()?.takeIf { it.isNotEmpty() }

    private fun parseList(
        input: InputStream,
        serverUrl: String,
        currentPath: String
    ): List<RemoteEntry> {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
        }
        val parser = factory.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, null)

        val entries = mutableListOf<RemoteEntry>()
        var current: MutableEntry? = null
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name.substringAfter(':').lowercase(Locale.ROOT)) {
                        "response" -> current = MutableEntry()
                        "href" -> if (current?.href == null) {
                            current?.href = parser.nextText()
                        }
                        "collection" -> current?.isDirectory = true
                        "getcontentlength" -> current?.size = parser.nextText().toLongOrNull()
                        "displayname" -> current?.displayName = parser.nextText()
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name.substringAfter(':').equals("response", ignoreCase = true)) {
                        current?.toRemoteEntry(serverUrl, currentPath)?.let { entries += it }
                        current = null
                    }
                }
            }
            event = parser.next()
        }
        return entries.sortedWith(
            compareByDescending<RemoteEntry> { it.isDirectory }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        )
    }

    private fun MutableEntry.toRemoteEntry(
        serverUrl: String,
        currentPath: String
    ): RemoteEntry? {
        val hrefValue = href?.takeIf { it.isNotBlank() } ?: return null
        val hrefPath = decodeUriPath(hrefValue)
        val basePath = decodeUriPath(serverUrl).trimEnd('/')

        var relative = hrefPath
        if (basePath.isNotEmpty() && relative.startsWith(basePath)) {
            relative = relative.removePrefix(basePath)
        }
        relative = relative.trim('/')
        if (relative.isEmpty() || relative == currentPath.trim('/')) return null

        val name = relative.substringAfterLast('/')
        if (name.isBlank() || name.startsWith(".")) return null
        if (!isDirectory && !name.lowercase(Locale.ROOT).let { it.endsWith(".kdbx") || it.endsWith(".kdb") }) {
            return null
        }

        val resolvedName = displayName
            ?.takeIf { it.isNotBlank() }
            ?.let { percentDecodeUtf8(it) }
            ?: name

        return RemoteEntry(
            name = resolvedName,
            path = relative,
            isDirectory = isDirectory,
            size = size
        )
    }

    private fun fileUrl(config: WebDavConfig): HttpUrl {
        val base = config.serverUrl.trim().trimEnd('/').toHttpUrlOrNull()
            ?: throw IOException("WebDAV 地址格式不正确")
        val segments = config.remotePath.trim('/').split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty()) return base
        val builder = base.newBuilder()
        segments.forEach { builder.addPathSegment(it) }
        return builder.build()
    }

    private fun directoryUrl(serverUrl: String, path: String): HttpUrl {
        val base = serverUrl.trim().trimEnd('/').toHttpUrlOrNull()
            ?: throw IOException("WebDAV 地址格式不正确")
        val segments = path.trim('/').split('/').filter { it.isNotEmpty() }
        val builder = base.newBuilder()
        segments.forEach { builder.addPathSegment(it) }
        builder.addPathSegment("")
        return builder.build()
    }

    internal fun decodeUriPath(raw: String): String {
        val pathOnly = runCatching {
            URI(raw).rawPath ?: ""
        }.getOrElse {
            val withoutQuery = raw.substringBefore('?').substringBefore('#')
            val schemeIdx = withoutQuery.indexOf("://")
            if (schemeIdx >= 0) {
                val slashAfterHost = withoutQuery.indexOf('/', schemeIdx + 3)
                if (slashAfterHost >= 0) withoutQuery.substring(slashAfterHost) else ""
            } else {
                withoutQuery
            }
        }
        return percentDecodeUtf8(pathOnly)
    }

    internal fun percentDecodeUtf8(input: String): String {
        if (!input.contains('%')) return input
        val bytes = ByteArrayOutputStream(input.length)
        val result = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '%' && i + 2 < input.length) {
                val hi = Character.digit(input[i + 1], 16)
                val lo = Character.digit(input[i + 2], 16)
                if (hi >= 0 && lo >= 0) {
                    bytes.write((hi shl 4) or lo)
                    i += 3
                    continue
                }
            }
            if (bytes.size() > 0) {
                result.append(String(bytes.toByteArray(), StandardCharsets.UTF_8))
                bytes.reset()
            }
            result.append(ch)
            i++
        }
        if (bytes.size() > 0) {
            result.append(String(bytes.toByteArray(), StandardCharsets.UTF_8))
        }
        return result.toString()
    }

    private fun authorized(builder: Request.Builder, config: WebDavConfig): Request.Builder {
        return authorized(builder, config.username, config.password)
    }

    private fun authorized(
        builder: Request.Builder,
        username: String,
        password: String
    ): Request.Builder {
        if (username.isNotBlank()) {
            builder.header("Authorization", Credentials.basic(username, password))
        }
        return builder
    }

    private fun formatSize(size: Long?): String {
        if (size == null || size < 0) return "大小未知"
        return when {
            size >= 1024 * 1024 -> String.format("%.1f MB", size / 1024.0 / 1024.0)
            size >= 1024 -> String.format("%.1f KB", size / 1024.0)
            else -> "$size B"
        }
    }

    private data class MutableEntry(
        var href: String? = null,
        var displayName: String? = null,
        var isDirectory: Boolean = false,
        var size: Long? = null
    )

    private companion object {
        const val XML_MEDIA_TYPE = "application/xml; charset=utf-8"
        const val PROPFIND_BODY = """<?xml version="1.0" encoding="utf-8"?>
<d:propfind xmlns:d="DAV:">
  <d:prop>
    <d:displayname/>
    <d:resourcetype/>
    <d:getcontentlength/>
  </d:prop>
</d:propfind>"""
    }
}
