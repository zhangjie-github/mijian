package com.mijian.keepass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mijian.keepass.core.io.AtomicFileWriter
import com.mijian.keepass.core.webdav.RemoteEntry
import com.mijian.keepass.core.webdav.SyncBaseline
import com.mijian.keepass.core.webdav.WebDavClient
import com.mijian.keepass.core.webdav.WebDavConfig
import com.mijian.keepass.core.webdav.WebDavSyncService
import com.mijian.keepass.platform.desktop.DesktopPaths
import com.mijian.keepass.platform.desktop.WebDavConnection
import com.mijian.keepass.platform.desktop.WebDavSettingsStore
import com.mijian.keepass.platform.desktop.WebDavSyncStateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun WebDavScreen(
    onBack: () -> Unit,
    onOpenFile: (File, WebDavConfig, SyncBaseline) -> Unit
) {
    val client = remember { WebDavClient() }
    val store = remember { WebDavSettingsStore() }
    val syncStateStore = remember { WebDavSyncStateStore() }
    val saved = remember { store.load() }

    var server by remember { mutableStateOf(saved?.serverUrl.orEmpty()) }
    var username by remember { mutableStateOf(saved?.username.orEmpty()) }
    var password by remember { mutableStateOf(saved?.password.orEmpty()) }
    var passwordVisible by remember { mutableStateOf(false) }
    var currentPath by remember { mutableStateOf(saved?.remotePath.orEmpty()) }
    var entries by remember { mutableStateOf<List<RemoteEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var connected by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun load(path: String) {
        if (loading) return
        scope.launch {
            loading = true
            error = null
            try {
                val config = WebDavConfig(server.trim(), path, username.trim(), password)
                if (!config.isValid()) {
                    throw IllegalStateException("服务器地址需以 http:// 或 https:// 开头")
                }
                val list = withContext(Dispatchers.IO) { client.list(config) }
                entries = list
                currentPath = path
                connected = true
                store.save(WebDavConnection(server.trim(), path, username.trim(), password))
            } catch (t: Throwable) {
                error = t.message ?: "无法连接 WebDAV"
            } finally {
                loading = false
            }
        }
    }

    fun open(entry: RemoteEntry) {
        if (loading) return
        scope.launch {
            loading = true
            error = null
            try {
                val config = WebDavConfig(server.trim(), entry.path, username.trim(), password)
                val workDir = DesktopPaths.webDavDir
                val target = File(workDir, entry.name)
                val temp = File(workDir, ".dl_${System.currentTimeMillis()}_${entry.name}.tmp")
                val baseline = withContext(Dispatchers.IO) {
                    try {
                        val remoteInfo = client.downloadWithMetadata(config, temp)
                        if (!WebDavSyncService.isKdbxFile(temp)) {
                            throw java.io.IOException("云端文件不是有效的 KDBX 数据库")
                        }
                        AtomicFileWriter.write(target.toPath()) { output ->
                            temp.inputStream().use { it.copyTo(output) }
                        }
                        target.setLastModified(remoteInfo.lastModified ?: System.currentTimeMillis())
                        WebDavSyncService.createBaseline(target, remoteInfo).also {
                            syncStateStore.save(config.fullUrl, it)
                        }
                    } finally {
                        if (temp.exists()) temp.delete()
                    }
                }
                onOpenFile(target, config, baseline)
            } catch (t: Throwable) {
                error = t.message ?: "下载失败"
            } finally {
                loading = false
            }
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 780.dp).fillMaxHeight()
                .padding(horizontal = 28.dp, vertical = 24.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, enabled = !loading, modifier = Modifier.size(32.dp)) {
                    Icon(
                        MijianIcons.ArrowBack,
                        contentDescription = "返回",
                        tint = MijianColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(6.dp))
                Icon(
                    MijianIcons.Cloud,
                    contentDescription = null,
                    tint = MijianColors.Accent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "从 WebDAV 打开",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MijianColors.TextPrimary
                )
                Spacer(Modifier.weight(1f))
                Text(
                    if (connected) "/${currentPath.trim('/')}" else "未连接",
                    fontSize = 11.sp,
                    color = MijianColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(16.dp))

            Card(
                shape = RoundedCornerShape(MijianDimens.Card),
                colors = CardDefaults.cardColors(containerColor = MijianColors.Surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MijianColors.Divider),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = server,
                            onValueChange = { server = it },
                            label = { Text("服务器地址", fontSize = 13.sp) },
                            placeholder = { Text("https://dav.example.com/dav", fontSize = 13.sp) },
                            singleLine = true,
                            enabled = !loading,
                            shape = RoundedCornerShape(MijianDimens.Control),
                            modifier = Modifier.weight(2f)
                        )
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("账号", fontSize = 13.sp) },
                            singleLine = true,
                            enabled = !loading,
                            shape = RoundedCornerShape(MijianDimens.Control),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("密码", fontSize = 13.sp) },
                            singleLine = true,
                            enabled = !loading,
                            visualTransformation = if (passwordVisible) VisualTransformation.None
                            else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(
                                    onClick = { passwordVisible = !passwordVisible },
                                    enabled = !loading,
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        if (passwordVisible) MijianIcons.VisibilityOff else MijianIcons.Visibility,
                                        contentDescription = if (passwordVisible) "隐藏密码" else "显示密码",
                                        tint = MijianColors.TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            },
                            shape = RoundedCornerShape(MijianDimens.Control),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!store.canPersistPassword()) {
                            Text(
                                "当前平台不支持加密保存密码，下次需重新输入",
                                fontSize = 10.sp,
                                color = MijianColors.TextSecondary
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Button(
                            onClick = { load(currentPath) },
                            enabled = !loading && server.isNotBlank(),
                            shape = RoundedCornerShape(MijianDimens.Control),
                            modifier = Modifier.height(38.dp)
                        ) {
                            Text(if (loading) "连接中…" else "连接", fontSize = 13.sp)
                        }
                    }
                }
            }

            error?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, color = MijianColors.Danger, fontSize = 12.sp)
            }

            Spacer(Modifier.height(16.dp))

            Card(
                shape = RoundedCornerShape(MijianDimens.Card),
                colors = CardDefaults.cardColors(containerColor = MijianColors.Surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MijianColors.Divider),
                modifier = Modifier.fillMaxWidth().weight(1f)
            ) {
                if (!connected) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                MijianIcons.Cloud,
                                contentDescription = null,
                                tint = MijianColors.Divider,
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "填写服务器地址与账号后点击「连接」",
                                fontSize = 12.sp,
                                color = MijianColors.TextSecondary
                            )
                        }
                    }
                } else {
                    LazyColumn(Modifier.fillMaxSize().padding(vertical = 6.dp)) {
                        if (currentPath.isNotBlank()) {
                            item {
                                RemoteRow("..", true, null) { load(parentPath(currentPath)) }
                            }
                        }
                        items(entries) { entry ->
                            RemoteRow(
                                name = entry.name,
                                isDirectory = entry.isDirectory,
                                size = entry.size
                            ) {
                                if (entry.isDirectory) load(entry.path) else open(entry)
                            }
                        }
                        if (entries.isEmpty()) {
                            item {
                                Box(
                                    Modifier.fillMaxWidth().padding(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "目录为空",
                                        fontSize = 12.sp,
                                        color = MijianColors.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteRow(
    name: String,
    isDirectory: Boolean,
    size: Long?,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (isDirectory) MijianIcons.Folder else MijianIcons.Description,
            contentDescription = null,
            tint = if (isDirectory) MijianColors.Accent else MijianColors.TextSecondary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            name,
            fontSize = 13.sp,
            color = MijianColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!isDirectory && size != null) {
            Text(
                formatSize(size),
                fontSize = 11.sp,
                color = MijianColors.TextSecondary
            )
        }
    }
}

private fun parentPath(path: String): String {
    val trimmed = path.trim('/')
    if (!trimmed.contains('/')) return ""
    return trimmed.substringBeforeLast('/')
}

private fun formatSize(size: Long): String = when {
    size >= 1024 * 1024 -> String.format("%.1f MB", size / 1024.0 / 1024.0)
    size >= 1024 -> String.format("%.1f KB", size / 1024.0)
    else -> "$size B"
}
