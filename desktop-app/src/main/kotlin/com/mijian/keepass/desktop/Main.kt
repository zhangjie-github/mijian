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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.mijian.keepass.core.security.PasswordGenerator
import com.mijian.keepass.core.vault.DatabaseRef
import com.mijian.keepass.core.vault.EntryDraft
import com.mijian.keepass.core.vault.EntryItem
import com.mijian.keepass.core.vault.UnlockCredential
import com.mijian.keepass.core.vault.VaultRepositoryImpl
import com.mijian.keepass.core.vault.VaultSnapshot
import com.mijian.keepass.core.vault.matches
import com.mijian.keepass.core.webdav.WebDavClient
import com.mijian.keepass.core.webdav.WebDavConfig
import com.mijian.keepass.platform.desktop.ClipboardService
import com.mijian.keepass.platform.desktop.DesktopPaths
import com.mijian.keepass.platform.desktop.RecentFilesStore
import com.mijian.keepass.platform.desktop.pickKeyFile
import com.mijian.keepass.platform.desktop.pickKdbxFile
import com.mijian.keepass.vault.kdbx.KdbxVaultEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Where the open database came from. Remote sources are uploaded back after
 * every save so the local working copy never silently diverges.
 */
private sealed interface VaultSource {
    val file: File

    data class Local(override val file: File) : VaultSource

    data class Remote(
        override val file: File,
        val config: WebDavConfig
    ) : VaultSource
}

private sealed interface Screen {
    data object Empty : Screen
    data object WebDav : Screen
    data class Unlock(val source: VaultSource) : Screen
    data class Unlocked(val snapshot: VaultSnapshot, val source: VaultSource) : Screen
}

/**
 * Tracks the last user interaction without being Compose state, so mouse moves
 * do not trigger recomposition on every pointer event.
 */
private class ActivityTracker {
    @Volatile
    private var lastActivityAt: Long = System.currentTimeMillis()

    fun touch() {
        lastActivityAt = System.currentTimeMillis()
    }

    fun idleMillis(): Long = System.currentTimeMillis() - lastActivityAt
}

private const val IDLE_LOCK_MILLIS = 5 * 60 * 1000L
private const val IDLE_CHECK_MILLIS = 10_000L

fun main(args: Array<String>) = application {
    val repository = remember {
        VaultRepositoryImpl(KdbxVaultEngine(DesktopPaths.cacheDir))
    }
    val webDavClient = remember { WebDavClient() }
    val clipboard = remember { ClipboardService() }
    val recents = remember { RecentFilesStore() }
    var screen by remember {
        mutableStateOf<Screen>(
            args.firstOrNull()
                ?.let(::File)
                ?.takeIf { it.isFile }
                ?.let { Screen.Unlock(VaultSource.Local(it)) }
                ?: Screen.Empty
        )
    }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val activity = remember { ActivityTracker() }
    val unlocked = screen is Screen.Unlocked

    // Locks the vault after a period without keyboard or pointer input, then
    // returns to the unlock page of the same database instead of the start page.
    LaunchedEffect(unlocked) {
        if (!unlocked) return@LaunchedEffect
        activity.touch()
        while (true) {
            delay(IDLE_CHECK_MILLIS)
            if (activity.idleMillis() >= IDLE_LOCK_MILLIS) {
                val current = screen
                withContext(Dispatchers.IO) { repository.lock() }
                screen = if (current is Screen.Unlocked) {
                    Screen.Unlock(current.source)
                } else {
                    Screen.Empty
                }
                break
            }
        }
    }

    fun open(source: VaultSource) {
        error = null
        screen = Screen.Unlock(source)
    }

    Window(
        onCloseRequest = ::exitApplication,
        title = "密鉴 Mijian",
        state = rememberWindowState(width = 1100.dp, height = 720.dp),
        onPreviewKeyEvent = {
            activity.touch()
            false
        }
    ) {
        MaterialTheme {
            Surface(
                modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial)
                            activity.touch()
                        }
                    }
                }
            ) {
                when (val current = screen) {
                    Screen.Empty -> EmptyScreen(
                        lastOpened = recents.lastOpened(),
                        onOpen = { pickKdbxFile()?.let { open(VaultSource.Local(it)) } },
                        onOpenLast = {
                            recents.lastOpened()?.let { open(VaultSource.Local(it)) }
                        },
                        onOpenWebDav = { screen = Screen.WebDav }
                    )

                    Screen.WebDav -> WebDavScreen(
                        onBack = { screen = Screen.Empty },
                        onOpenFile = { file, config ->
                            open(VaultSource.Remote(file, config))
                        }
                    )

                    is Screen.Unlock -> UnlockScreen(
                        file = current.source.file,
                        busy = busy,
                        error = error,
                        isRemote = current.source is VaultSource.Remote,
                        onUnlock = { password, keyFile ->
                            scope.launch {
                                busy = true
                                error = null
                                try {
                                    val file = current.source.file
                                    val ref = DatabaseRef(
                                        id = file.name,
                                        name = file.nameWithoutExtension,
                                        filePath = file.absolutePath
                                    )
                                    val passwordChars =
                                        password.takeIf { it.isNotEmpty() }?.toCharArray()
                                    try {
                                        withContext(Dispatchers.IO) {
                                            repository.unlock(
                                                ref,
                                                UnlockCredential(passwordChars, keyFile)
                                            )
                                        }
                                    } finally {
                                        passwordChars?.fill('\u0000')
                                    }
                                    val snapshot =
                                        withContext(Dispatchers.IO) { repository.snapshot() }
                                    if (current.source is VaultSource.Local) {
                                        recents.remember(file)
                                    }
                                    screen = Screen.Unlocked(snapshot, current.source)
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
                        source = current.source,
                        repository = repository,
                        webDavClient = webDavClient,
                        clipboard = clipboard,
                        onSnapshotChange = { updated ->
                            screen = Screen.Unlocked(updated, current.source)
                        },
                        onLock = {
                            scope.launch {
                                withContext(Dispatchers.IO) { repository.lock() }
                                screen = Screen.Empty
                            }
                        },
                        onOpenOther = { pickKdbxFile()?.let { open(VaultSource.Local(it)) } }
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
    isRemote: Boolean,
    onUnlock: (String, ByteArray?) -> Unit,
    onBack: () -> Unit
) {
    var password by remember { mutableStateOf("") }
    var keyFileName by remember { mutableStateOf<String?>(null) }
    var keyFileBytes by remember { mutableStateOf<ByteArray?>(null) }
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
        Text(
            if (isRemote) "来自 WebDAV · 输入主密码解锁密码库" else "输入主密码解锁密码库",
            style = MaterialTheme.typography.bodySmall
        )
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
                onClick = {
                    pickKeyFile()?.let { choice ->
                        keyFileBytes?.fill(0)
                        keyFileName = choice.name
                        keyFileBytes = choice.bytes
                    }
                },
                enabled = !busy
            ) {
                Text(keyFileName?.let { "密钥文件：$it" } ?: "选择密钥文件")
            }
            if (keyFileName != null) {
                TextButton(
                    onClick = {
                        keyFileBytes?.fill(0)
                        keyFileName = null
                        keyFileBytes = null
                    },
                    enabled = !busy
                ) { Text("移除") }
            }
        }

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
                onClick = { onUnlock(password, keyFileBytes) },
                enabled = !busy && (password.isNotEmpty() || keyFileBytes != null)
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
    source: VaultSource,
    repository: VaultRepositoryImpl,
    webDavClient: WebDavClient,
    clipboard: ClipboardService,
    onSnapshotChange: (VaultSnapshot) -> Unit,
    onLock: () -> Unit,
    onOpenOther: () -> Unit
) {
    var selectedGroupId by remember { mutableStateOf<String?>(null) }
    var selectedEntryId by remember { mutableStateOf<String?>(null) }
    var editingEntryId by remember { mutableStateOf<String?>(null) }
    var creatingEntry by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var syncStatus by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    val entries = remember(snapshot, selectedGroupId, searchQuery) {
        snapshot.entriesInGroup(selectedGroupId).filter { it.matches(searchQuery) }
    }
    val selected = entries.firstOrNull { it.id == selectedEntryId }

    val editing = editingEntryId?.let { id ->
        snapshot.entries.firstOrNull { it.id == id }
    }

    // The mutation already wrote the local file; remote sources are pushed too,
    // so the local working copy never silently diverges from the server.
    suspend fun syncAfterChange() {
        syncStatus = if (source is VaultSource.Remote) {
            syncStatus = "正在上传…"
            runCatching {
                withContext(Dispatchers.IO) { webDavClient.upload(source.config, source.file) }
            }.fold(
                onSuccess = { "已同步到 WebDAV" },
                onFailure = { "已保存到本地，上传失败：${it.message}" }
            )
        } else {
            "已保存到本地"
        }
    }

    fun reloadSnapshot() {
        scope.launch {
            val updated = withContext(Dispatchers.IO) { repository.snapshot() }
            onSnapshotChange(updated)
            syncAfterChange()
        }
    }

    if (creatingEntry) {
        EntryFormScreen(
            entry = null,
            snapshot = snapshot,
            defaultGroupId = selectedGroupId,
            repository = repository,
            isRemote = source is VaultSource.Remote,
            onCancel = { creatingEntry = false },
            onSaved = {
                creatingEntry = false
                reloadSnapshot()
            }
        )
        return
    }

    if (editing != null) {
        EntryFormScreen(
            entry = editing,
            snapshot = snapshot,
            defaultGroupId = editing.groupId,
            repository = repository,
            isRemote = source is VaultSource.Remote,
            onCancel = { editingEntryId = null },
            onSaved = {
                editingEntryId = null
                reloadSnapshot()
            }
        )
        return
    }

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
            Spacer(Modifier.width(10.dp))
            Text(
                when (source) {
                    is VaultSource.Local -> "本地"
                    is VaultSource.Remote -> "WebDAV"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
            syncStatus?.let {
                Spacer(Modifier.width(10.dp))
                Text(it, style = MaterialTheme.typography.labelSmall)
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { creatingEntry = true }) { Text("+ 新建") }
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
            EntryPane(
                entries = entries,
                selectedId = selected?.id,
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                onSelect = { selectedEntryId = it }
            )
            Separator()
            DetailPane(
                entry = selected,
                repository = repository,
                clipboard = clipboard,
                modifier = Modifier.weight(1f),
                onEdit = { entry -> editingEntryId = entry.id },
                onDelete = { entry ->
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { repository.deleteEntry(entry.id) }
                            selectedEntryId = null
                            val updated = withContext(Dispatchers.IO) { repository.snapshot() }
                            onSnapshotChange(updated)
                            syncAfterChange()
                        } catch (t: Throwable) {
                            syncStatus = "删除失败：${t.message}"
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun EntryFormScreen(
    entry: EntryItem?,
    snapshot: VaultSnapshot,
    defaultGroupId: String?,
    repository: VaultRepositoryImpl,
    isRemote: Boolean,
    onCancel: () -> Unit,
    onSaved: () -> Unit
) {
    val isNew = entry == null
    var title by remember(entry?.id) { mutableStateOf(entry?.title.orEmpty()) }
    var username by remember(entry?.id) { mutableStateOf(entry?.username.orEmpty()) }
    var password by remember(entry?.id) { mutableStateOf("") }
    var url by remember(entry?.id) { mutableStateOf(entry?.url.orEmpty()) }
    var notes by remember(entry?.id) { mutableStateOf(entry?.notes.orEmpty()) }
    var groupId by remember(entry?.id) { mutableStateOf(defaultGroupId) }
    var loadingPassword by remember(entry?.id) { mutableStateOf(!isNew) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var groupMenuOpen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(entry?.id) {
        val active = entry
        if (active == null) {
            loadingPassword = false
            return@LaunchedEffect
        }
        val chars = withContext(Dispatchers.IO) { repository.readPassword(active.id) }
        password = chars?.let {
            val text = it.concatToString()
            it.fill('\u0000')
            text
        }.orEmpty()
        loadingPassword = false
    }

    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onCancel, enabled = !saving) { Text("← 取消") }
            Spacer(Modifier.width(8.dp))
            Text(
                if (isNew) "新建条目" else "编辑条目",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.weight(1f))
            Text(
                if (isRemote) "保存后会同步到 WebDAV" else "保存到本地数据库",
                style = MaterialTheme.typography.labelSmall
            )
        }
        Spacer(Modifier.height(16.dp))

        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("标题") },
                singleLine = true,
                enabled = !saving,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("用户名") },
                singleLine = true,
                enabled = !saving,
                modifier = Modifier.fillMaxWidth()
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(if (loadingPassword) "密码（读取中…）" else "密码") },
                    singleLine = true,
                    enabled = !saving && !loadingPassword,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = { password = PasswordGenerator.generate() },
                    enabled = !saving && !loadingPassword
                ) { Text("生成") }
            }
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("网址") },
                singleLine = true,
                enabled = !saving,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("备注") },
                enabled = !saving,
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "分组",
                    modifier = Modifier.width(56.dp),
                    style = MaterialTheme.typography.labelMedium
                )
                Box {
                    TextButton(
                        onClick = { groupMenuOpen = true },
                        enabled = !saving
                    ) {
                        Text(groupTitle(snapshot, groupId))
                    }
                    DropdownMenu(
                        expanded = groupMenuOpen,
                        onDismissRequest = { groupMenuOpen = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("根分组") },
                            onClick = {
                                groupId = null
                                groupMenuOpen = false
                            }
                        )
                        snapshot.groups.forEach { group ->
                            DropdownMenuItem(
                                text = { Text(group.title.ifBlank { "(未命名分组)" }) },
                                onClick = {
                                    groupId = group.id
                                    groupMenuOpen = false
                                }
                            )
                        }
                    }
                }
            }

            if (!isNew) {
                Text(
                    "自定义字段保持原样，不会因本次编辑丢失。",
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }

        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }

        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = onCancel, enabled = !saving) { Text("取消") }
            Button(
                onClick = {
                    if (loadingPassword) return@Button
                    scope.launch {
                        saving = true
                        error = null
                        val pwd = password.toCharArray()
                        try {
                            val draft = EntryDraft(
                                groupId = groupId,
                                title = title,
                                username = username,
                                password = pwd,
                                url = url,
                                notes = notes,
                                standardIconId = null,
                                // null keeps the existing custom fields untouched.
                                extraFields = null
                            )
                            withContext(Dispatchers.IO) {
                                if (entry == null) {
                                    repository.createEntry(draft)
                                } else {
                                    repository.updateEntry(entry.id, draft)
                                }
                            }
                            onSaved()
                        } catch (t: Throwable) {
                            error = t.message ?: "保存失败"
                        } finally {
                            pwd.fill('\u0000')
                            saving = false
                        }
                    }
                },
                enabled = !saving && !loadingPassword && title.isNotBlank()
            ) {
                Text(if (saving) "保存中…" else "保存")
            }
        }
    }
}

private fun groupTitle(snapshot: VaultSnapshot, groupId: String?): String =
    if (groupId == null) {
        "根分组"
    } else {
        snapshot.groupById(groupId)?.title?.ifBlank { "(未命名分组)" } ?: "根分组"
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
    query: String,
    onQueryChange: (String) -> Unit,
    onSelect: (String) -> Unit
) {
    Column(Modifier.width(320.dp).fillMaxHeight()) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text("搜索标题、用户名、网址、备注") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
        )

        if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    if (query.isBlank()) "没有条目" else "没有匹配的条目",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            return@Column
        }

        LazyColumn(Modifier.fillMaxSize()) {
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
}

@Composable
private fun DetailPane(
    entry: EntryItem?,
    repository: VaultRepositoryImpl,
    clipboard: ClipboardService,
    modifier: Modifier,
    onEdit: (EntryItem) -> Unit,
    onDelete: (EntryItem) -> Unit
) {
    if (entry == null) {
        Box(modifier.fillMaxHeight(), contentAlignment = Alignment.Center) {
            Text("选择一个条目", style = MaterialTheme.typography.bodySmall)
        }
        return
    }

    var password by remember(entry.id) { mutableStateOf<String?>(null) }
    var confirmDelete by remember(entry.id) { mutableStateOf(false) }
    var copiedHint by remember(entry.id) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(copiedHint) {
        if (copiedHint != null) {
            delay(1500)
            copiedHint = null
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除条目") },
            text = { Text("确定删除「${entry.title.ifBlank { "(无标题)" }}」？此操作不可撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete(entry)
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("取消") }
            }
        )
    }

    Column(modifier.fillMaxHeight().padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                entry.title.ifBlank { "(无标题)" },
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { onEdit(entry) }) { Text("编辑") }
            TextButton(onClick = { confirmDelete = true }) {
                Text("删除", color = MaterialTheme.colorScheme.error)
            }
        }
        if (entry.isExpired) {
            Text(
                "已过期",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
        Spacer(Modifier.height(20.dp))

        DetailRow(
            label = "用户名",
            value = entry.username.ifBlank { "—" },
            onCopy = if (entry.username.isNotBlank()) {
                {
                    clipboard.copySensitive(entry.username)
                    copiedHint = "已复制用户名"
                }
            } else {
                null
            }
        )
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
            TextButton(onClick = {
                scope.launch {
                    val chars = withContext(Dispatchers.IO) {
                        repository.readPassword(entry.id)
                    }
                    if (chars != null) {
                        val text = chars.concatToString()
                        chars.fill('\u0000')
                        clipboard.copySensitive(text)
                        copiedHint = "已复制密码，30 秒后自动清除"
                    }
                }
            }) { Text("复制") }
        }

        copiedHint?.let {
            Spacer(Modifier.height(4.dp))
            Text(
                it,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }

        Spacer(Modifier.height(12.dp))
        DetailRow(
            label = "网址",
            value = entry.url.ifBlank { "—" },
            onCopy = if (entry.url.isNotBlank()) {
                {
                    clipboard.copySensitive(entry.url)
                    copiedHint = "已复制网址"
                }
            } else {
                null
            }
        )

        if (entry.notes.isNotBlank()) {
            Spacer(Modifier.height(20.dp))
            Text("备注", style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(6.dp))
            Text(entry.notes, style = MaterialTheme.typography.bodyMedium)
        }

        if (entry.tags.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Text(
                "标签：${entry.tags.joinToString(", ")}",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    onCopy: (() -> Unit)? = null
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            modifier = Modifier.width(72.dp),
            style = MaterialTheme.typography.labelMedium
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        if (onCopy != null) {
            TextButton(onClick = onCopy) { Text("复制") }
        }
    }
}
