package com.mijian.keepass.core.webdav

import com.mijian.keepass.core.io.AtomicFileWriter
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Last known synchronized state of a local KDBX file relative to WebDAV.
 */
data class SyncBaseline(
    val etag: String? = null,
    val remoteLastModified: Long? = null,
    val localLastModified: Long = 0L,
    val localSha256: String? = null
)

enum class SyncDirection {
    /** Compare local and remote against baseline; creates a conflict copy if both diverged. */
    AUTO,
    /** Upload local changes if remote has not diverged from baseline; otherwise creates a conflict copy. */
    UPLOAD,
    /** Unconditionally upload local file to resolve a conflict in favor of local data. */
    FORCE_UPLOAD,
    /** Download remote file and replace local copy atomically (preserving `.bak`). */
    DOWNLOAD
}

sealed interface SyncOutcome {
    data class UpToDate(
        val baseline: SyncBaseline,
        val message: String
    ) : SyncOutcome

    data class Uploaded(
        val baseline: SyncBaseline,
        val message: String
    ) : SyncOutcome

    data class Downloaded(
        val baseline: SyncBaseline,
        val message: String
    ) : SyncOutcome

    /**
     * Both sides diverged (or remote failed `If-Match`). Neither the local
     * database nor the remote database was overwritten; [conflictCopy] stores
     * the remote snapshot locally so the user can inspect or resolve safely.
     */
    data class Conflict(
        val conflictCopy: File?,
        val remoteInfo: RemoteFileInfo,
        val message: String
    ) : SyncOutcome
}

/**
 * Conflict-aware WebDAV synchronization engine shared by Android and Desktop.
 *
 * Uses `ETag` / `If-Match` when supported by the server and falls back to
 * `Last-Modified` + local SHA-256 comparison otherwise.
 */
class WebDavSyncService(
    private val client: WebDavClient = WebDavClient()
) {

    fun sync(
        config: WebDavConfig,
        localFile: File,
        direction: SyncDirection,
        baseline: SyncBaseline? = null,
        conflictDirectory: File = localFile.parentFile ?: File("."),
        beforeLocalReplace: () -> Unit = {}
    ): SyncOutcome {
        if (direction != SyncDirection.DOWNLOAD && !localFile.exists()) {
            throw IOException("本地数据库文件不存在")
        }

        return when (direction) {
            SyncDirection.FORCE_UPLOAD -> {
                val uploaded = client.uploadConditional(config, localFile, expectedEtag = null)
                val info = (uploaded as UploadResult.Uploaded).info
                SyncOutcome.Uploaded(
                    baseline = createBaseline(localFile, info),
                    message = "已上传到云端"
                )
            }

            SyncDirection.UPLOAD -> uploadWithGuard(config, localFile, baseline, conflictDirectory)

            SyncDirection.DOWNLOAD -> {
                val info = downloadAndReplace(config, localFile, beforeLocalReplace)
                SyncOutcome.Downloaded(
                    baseline = createBaseline(localFile, info),
                    message = "已从云端更新，请重新解锁"
                )
            }

            SyncDirection.AUTO -> autoSync(
                config = config,
                localFile = localFile,
                baseline = baseline,
                conflictDirectory = conflictDirectory,
                beforeLocalReplace = beforeLocalReplace
            )
        }
    }

    private fun uploadWithGuard(
        config: WebDavConfig,
        localFile: File,
        baseline: SyncBaseline?,
        conflictDirectory: File
    ): SyncOutcome {
        val remote = client.info(config)
        if (!remote.exists) {
            val uploaded = client.uploadConditional(config, localFile, expectedEtag = null)
            val info = (uploaded as UploadResult.Uploaded).info
            return SyncOutcome.Uploaded(
                baseline = createBaseline(localFile, info),
                message = "云端尚无文件，已上传本地数据库"
            )
        }

        if (baseline != null && isRemoteChanged(remote, baseline)) {
            return createConflictOutcome(
                config = config,
                localFile = localFile,
                remote = remote,
                conflictDirectory = conflictDirectory,
                reason = "远端文件已被其他设备更新"
            )
        }

        val expectedEtag = baseline?.etag ?: remote.etag
        return when (val result = client.uploadConditional(config, localFile, expectedEtag)) {
            is UploadResult.Uploaded -> SyncOutcome.Uploaded(
                baseline = createBaseline(localFile, result.info),
                message = "已上传到云端"
            )

            is UploadResult.PreconditionFailed -> {
                val latestRemote = runCatching { client.info(config) }.getOrDefault(remote)
                createConflictOutcome(
                    config = config,
                    localFile = localFile,
                    remote = latestRemote,
                    conflictDirectory = conflictDirectory,
                    reason = result.message
                )
            }
        }
    }

    private fun autoSync(
        config: WebDavConfig,
        localFile: File,
        baseline: SyncBaseline?,
        conflictDirectory: File,
        beforeLocalReplace: () -> Unit
    ): SyncOutcome {
        val remote = client.info(config)
        if (!remote.exists) {
            val uploaded = client.uploadConditional(config, localFile, expectedEtag = null)
            val info = (uploaded as UploadResult.Uploaded).info
            return SyncOutcome.Uploaded(
                baseline = createBaseline(localFile, info),
                message = "云端尚无文件，已上传本地数据库"
            )
        }

        if (baseline != null) {
            val remoteChanged = isRemoteChanged(remote, baseline)
            val localChanged = isLocalChanged(localFile, baseline)

            return when {
                remoteChanged && localChanged -> createConflictOutcome(
                    config = config,
                    localFile = localFile,
                    remote = remote,
                    conflictDirectory = conflictDirectory,
                    reason = "本地与云端均已修改"
                )

                remoteChanged -> {
                    val info = downloadAndReplace(config, localFile, beforeLocalReplace)
                    SyncOutcome.Downloaded(
                        baseline = createBaseline(localFile, info),
                        message = "已从云端更新，请重新解锁"
                    )
                }

                localChanged -> uploadWithGuard(config, localFile, baseline, conflictDirectory)

                else -> SyncOutcome.UpToDate(
                    baseline = createBaseline(localFile, remote),
                    message = "云端已是最新"
                )
            }
        }

        val remoteTime = remote.lastModified
            ?: throw IOException("服务器未返回修改时间，请手动选择上传或下载")
        val localTime = localFile.lastModified()
        return when {
            remoteTime > localTime + TIME_SKEW_MILLIS -> {
                val info = downloadAndReplace(config, localFile, beforeLocalReplace)
                SyncOutcome.Downloaded(
                    baseline = createBaseline(localFile, info),
                    message = "已从云端更新，请重新解锁"
                )
            }

            localTime > remoteTime + TIME_SKEW_MILLIS -> {
                when (val result = client.uploadConditional(config, localFile, remote.etag)) {
                    is UploadResult.Uploaded -> SyncOutcome.Uploaded(
                        baseline = createBaseline(localFile, result.info),
                        message = "已上传本地更改"
                    )

                    is UploadResult.PreconditionFailed -> {
                        val latest = runCatching { client.info(config) }.getOrDefault(remote)
                        createConflictOutcome(
                            config = config,
                            localFile = localFile,
                            remote = latest,
                            conflictDirectory = conflictDirectory,
                            reason = result.message
                        )
                    }
                }
            }

            else -> SyncOutcome.UpToDate(
                baseline = createBaseline(localFile, remote),
                message = "云端已是最新"
            )
        }
    }

    private fun downloadAndReplace(
        config: WebDavConfig,
        localFile: File,
        beforeLocalReplace: () -> Unit
    ): RemoteFileInfo {
        val parent = localFile.parentFile ?: File(".")
        parent.mkdirs()
        val temp = File(parent, "${localFile.name}.download_${System.currentTimeMillis()}")
        try {
            val info = client.downloadWithMetadata(config, temp)
            if (!isKdbxFile(temp)) {
                throw IOException("云端文件不是有效的 KDBX 数据库")
            }
            beforeLocalReplace()
            AtomicFileWriter.write(localFile.toPath()) { output ->
                temp.inputStream().use { it.copyTo(output) }
            }
            localFile.setLastModified(info.lastModified ?: System.currentTimeMillis())
            return info
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    private fun createConflictOutcome(
        config: WebDavConfig,
        localFile: File,
        remote: RemoteFileInfo,
        conflictDirectory: File,
        reason: String
    ): SyncOutcome.Conflict {
        val copy = runCatching {
            conflictDirectory.mkdirs()
            val stamp = CONFLICT_TIME_FORMAT.format(Instant.now())
            val baseName = localFile.nameWithoutExtension
            val ext = localFile.extension.ifBlank { "kdbx" }
            var target = File(conflictDirectory, "$baseName.conflict-$stamp.$ext")
            var index = 1
            while (target.exists()) {
                target = File(conflictDirectory, "$baseName.conflict-$stamp-$index.$ext")
                index++
            }
            val temp = File(conflictDirectory, ".conflict_dl_${System.currentTimeMillis()}.tmp")
            try {
                client.download(config, temp)
                if (isKdbxFile(temp)) {
                    AtomicFileWriter.write(target.toPath()) { output ->
                        temp.inputStream().use { it.copyTo(output) }
                    }
                    target
                } else {
                    null
                }
            } finally {
                if (temp.exists()) temp.delete()
            }
        }.getOrNull()

        val msg = if (copy != null) {
            "同步冲突（$reason）：未覆盖双方数据，已保存云端副本「${copy.name}」"
        } else {
            "同步冲突（$reason）：未覆盖双方数据，请手动选择上传或下载"
        }
        return SyncOutcome.Conflict(
            conflictCopy = copy,
            remoteInfo = remote,
            message = msg
        )
    }

    private fun isRemoteChanged(remote: RemoteFileInfo, baseline: SyncBaseline): Boolean {
        if (baseline.etag != null && remote.etag != null) {
            return baseline.etag != remote.etag
        }
        if (baseline.remoteLastModified != null && remote.lastModified != null) {
            return kotlin.math.abs(remote.lastModified - baseline.remoteLastModified) > TIME_SKEW_MILLIS
        }
        return false
    }

    private fun isLocalChanged(localFile: File, baseline: SyncBaseline): Boolean {
        val expectedHash = baseline.localSha256
        if (!expectedHash.isNullOrBlank()) {
            return sha256Hex(localFile) != expectedHash
        }
        if (baseline.localLastModified > 0L) {
            return localFile.lastModified() > baseline.localLastModified + TIME_SKEW_MILLIS
        }
        return false
    }

    companion object {
        private const val TIME_SKEW_MILLIS = 2_000L

        private val KDBX_SIGNATURE = byteArrayOf(
            0x03,
            0xD9.toByte(),
            0xA2.toByte(),
            0x9A.toByte()
        )

        private val CONFLICT_TIME_FORMAT: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT)
                .withZone(ZoneId.systemDefault())

        fun createBaseline(localFile: File, remoteInfo: RemoteFileInfo): SyncBaseline =
            SyncBaseline(
                etag = remoteInfo.etag,
                remoteLastModified = remoteInfo.lastModified,
                localLastModified = localFile.lastModified(),
                localSha256 = if (localFile.isFile) sha256Hex(localFile) else null
            )

        fun sha256Hex(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        fun isKdbxFile(file: File): Boolean {
            if (!file.isFile || file.length() < 12) return false
            return runCatching {
                val header = ByteArray(4)
                file.inputStream().use { it.read(header) }
                header.contentEquals(KDBX_SIGNATURE)
            }.getOrDefault(false)
        }
    }
}
