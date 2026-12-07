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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.mijian.keepass.core.vault.DatabaseRef
import com.mijian.keepass.core.vault.EntryItem
import com.mijian.keepass.core.vault.UnlockCredential
import com.mijian.keepass.core.vault.VaultRepositoryImpl
import com.mijian.keepass.core.vault.VaultSnapshot
import com.mijian.keepass.platform.desktop.DesktopPaths
import com.mijian.keepass.platform.desktop.RecentFilesStore
import com.mijian.keepass.platform.desktop.pickKdbxFile
import com.mijian.keepass.vault.kdbx.KdbxVaultEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private sealed interface Screen {
    data object Empty : Screen
    data object WebDav : Screen
    data class Unlock(val file: File) : Screen
    data class Unlocked(val snapshot: VaultSnapshot) : Screen
}

fun main(args: Array<String>) = application {
    val repository = remember {
        VaultRepositoryImpl(KdbxVaultEngine(DesktopPaths.cacheDir))
    }
    val recents = remember { RecentFilesStore() }
    var screen by remember {
        mutableStateOf<Screen>(
            args.firstOrNull()
                ?.let(::File)
                ?.takeIf { it.isFile }
                ?.let { Screen.Unlock(it) }
                ?: Screen.Empty
        )
    }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun open(file: File) {
        error = null
        screen = Screen.Unlock(file)
    }

    Window(
        onCloseRequest = ::exitApplication,
        title = "密鉴 Mijian",
        state = rememberWindowState(width = 1100.dp, height = 720.dp)
    ) {
        MaterialTheme {
            Surface(modifier = Modifier.fillMaxSize()) {
                when (val current = screen) {
                    Screen.Empty -> EmptyScreen(
                        lastOpened = recents.lastOpened(),
                        onOpen = { pickKdbxFile()?.let(::open) },
                        onOpenLast = { recents.lastOpened()?.let(::open) },
                        onOpenWebDav = { screen = Screen.WebDav }
                    )

                    Screen.WebDav -> WebDavScreen(
                        onBack = { screen = Screen.Empty },
                        onOpenFile = ::open
                    )

                    is Screen.Unlock -> UnlockScreen(
                        file = current.file,
                        busy = busy,
                        error = error,
                        onUnlock = { password ->
                            scope.launch {
                                busy = true
                                error = null
                                try {
                                    val ref = DatabaseRef(
                                        id = current.file.name,
                                        name = current.file.nameWithoutExtension,
                                        filePath = current.file.absolutePath
                                    )
                                    withContext(Dispatchers.IO) {
                                        repository.unlock(
                                            ref,
                                            UnlockCredential(password.toCharArray())
                                        )
                                    }
                                    val snapshot =
                                        withContext(Dispatchers.IO) { repository.snapshot() }
                                    recents.remember(current.file)
                                    screen = Screen.Unlocked(snapshot)
                                } catch (t: Throwable) {
                                    error = t.message ?: "解锁失败"
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        onBack = { screen = Screen.Empty }
                    )

                    is Screen.Unlocked -> VaultScreen(
                        snapshot = current.snapshot,
                        repository = repository,
                        onLock = {
                            scope.launch {
                                withContext(Dispatchers.IO) { repository.lock() }
                                screen = Screen.Empty
                            }
                        },
                        onOpenOther = { pickKdbxFile()?.let(::open) }
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyScreen(
    lastOpened: File?,
    onOpen: () -> Unit,
    onOpenLast: () -> Unit,
    onOpenWebDav: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("密鉴", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(6.dp))
        Text("KeePass KDBX 密码管理器", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(28.dp))
        Button(onClick = onOpen) { Text("打开 KDBX 数据库") }
        Spacer(Modifier.height(10.dp))
        TextButton(onClick = onOpenWebDav) { Text("从 WebDAV 打开") }
        if (lastOpened != null) {
            TextButton(onClick = onOpenLast) { Text("继续打开 ${lastOpened.name}") }
        }
    }
}

@Composable
private fun UnlockScreen(
    file: File,
    busy: Boolean,
    error: String?,
    onUnlock: (String) -> Unit,
    onBack: () -> Unit
) {
    var password by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(48.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(file.nameWithoutExtension, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(4.dp))
        Text("输入主密码解锁密码库", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("主密码") },
            singleLine = true,
            enabled = !busy,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.width(360.dp).focusRequester(focusRequester)
        )
        if (error != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = onBack, enabled = !busy) { Text("返回") }
            Button(
                onClick = { onUnlock(password) },
                enabled = !busy && password.isNotEmpty()
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.width(16.dp).height(16.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("正在派生密钥…")
                } else {
                    Text("解锁")
                }
            }
        }
    }
}

@Composable
private fun VaultScreen(
    snapshot: VaultSnapshot,
    repository: VaultRepositoryImpl,
    onLock: () -> Unit,
    onOpenOther: () -> Unit
) {
    var selectedGroupId by remember { mutableStateOf<String?>(null) }
    var selectedEntryId by remember { mutableStateOf<String?>(null) }

    val entries = remember(snapshot, selectedGroupId) {
        snapshot.entriesInGroup(selectedGroupId)
    }
    val selected = entries.firstOrNull { it.id == selectedEntryId }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("密鉴", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.width(14.dp))
            Text(
                "已解锁 · ${snapshot.entries.size} 个条目",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onOpenOther) { Text("打开其他数据库") }
            Spacer(Modifier.width(6.dp))
            TextButton(onClick = onLock) { Text("锁定") }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxSize()) {
            GroupPane(snapshot, selectedGroupId) {
                selectedGroupId = it
                selectedEntryId = null
            }
            Separator()
            EntryPane(entries, selected?.id) { selectedEntryId = it }
            Separator()
            DetailPane(selected, repository, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Separator() {
    Box(
        Modifier.width(1.dp).fillMaxHeight()
            .background(MaterialTheme.colorScheme.outlineVariant)
    )
}

@Composable
private fun GroupPane(
    snapshot: VaultSnapshot,
    selectedGroupId: String?,
    onSelect: (String?) -> Unit
) {
    LazyColumn(Modifier.width(200.dp).fillMaxHeight()) {
        item {
            GroupRow(
                title = "全部",
                count = snapshot.entries.size,
                selected = selectedGroupId == null,
                onClick = { onSelect(null) }
            )
        }
        items(snapshot.groups) { group ->
            GroupRow(
                title = group.title.ifBlank { "(未命名分组)" },
                count = snapshot.entriesInGroup(group.id).size,
                selected = selectedGroupId == group.id,
                onClick = { onSelect(group.id) }
            )
        }
    }
}

@Composable
private fun GroupRow(
    title: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Text(count.toString(), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun EntryPane(
    entries: List<EntryItem>,
    selectedId: String?,
    onSelect: (String) -> Unit
) {
    if (entries.isEmpty()) {
        Box(
            Modifier.width(320.dp).fillMaxHeight(),
            contentAlignment = Alignment.Center
        ) {
            Text("没有条目", style = MaterialTheme.typography.bodySmall)
        }
        return
    }

    LazyColumn(Modifier.width(320.dp).fillMaxHeight()) {
        items(entries) { entry ->
            Column(
                Modifier.fillMaxWidth()
                    .background(
                        if (entry.id == selectedId) MaterialTheme.colorScheme.secondaryContainer
                        else Color.Transparent
                    )
                    .clickable { onSelect(entry.id) }
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text(
                    entry.title.ifBlank { "(无标题)" },
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    entry.username.ifBlank { "—" },
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun DetailPane(
    entry: EntryItem?,
    repository: VaultRepositoryImpl,
    modifier: Modifier
) {
    if (entry == null) {
        Box(modifier.fillMaxHeight(), contentAlignment = Alignment.Center) {
            Text("选择一个条目", style = MaterialTheme.typography.bodySmall)
        }
        return
    }

    var password by remember(entry.id) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Column(modifier.fillMaxHeight().padding(24.dp)) {
        Text(
            entry.title.ifBlank { "(无标题)" },
            style = MaterialTheme.typography.headlineSmall
        )
        if (entry.isExpired) {
            Text(
                "已过期",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
        Spacer(Modifier.height(20.dp))

        DetailRow("用户名", entry.username.ifBlank { "—" })
        Spacer(Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "密码",
                modifier = Modifier.width(72.dp),
                style = MaterialTheme.typography.labelMedium
            )
            Text(
                password ?: "••••••••",
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = {
                if (password != null) {
                    password = null
                } else {
                    scope.launch {
                        val chars = withContext(Dispatchers.IO) {
                            repository.readPassword(entry.id)
                        }
                        password = chars?.let {
                            val text = it.concatToString()
                            it.fill('\u0000')
                            text
                        } ?: "(空)"
                    }
                }
            }) { Text(if (password == null) "显示" else "隐藏") }
        }

        Spacer(Modifier.height(12.dp))
        DetailRow("网址", entry.url.ifBlank { "—" })

        if (entry.notes.isNotBlank()) {
            Spacer(Modifier.height(20.dp))
            Text("备注", style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(6.dp))
            Text(entry.notes, style = MaterialTheme.typography.bodyMedium)
        }

        if (entry.tags.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Text("标签：${entry.tags.joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            modifier = Modifier.width(72.dp),
            style = MaterialTheme.typography.labelMedium
        )
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
