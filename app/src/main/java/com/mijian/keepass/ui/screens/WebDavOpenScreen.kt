package com.mijian.keepass.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mijian.keepass.AppViewModel
import com.mijian.keepass.core.webdav.RemoteEntry
import com.mijian.keepass.core.webdav.WebDavClient
import com.mijian.keepass.core.webdav.WebDavConfig
import com.mijian.keepass.core.webdav.WebDavProvider
import com.mijian.keepass.ui.components.EmptyState
import com.mijian.keepass.ui.components.GradientButton
import com.mijian.keepass.ui.components.IconCircleButton
import com.mijian.keepass.ui.components.MijianCard
import com.mijian.keepass.ui.components.WebDavProviderSelector
import com.mijian.keepass.ui.theme.BrandGradientBlue
import com.mijian.keepass.ui.theme.backgroundBrush
import com.mijian.keepass.util.Formats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun WebDavOpenScreen(
    viewModel: AppViewModel,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val client = remember { WebDavClient() }
    val lastConnection = remember { viewModel.lastWebDavConnection() }

    var provider by remember { mutableStateOf(WebDavProvider.fromServerUrl(lastConnection?.serverUrl)) }
    var customServerUrl by remember {
        mutableStateOf(WebDavProvider.initialCustomUrl(lastConnection?.serverUrl))
    }
    var username by remember { mutableStateOf(lastConnection?.username.orEmpty()) }
    var password by remember { mutableStateOf(lastConnection?.password.orEmpty()) }
    var showPassword by remember { mutableStateOf(false) }

    val effectiveServerUrl = provider.resolveServerUrl(customServerUrl)

    var connected by remember { mutableStateOf(false) }
    var currentPath by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf<List<RemoteEntry>>(emptyList()) }
    var listing by remember { mutableStateOf(false) }
    var listError by remember { mutableStateOf<String?>(null) }

    fun loadDirectory(path: String) {
        if (listing) return
        val server = effectiveServerUrl.trim()
        if (!server.startsWith("http://", ignoreCase = true) &&
            !server.startsWith("https://", ignoreCase = true)
        ) {
            listError = "请填写 https:// 开头的 WebDAV 地址"
            return
        }
        if (isDisallowedCleartextUrl(server)) {
            listError = "出于安全考虑，已默认禁止明文 HTTP 传输，请改用 https:// 地址"
            return
        }
        listing = true
        listError = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { client.list(server, username.trim(), password, path.trim('/')) }
            }
            listing = false
            result.onSuccess { remoteEntries ->
                entries = remoteEntries
                currentPath = path.trim('/')
                connected = true
                viewModel.rememberWebDavConnection(
                    WebDavConfig(server, currentPath, username.trim(), password)
                )
            }.onFailure {
                listError = it.message ?: "无法连接 WebDAV"
            }
        }
    }

    BackHandler(enabled = connected) {
        if (currentPath.contains('/')) {
            loadDirectory(currentPath.substringBeforeLast('/'))
        } else {
            connected = false
            entries = emptyList()
            currentPath = ""
            listError = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush())
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconCircleButton(
                icon = Icons.Rounded.ArrowBack,
                contentDescription = "返回",
                onClick = onBack
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "从 WebDAV 打开",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.size(40.dp))
        }

        if (viewModel.webDavBusy) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp)
            ) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CircleShape),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "正在下载并准备打开…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (!connected) {
            ConnectionForm(
                provider = provider,
                customServerUrl = customServerUrl,
                username = username,
                password = password,
                showPassword = showPassword,
                listing = listing,
                error = listError ?: viewModel.webDavError,
                onProviderChange = {
                    provider = it
                    listError = null
                },
                onCustomServerChange = { customServerUrl = it },
                onUsernameChange = { username = it },
                onPasswordChange = { password = it },
                onTogglePassword = { showPassword = !showPassword },
                onConnect = { loadDirectory("") },
                onDismissError = {
                    listError = null
                    viewModel.clearWebDavError()
                }
            )
        } else {
            ConnectedContent(
                provider = provider,
                serverUrl = effectiveServerUrl,
                username = username,
                currentPath = currentPath,
                entries = entries,
                listing = listing,
                error = listError ?: viewModel.webDavError,
                busy = viewModel.webDavBusy,
                onNavigate = ::loadDirectory,
                onOpenFile = { entry ->
                    payloadConfig(effectiveServerUrl, username, password, entry.path)?.let {
                        viewModel.openWebDavDatabase(it)
                    }
                },
                onRetry = { loadDirectory(currentPath) },
                onDisconnect = {
                    connected = false
                    entries = emptyList()
                    currentPath = ""
                    listError = null
                },
                onDismissError = {
                    listError = null
                    viewModel.clearWebDavError()
                }
            )
        }
    }
}

@Composable
private fun ConnectionForm(
    provider: WebDavProvider,
    customServerUrl: String,
    username: String,
    password: String,
    showPassword: Boolean,
    listing: Boolean,
    error: String?,
    onProviderChange: (WebDavProvider) -> Unit,
    onCustomServerChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onTogglePassword: () -> Unit,
    onConnect: () -> Unit,
    onDismissError: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(Brush.linearGradient(BrandGradientBlue))
                .padding(22.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(130.dp)
                    .align(Alignment.TopEnd)
                    .background(Color.White.copy(alpha = 0.08f), CircleShape)
            )
            Column {
                Icon(
                    imageVector = Icons.Rounded.Cloud,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "连接云端的密码库",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "支持坚果云、Nextcloud、群晖等 WebDAV 服务，浏览并直接打开远端 .kdbx 文件。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.82f)
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        MijianCard(contentPadding = 18.dp) {
            WebDavProviderSelector(
                selected = provider,
                onSelect = onProviderChange,
                enabled = !listing
            )
            if (provider == WebDavProvider.CUSTOM) {
                Spacer(Modifier.height(10.dp))
                WebDavTextField(
                    label = "服务器地址",
                    value = customServerUrl,
                    placeholder = "https://example.com/dav/",
                    onValueChange = onCustomServerChange,
                    keyboardType = KeyboardType.Uri
                )
                if (isDisallowedCleartextUrl(customServerUrl)) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "安全提示：已默认禁用明文 HTTP 连接，请使用 https:// 保障传输安全。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            WebDavTextField(
                label = "用户名",
                value = username,
                placeholder = if (provider == WebDavProvider.JIANGUOYUN) "坚果云注册邮箱" else "WebDAV 账号",
                onValueChange = onUsernameChange,
                keyboardType = KeyboardType.Text
            )
            Spacer(Modifier.height(10.dp))
            WebDavTextField(
                label = "密码 / 应用密码",
                value = password,
                placeholder = if (provider == WebDavProvider.JIANGUOYUN) "坚果云应用密码" else "WebDAV 密码",
                onValueChange = onPasswordChange,
                keyboardType = KeyboardType.Password,
                visualTransformation = if (showPassword) VisualTransformation.None
                else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = onTogglePassword) {
                        Icon(
                            imageVector = if (showPassword) Icons.Rounded.VisibilityOff
                            else Icons.Rounded.Visibility,
                            contentDescription = "显示密码"
                        )
                    }
                },
                imeAction = ImeAction.Done,
                onDone = onConnect
            )

            if (error != null) {
                Spacer(Modifier.height(10.dp))
                ErrorCard(message = error, onDismiss = onDismissError)
            }

            Spacer(Modifier.height(16.dp))
            GradientButton(
                text = if (listing) "正在连接…" else "连接并浏览",
                onClick = onConnect,
                enabled = !listing,
                icon = if (listing) null else Icons.Rounded.Cloud
            )
        }

        Spacer(Modifier.height(14.dp))
        Text(
            text = "连接后只会把选中的数据库下载到应用私有目录，不会上传本地文件。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Spacer(Modifier.height(30.dp))
    }
}

@Composable
private fun ConnectedContent(
    provider: WebDavProvider,
    serverUrl: String,
    username: String,
    currentPath: String,
    entries: List<RemoteEntry>,
    listing: Boolean,
    error: String?,
    busy: Boolean,
    onNavigate: (String) -> Unit,
    onOpenFile: (RemoteEntry) -> Unit,
    onRetry: () -> Unit,
    onDisconnect: () -> Unit,
    onDismissError: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        MijianCard(
            modifier = Modifier.padding(horizontal = 20.dp),
            contentPadding = 16.dp
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Brush.linearGradient(BrandGradientBlue)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Cloud,
                        null,
                        tint = Color.White,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (provider == WebDavProvider.JIANGUOYUN) {
                            provider.displayName
                        } else {
                            Formats.hostOf(serverUrl) ?: serverUrl
                        },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = username.ifBlank { "匿名连接" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "断开",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onDisconnect)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Breadcrumb(
            currentPath = currentPath,
            enabled = !listing && !busy,
            onNavigate = onNavigate,
            modifier = Modifier.padding(horizontal = 20.dp)
        )

        if (listing) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .clip(CircleShape),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
            )
        }

        if (error != null) {
            Box(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                ErrorCard(message = error, onDismiss = onDismissError)
            }
            Row(
                modifier = Modifier.padding(horizontal = 22.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "重试",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onRetry)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        if (entries.isEmpty() && !listing) {
            EmptyState(
                icon = Icons.Rounded.CloudDownload,
                title = "这里没有可打开的数据库",
                message = "当前目录下没有 .kdbx 文件，可以返回上一级或检查远端路径。"
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = 10.dp,
                    bottom = 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(entries, key = { it.path }) { entry ->
                    RemoteEntryRow(
                        entry = entry,
                        enabled = !busy,
                        onClick = {
                            if (entry.isDirectory) onNavigate(entry.path)
                            else onOpenFile(entry)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun RemoteEntryRow(
    entry: RemoteEntry,
    enabled: Boolean,
    onClick: () -> Unit
) {
    MijianCard(
        onClick = if (enabled) onClick else null,
        contentPadding = 14.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (entry.isDirectory) Color(0xFFFFB35C).copy(alpha = 0.16f)
                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (entry.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Key,
                    contentDescription = null,
                    tint = if (entry.isDirectory) Color(0xFFE68A2E)
                    else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = if (entry.isDirectory) "文件夹"
                    else Formats.fileSize(entry.size ?: 0L),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (entry.isDirectory) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
            } else {
                Text(
                    text = "打开",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f))
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
private fun Breadcrumb(
    currentPath: String,
    enabled: Boolean,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val segments = currentPath.split('/').filter { it.isNotEmpty() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "根目录",
            style = MaterialTheme.typography.labelMedium,
            color = if (segments.isEmpty()) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(enabled = enabled && segments.isNotEmpty()) { onNavigate("") }
                .padding(horizontal = 4.dp, vertical = 4.dp)
        )
        var accumulated = ""
        segments.forEach { segment ->
            accumulated = if (accumulated.isEmpty()) segment else "$accumulated/$segment"
            Text(
                text = " / ",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
            val isCurrent = segment == segments.last()
            Text(
                text = segment,
                style = MaterialTheme.typography.labelMedium,
                color = if (isCurrent) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = enabled && !isCurrent) {
                        onNavigate(accumulated)
                    }
                    .padding(horizontal = 4.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun ErrorCard(message: String, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "关闭提示",
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun WebDavTextField(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: (@Composable () -> Unit)? = null,
    imeAction: ImeAction = ImeAction.Next,
    onDone: (() -> Unit)? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        visualTransformation = visualTransformation,
        trailingIcon = trailingIcon,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline
        )
    )
}

private fun isDisallowedCleartextUrl(serverUrl: String): Boolean {
    val trimmed = serverUrl.trim().lowercase()
    if (!trimmed.startsWith("http://")) return false
    val host = trimmed.removePrefix("http://").substringBefore('/').substringBefore(':')
    return host != "localhost" && host != "127.0.0.1"
}

private fun payloadConfig(
    serverUrl: String,
    username: String,
    password: String,
    path: String
): WebDavConfig? {
    val server = serverUrl.trim()
    if (server.isBlank() || path.isBlank()) return null
    return WebDavConfig(server, path, username.trim(), password)
}
