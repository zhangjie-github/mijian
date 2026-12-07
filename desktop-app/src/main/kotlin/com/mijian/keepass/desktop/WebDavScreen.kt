package com.mijian.keepass.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mijian.keepass.core.webdav.RemoteEntry
import com.mijian.keepass.core.webdav.WebDavClient
import com.mijian.keepass.core.webdav.WebDavConfig
import com.mijian.keepass.platform.desktop.DesktopPaths
import com.mijian.keepass.platform.desktop.WebDavConnection
import com.mijian.keepass.platform.desktop.WebDavSettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun WebDavScreen(
    onBack: () -> Unit,
    onOpenFile: (File, WebDavConfig) -> Unit
) {
    val client = remember { WebDavClient() }
    val store = remember { WebDavSettingsStore() }
    val saved = remember { store.load() }

    var server by remember { mutableStateOf(saved?.serverUrl.orEmpty()) }
    var username by remember { mutableStateOf(saved?.username.orEmpty()) }
    var password by remember { mutableStateOf(saved?.password.orEmpty()) }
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
                val target = File(
                    DesktopPaths.cacheDir.resolve("webdav").apply { mkdirs() },
                    entry.name
                )
                withContext(Dispatchers.IO) { client.download(config, target) }
                onOpenFile(target, config)
            } catch (t: Throwable) {
                error = t.message ?: "下载失败"
            } finally {
                loading = false
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack, enabled = !loading) { Text("← 返回") }
            Spacer(Modifier.width(8.dp))
            Text("从 WebDAV 打开", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.weight(1f))
            Text(
                if (connected) "/${currentPath.trim('/')}" else "未连接",
                style = MaterialTheme.typography.bodySmall
            )
        }
        Spacer(Modifier.height(16.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = server,
                onValueChange = { server = it },
                label = { Text("服务器地址") },
                placeholder = { Text("https://dav.example.com/dav") },
                singleLine = true,
                enabled = !loading,
                modifier = Modifier.weight(2f)
            )
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("账号") },
                singleLine = true,
                enabled = !loading,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("密码") },
                singleLine = true,
                enabled = !loading,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = { load(currentPath) },
                enabled = !loading && server.isNotBlank()
            ) {
                Text(if (loading) "连接中…" else "连接")
            }
        }

        if (!store.canPersistPassword()) {
            Spacer(Modifier.height(6.dp))
            Text(
                "当前平台不支持加密保存密码，下次需重新输入",
                style = MaterialTheme.typography.labelSmall
            )
        }

        error?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        Spacer(Modifier.height(16.dp))
        HorizontalDivider()
        Spacer(Modifier.height(8.dp))

        if (!connected) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "填写服务器地址与账号后点击「连接」",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            return@Column
        }

        LazyColumn(Modifier.fillMaxSize()) {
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
                        Text("目录为空", style = MaterialTheme.typography.bodySmall)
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
        modifier = Modifier.fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            if (isDirectory) "[目录] $name" else name,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        if (!isDirectory && size != null) {
            Text(formatSize(size), style = MaterialTheme.typography.bodySmall)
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
