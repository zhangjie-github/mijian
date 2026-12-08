package com.mijian.keepass.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.mijian.keepass.platform.desktop.pickKdbxFile
import com.mijian.keepass.platform.desktop.pickKeyFile
import com.mijian.keepass.vault.kdbx.KdbxVaultEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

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
        icon = painterResource("app-icon.png"),
        state = rememberWindowState(width = 1120.dp, height = 740.dp),
        onPreviewKeyEvent = {
            activity.touch()
            false
        }
    ) {
        MijianTheme {
            Surface(
                color = MijianColors.Background,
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

// ---------------------------------------------------------------------------
// Before opening a database
// ---------------------------------------------------------------------------

@Composable
private fun EmptyScreen(
    lastOpened: File?,
    onOpen: () -> Unit,
    onOpenLast: () -> Unit,
    onOpenWebDav: () -> Unit
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AppMark(size = 56)
            Spacer(Modifier.height(18.dp))
            Text(
                "密鉴",
                fontSize = 26.sp,
                fontWeight = FontWeight.SemiBold,
                color = MijianColors.TextPrimary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "KeePass KDBX 密码管理器",
                fontSize = 13.sp,
                color = MijianColors.TextSecondary
            )
            Spacer(Modifier.height(28.dp))

            Card(
                modifier = Modifier.width(360.dp),
                shape = RoundedCornerShape(MijianDimens.Card),
                colors = CardDefaults.cardColors(containerColor = MijianColors.Surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MijianColors.Divider)
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onOpen,
                        modifier = Modifier.fillMaxWidth().height(42.dp),
                        shape = RoundedCornerShape(MijianDimens.Control)
                    ) {
                        Text("打开 KDBX 数据库", fontSize = 14.sp)
                    }
                    OutlinedTextButton(
                        text = "从 WebDAV 打开",
                        icon = MijianIcons.Cloud,
                        onClick = onOpenWebDav
                    )
                    if (lastOpened != null) {
                        HorizontalDivider(color = MijianColors.Divider)
                        Text(
                            "最近打开",
                            fontSize = 11.sp,
                            color = MijianColors.TextSecondary
                        )
                        TextButton(
                            onClick = onOpenLast,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(MijianDimens.Control)
                        ) {
                            Text(
                                lastOpened.name,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppMark(size: Int) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(RoundedCornerShape((size * 0.28f).dp))
            .background(MijianColors.Accent),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            MijianIcons.Lock,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size((size * 0.52f).dp)
        )
    }
}

@Composable
private fun OutlinedTextButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(RoundedCornerShape(MijianDimens.Control))
            .border(1.dp, MijianColors.Divider, RoundedCornerShape(MijianDimens.Control))
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = null, tint = MijianColors.TextSecondary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 14.sp, color = MijianColors.TextPrimary)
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

    val submit: () -> Unit = {
        if (!busy && (password.isNotEmpty() || keyFileBytes != null)) {
            onUnlock(password, keyFileBytes)
        }
    }

    // Bound on the container rather than the field: an Enter handler on the text
    // field itself never fires because the field's internal focus target
    // consumes the key first.
    Box(
        Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            if (event.key == Key.Enter && event.type == KeyEventType.KeyDown) {
                submit()
                true
            } else {
                false
            }
        },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AppMark(size = 48)
            Spacer(Modifier.height(16.dp))
            Text(
                file.nameWithoutExtension,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = MijianColors.TextPrimary
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (isRemote) MijianIcons.Cloud else MijianIcons.Lock,
                    contentDescription = null,
                    tint = MijianColors.TextSecondary,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    if (isRemote) "来自 WebDAV" else "本地数据库",
                    fontSize = 12.sp,
                    color = MijianColors.TextSecondary
                )
            }
            Spacer(Modifier.height(20.dp))

            Card(
                modifier = Modifier.width(380.dp),
                shape = RoundedCornerShape(MijianDimens.Card),
                colors = CardDefaults.cardColors(containerColor = MijianColors.Surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MijianColors.Divider)
            ) {
                Column(Modifier.padding(22.dp)) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("主密码", fontSize = 13.sp) },
                        singleLine = true,
                        enabled = !busy,
                        visualTransformation = PasswordVisualTransformation(),
                        shape = RoundedCornerShape(MijianDimens.Control),
                        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester)
                    )

                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            MijianIcons.VpnKey,
                            contentDescription = null,
                            tint = if (keyFileName != null) MijianColors.Accent else MijianColors.TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        TextButton(
                            onClick = {
                                pickKeyFile()?.let { choice ->
                                    keyFileBytes?.fill(0)
                                    keyFileName = choice.name
                                    keyFileBytes = choice.bytes
                                }
                            },
                            enabled = !busy,
                            shape = RoundedCornerShape(MijianDimens.Control)
                        ) {
                            Text(
                                keyFileName ?: "选择密钥文件",
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (keyFileName != null) {
                            IconButton(
                                onClick = {
                                    keyFileBytes?.fill(0)
                                    keyFileName = null
                                    keyFileBytes = null
                                },
                                enabled = !busy,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    MijianIcons.Delete,
                                    contentDescription = "移除密钥文件",
                                    tint = MijianColors.TextSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }

                    if (error != null) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            error,
                            color = MijianColors.Danger,
                            fontSize = 12.sp
                        )
                    }

                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = submit,
                        enabled = !busy && (password.isNotEmpty() || keyFileBytes != null),
                        modifier = Modifier.fillMaxWidth().height(42.dp),
                        shape = RoundedCornerShape(MijianDimens.Control)
                    ) {
                        if (busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(15.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("正在派生密钥…", fontSize = 14.sp)
                        } else {
                            Text("解锁", fontSize = 14.sp)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    TextButton(
                        onClick = onBack,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(MijianDimens.Control)
                    ) {
                        Text("返回", fontSize = 13.sp, color = MijianColors.TextSecondary)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Unlocked vault
// ---------------------------------------------------------------------------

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

    Row(Modifier.fillMaxSize()) {
        SidebarPane(
            snapshot = snapshot,
            source = source,
            selectedGroupId = selectedGroupId,
            onSelectGroup = {
                selectedGroupId = it
                selectedEntryId = null
            },
            syncStatus = syncStatus,
            onLock = onLock,
            onOpenOther = onOpenOther
        )
        VDivider()
        EntryListPane(
            entries = entries,
            selectedId = selected?.id,
            query = searchQuery,
            customIcons = snapshot.customIcons,
            onQueryChange = { searchQuery = it },
            onSelect = { selectedEntryId = it },
            onCreate = { creatingEntry = true }
        )
        VDivider()
        DetailPane(
            entry = selected,
            repository = repository,
            clipboard = clipboard,
            customIcons = snapshot.customIcons,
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

@Composable
private fun VDivider() {
    Box(Modifier.width(1.dp).fillMaxHeight().background(MijianColors.Divider))
}

@Composable
private fun SidebarPane(
    snapshot: VaultSnapshot,
    source: VaultSource,
    selectedGroupId: String?,
    onSelectGroup: (String?) -> Unit,
    syncStatus: String?,
    onLock: () -> Unit,
    onOpenOther: () -> Unit
) {
    Column(
        Modifier.width(228.dp).fillMaxHeight()
            .background(MijianColors.Sidebar)
            .padding(vertical = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppMark(size = 26)
            Spacer(Modifier.width(9.dp))
            Text(
                "密鉴",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MijianColors.TextPrimary
            )
        }

        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                if (source is VaultSource.Remote) MijianIcons.Cloud else MijianIcons.Lock,
                contentDescription = null,
                tint = MijianColors.TextSecondary,
                modifier = Modifier.size(12.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                if (source is VaultSource.Remote) "WebDAV" else "本地",
                fontSize = 11.sp,
                color = MijianColors.TextSecondary
            )
            Spacer(Modifier.weight(1f))
            Text(
                "${snapshot.entries.size}",
                fontSize = 11.sp,
                color = MijianColors.TextSecondary
            )
        }

        Spacer(Modifier.height(16.dp))
        Text(
            "分组",
            fontSize = 10.sp,
            color = MijianColors.TextSecondary,
            modifier = Modifier.padding(horizontal = 18.dp)
        )
        Spacer(Modifier.height(6.dp))

        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            item {
                GroupRow(
                    title = "全部条目",
                    count = snapshot.entries.size,
                    selected = selectedGroupId == null,
                    onClick = { onSelectGroup(null) }
                )
            }
            items(snapshot.groups) { group ->
                GroupRow(
                    title = group.title.ifBlank { "(未命名分组)" },
                    count = snapshot.entriesInGroup(group.id).size,
                    selected = selectedGroupId == group.id,
                    onClick = { onSelectGroup(group.id) }
                )
            }
        }

        syncStatus?.let { status ->
            Text(
                status,
                fontSize = 10.sp,
                color = MijianColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }

        HorizontalDivider(color = MijianColors.Divider, modifier = Modifier.padding(horizontal = 12.dp))
        SidebarAction("打开其他数据库", MijianIcons.Folder, onOpenOther)
        SidebarAction("锁定密码库", MijianIcons.LockOpen, onLock)
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun SidebarAction(label: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MijianColors.TextSecondary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, fontSize = 13.sp, color = MijianColors.TextPrimary)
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
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) MijianColors.AccentSoft else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            MijianIcons.Folder,
            contentDescription = null,
            tint = if (selected) MijianColors.Accent else MijianColors.TextSecondary,
            modifier = Modifier.size(15.dp)
        )
        Spacer(Modifier.width(9.dp))
        Text(
            title,
            fontSize = 13.sp,
            color = if (selected) MijianColors.Accent else MijianColors.TextPrimary,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            count.toString(),
            fontSize = 11.sp,
            color = MijianColors.TextSecondary
        )
    }
}

@Composable
private fun EntryListPane(
    entries: List<EntryItem>,
    selectedId: String?,
    query: String,
    customIcons: Map<String, ByteArray>,
    onQueryChange: (String) -> Unit,
    onSelect: (String) -> Unit,
    onCreate: () -> Unit
) {
    Column(
        Modifier.width(308.dp).fillMaxHeight().background(MijianColors.Surface)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text("搜索", fontSize = 13.sp) },
                leadingIcon = {
                    Icon(
                        MijianIcons.Search,
                        contentDescription = null,
                        tint = MijianColors.TextSecondary,
                        modifier = Modifier.size(17.dp)
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(MijianDimens.Control),
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            FilledIconButton(
                onClick = onCreate,
                shape = RoundedCornerShape(MijianDimens.Control),
                modifier = Modifier.size(44.dp)
            ) {
                Icon(MijianIcons.Add, contentDescription = "新建条目", modifier = Modifier.size(19.dp))
            }
        }

        HorizontalDivider(color = MijianColors.Divider)

        if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        MijianIcons.Search,
                        contentDescription = null,
                        tint = MijianColors.Divider,
                        modifier = Modifier.size(30.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (query.isBlank()) "没有条目" else "没有匹配的条目",
                        fontSize = 12.sp,
                        color = MijianColors.TextSecondary
                    )
                }
            }
            return@Column
        }

        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 6.dp)) {
            items(entries) { entry ->
                EntryRow(
                    entry = entry,
                    selected = entry.id == selectedId,
                    customIcons = customIcons,
                    onClick = { onSelect(entry.id) }
                )
            }
        }
    }
}

@Composable
private fun EntryRow(
    entry: EntryItem,
    selected: Boolean,
    customIcons: Map<String, ByteArray>,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) MijianColors.AccentSoft else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        EntryBadge(
            entry = entry,
            background = if (selected) MijianColors.Surface else MijianColors.IconTile,
            size = 34,
            customIcons = customIcons
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry.title.ifBlank { "(无标题)" },
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = MijianColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                entry.username.ifBlank { "—" },
                fontSize = 11.5.sp,
                color = MijianColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (entry.isExpired) {
            Box(
                Modifier.size(6.dp).clip(RoundedCornerShape(3.dp)).background(MijianColors.Danger)
            )
        }
    }
}

@Composable
private fun EntryBadge(
    entry: EntryItem,
    background: Color,
    size: Int,
    customIcons: Map<String, ByteArray>
) {
    val customBytes = entry.customIconId?.let { customIcons[it] }
    val customBitmap = remember(entry.customIconId, customBytes) {
        customBytes?.let { bytes ->
            runCatching {
                org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap()
            }.getOrNull()
        }
    }

    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(RoundedCornerShape((size * 0.28f).dp))
            .background(background),
        contentAlignment = Alignment.Center
    ) {
        when {
            // A custom icon always wins: the user picked it deliberately.
            customBitmap != null -> Image(
                bitmap = customBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            else -> {
                val vector = entryIconVector(entry.standardIconId)
                if (vector != null) {
                    Icon(
                        vector,
                        contentDescription = null,
                        tint = MijianColors.Accent,
                        modifier = Modifier.size((size * 0.52f).dp)
                    )
                } else {
                    Text(
                        entry.title.trim().take(1).uppercase().ifBlank { "?" },
                        fontSize = (size * 0.42f).sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MijianColors.Accent
                    )
                }
            }
        }
    }
}

/**
 * KeePass stores a numeric icon id (0..68) per entry. Only the classes that are
 * visually distinguishable from each other are mapped; the rest fall back to a
 * letter tile, because rendering the same key glyph for every entry tells the
 * user nothing.
 */
private fun entryIconVector(standardIconId: Int): ImageVector? = when (standardIconId) {
    1, 8, 12, 16, 35 -> MijianIcons.Globe
    19, 25, 40 -> MijianIcons.Email
    3, 18, 23, 30 -> MijianIcons.Computer
    36 -> MijianIcons.Archive
    39 -> MijianIcons.Schedule
    7, 22, 44 -> MijianIcons.Notes
    48, 49, 50 -> MijianIcons.Folder
    51 -> MijianIcons.LockOpen
    52 -> MijianIcons.Lock
    61 -> MijianIcons.Star
    37, 66 -> MijianIcons.Paid
    else -> null
}

@Composable
private fun DetailPane(
    entry: EntryItem?,
    repository: VaultRepositoryImpl,
    clipboard: ClipboardService,
    customIcons: Map<String, ByteArray>,
    modifier: Modifier,
    onEdit: (EntryItem) -> Unit,
    onDelete: (EntryItem) -> Unit
) {
    if (entry == null) {
        Box(modifier.fillMaxHeight().background(MijianColors.Background), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    MijianIcons.Lock,
                    contentDescription = null,
                    tint = MijianColors.Divider,
                    modifier = Modifier.size(34.dp)
                )
                Spacer(Modifier.height(10.dp))
                Text("选择一个条目查看详情", fontSize = 12.sp, color = MijianColors.TextSecondary)
            }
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
            title = { Text("删除条目", fontSize = 17.sp) },
            text = { Text("确定删除「${entry.title.ifBlank { "(无标题)" }}」？此操作不可撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete(entry)
                }) { Text("删除", color = MijianColors.Danger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("取消") }
            }
        )
    }

    Column(
        modifier.fillMaxHeight()
            .background(MijianColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 24.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EntryBadge(
                entry = entry,
                background = MijianColors.Surface,
                size = 44,
                customIcons = customIcons
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    entry.title.ifBlank { "(无标题)" },
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MijianColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        entry.username.ifBlank { "未填写用户名" },
                        fontSize = 12.sp,
                        color = MijianColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (entry.isExpired) {
                        Spacer(Modifier.width(8.dp))
                        Text("已过期", fontSize = 11.sp, color = MijianColors.Danger)
                    }
                }
            }
            IconAction(MijianIcons.Edit, "编辑", MijianColors.TextSecondary) { onEdit(entry) }
            IconAction(MijianIcons.Delete, "删除", MijianColors.Danger) { confirmDelete = true }
        }

        Spacer(Modifier.height(20.dp))

        Card(
            shape = RoundedCornerShape(MijianDimens.Card),
            colors = CardDefaults.cardColors(containerColor = MijianColors.Surface),
            border = androidx.compose.foundation.BorderStroke(1.dp, MijianColors.Divider),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(vertical = 4.dp)) {
                DetailRow(
                    icon = MijianIcons.Person,
                    label = "用户名",
                    value = entry.username.ifBlank { "—" },
                    onCopy = if (entry.username.isNotBlank()) {
                        {
                            clipboard.copySensitive(entry.username)
                            copiedHint = "已复制用户名"
                        }
                    } else null
                )
                HorizontalDivider(color = MijianColors.Divider, modifier = Modifier.padding(horizontal = 14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        MijianIcons.Lock,
                        contentDescription = null,
                        tint = MijianColors.TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("密码", fontSize = 11.sp, color = MijianColors.TextSecondary)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            password ?: "••••••••••",
                            fontSize = 13.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MijianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = {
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
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            if (password == null) MijianIcons.Visibility else MijianIcons.VisibilityOff,
                            contentDescription = null,
                            tint = MijianColors.TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(
                        onClick = {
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
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            MijianIcons.ContentCopy,
                            contentDescription = "复制密码",
                            tint = MijianColors.TextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
                HorizontalDivider(color = MijianColors.Divider, modifier = Modifier.padding(horizontal = 14.dp))
                DetailRow(
                    icon = MijianIcons.Link,
                    label = "网址",
                    value = entry.url.ifBlank { "—" },
                    onCopy = if (entry.url.isNotBlank()) {
                        {
                            clipboard.copySensitive(entry.url)
                            copiedHint = "已复制网址"
                        }
                    } else null
                )
            }
        }

        copiedHint?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, fontSize = 11.sp, color = MijianColors.Accent)
        }

        if (entry.notes.isNotBlank()) {
            Spacer(Modifier.height(14.dp))
            Card(
                shape = RoundedCornerShape(MijianDimens.Card),
                colors = CardDefaults.cardColors(containerColor = MijianColors.Surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MijianColors.Divider),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            MijianIcons.Notes,
                            contentDescription = null,
                            tint = MijianColors.TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("备注", fontSize = 11.sp, color = MijianColors.TextSecondary)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(entry.notes, fontSize = 13.sp, color = MijianColors.TextPrimary)
                }
            }
        }

        if (entry.tags.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                entry.tags.forEach { tag ->
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(MijianColors.AccentSoft)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(tag, fontSize = 11.sp, color = MijianColors.Accent)
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun IconAction(
    icon: ImageVector,
    description: String,
    tint: Color,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, modifier = Modifier.size(34.dp)) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(17.dp))
    }
}

@Composable
private fun DetailRow(
    icon: ImageVector,
    label: String,
    value: String,
    onCopy: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MijianColors.TextSecondary,
            modifier = Modifier.size(15.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 11.sp, color = MijianColors.TextSecondary)
            Spacer(Modifier.height(2.dp))
            Text(
                value,
                fontSize = 13.5.sp,
                color = MijianColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (onCopy != null) {
            IconButton(onClick = onCopy, modifier = Modifier.size(32.dp)) {
                Icon(
                    MijianIcons.ContentCopy,
                    contentDescription = "复制$label",
                    tint = MijianColors.TextSecondary,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Create / edit form
// ---------------------------------------------------------------------------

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
    var showGenerator by remember { mutableStateOf(false) }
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

    if (showGenerator) {
        PasswordGeneratorDialog(
            onDismiss = { showGenerator = false },
            onUse = { generated ->
                password = generated
                showGenerator = false
            }
        )
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 620.dp)
                .fillMaxHeight()
                .padding(horizontal = 28.dp, vertical = 24.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onCancel, enabled = !saving, modifier = Modifier.size(32.dp)) {
                    Icon(
                        MijianIcons.ArrowBack,
                        contentDescription = "返回",
                        tint = MijianColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    if (isNew) "新建条目" else "编辑条目",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MijianColors.TextPrimary
                )
                Spacer(Modifier.weight(1f))
                Text(
                    if (isRemote) "保存后同步到 WebDAV" else "保存到本地数据库",
                    fontSize = 11.sp,
                    color = MijianColors.TextSecondary
                )
            }

            Spacer(Modifier.height(18.dp))

            Column(
                Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Card(
                    shape = RoundedCornerShape(MijianDimens.Card),
                    colors = CardDefaults.cardColors(containerColor = MijianColors.Surface),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MijianColors.Divider),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it },
                            label = { Text("标题", fontSize = 13.sp) },
                            singleLine = true,
                            enabled = !saving,
                            shape = RoundedCornerShape(MijianDimens.Control),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("用户名", fontSize = 13.sp) },
                            singleLine = true,
                            enabled = !saving,
                            shape = RoundedCornerShape(MijianDimens.Control),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = {
                                    Text(
                                        if (loadingPassword) "密码（读取中…）" else "密码",
                                        fontSize = 13.sp
                                    )
                                },
                                singleLine = true,
                                enabled = !saving && !loadingPassword,
                                visualTransformation = PasswordVisualTransformation(),
                                shape = RoundedCornerShape(MijianDimens.Control),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            TextButton(
                                onClick = { showGenerator = true },
                                enabled = !saving && !loadingPassword,
                                shape = RoundedCornerShape(MijianDimens.Control)
                            ) { Text("生成", fontSize = 13.sp) }
                        }
                        OutlinedTextField(
                            value = url,
                            onValueChange = { url = it },
                            label = { Text("网址", fontSize = 13.sp) },
                            singleLine = true,
                            enabled = !saving,
                            shape = RoundedCornerShape(MijianDimens.Control),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = notes,
                            onValueChange = { notes = it },
                            label = { Text("备注", fontSize = 13.sp) },
                            enabled = !saving,
                            minLines = 3,
                            shape = RoundedCornerShape(MijianDimens.Control),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Card(
                    shape = RoundedCornerShape(MijianDimens.Card),
                    colors = CardDefaults.cardColors(containerColor = MijianColors.Surface),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MijianColors.Divider),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            MijianIcons.Folder,
                            contentDescription = null,
                            tint = MijianColors.TextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("分组", fontSize = 13.sp, color = MijianColors.TextPrimary)
                        Spacer(Modifier.weight(1f))
                        Box {
                            TextButton(
                                onClick = { groupMenuOpen = true },
                                enabled = !saving,
                                shape = RoundedCornerShape(MijianDimens.Control)
                            ) {
                                Text(groupTitle(snapshot, groupId), fontSize = 13.sp)
                            }
                            DropdownMenu(
                                expanded = groupMenuOpen,
                                onDismissRequest = { groupMenuOpen = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("根分组", fontSize = 13.sp) },
                                    onClick = {
                                        groupId = null
                                        groupMenuOpen = false
                                    }
                                )
                                snapshot.groups.forEach { group ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                group.title.ifBlank { "(未命名分组)" },
                                                fontSize = 13.sp
                                            )
                                        },
                                        onClick = {
                                            groupId = group.id
                                            groupMenuOpen = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                if (!isNew) {
                    Text(
                        "自定义字段保持原样，不会因本次编辑丢失。",
                        fontSize = 11.sp,
                        color = MijianColors.TextSecondary
                    )
                }
            }

            error?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, color = MijianColors.Danger, fontSize = 12.sp)
            }

            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = onCancel,
                    enabled = !saving,
                    shape = RoundedCornerShape(MijianDimens.Control)
                ) { Text("取消", fontSize = 13.sp) }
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
                    enabled = !saving && !loadingPassword && title.isNotBlank(),
                    shape = RoundedCornerShape(MijianDimens.Control),
                    modifier = Modifier.height(40.dp)
                ) {
                    Text(if (saving) "保存中…" else "保存", fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/**
 * Configurable generator, mirroring the Android sheet: preview with a reroll,
 * live strength/entropy, length slider and per-class toggles.
 */
@Composable
private fun PasswordGeneratorDialog(
    onDismiss: () -> Unit,
    onUse: (String) -> Unit
) {
    var options by remember { mutableStateOf(PasswordGenerator.Options()) }
    var seed by remember { mutableIntStateOf(0) }
    val password = remember(options, seed) { PasswordGenerator.generate(options) }
    val strength = PasswordGenerator.strengthLabel(options)
    val entropy = PasswordGenerator.entropyBits(options).roundToInt()
    val progress = PasswordGenerator.strengthProgress(options)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("生成密码", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                Modifier.width(400.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(MijianDimens.Control))
                        .background(MijianColors.Background)
                        .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        password,
                        fontSize = 12.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MijianColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { seed++ }, modifier = Modifier.size(28.dp)) {
                        Icon(
                            MijianIcons.Refresh,
                            contentDescription = "重新生成",
                            tint = MijianColors.Accent,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "$strength · $entropy 位熵",
                        fontSize = 11.sp,
                        color = MijianColors.Accent
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${options.length} 位",
                        fontSize = 11.sp,
                        color = MijianColors.TextSecondary
                    )
                }

                Box(
                    Modifier.fillMaxWidth().height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MijianColors.Divider)
                ) {
                    Box(
                        Modifier.fillMaxWidth(progress).height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MijianColors.Accent)
                    )
                }

                Slider(
                    value = options.length.toFloat(),
                    onValueChange = { options = options.copy(length = it.roundToInt()) },
                    valueRange = 8f..64f,
                    steps = 55,
                    modifier = Modifier.height(30.dp)
                )

                HorizontalDivider(color = MijianColors.Divider)

                GeneratorOptionRow("大写字母", "A-Z", options.useUpper) {
                    options = options.copy(useUpper = it)
                }
                GeneratorOptionRow("小写字母", "a-z", options.useLower) {
                    options = options.copy(useLower = it)
                }
                GeneratorOptionRow("数字", "0-9", options.useDigits) {
                    options = options.copy(useDigits = it)
                }
                GeneratorOptionRow("特殊符号", "!@#\$%^&*", options.useSymbols) {
                    options = options.copy(useSymbols = it)
                }
                GeneratorOptionRow("排除易混淆字符", "I l 1 O 0 o", options.avoidAmbiguous) {
                    options = options.copy(avoidAmbiguous = it)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onUse(password) }) { Text("使用此密码") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun GeneratorOptionRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 12.5.sp, color = MijianColors.TextPrimary)
            Text(subtitle, fontSize = 10.sp, color = MijianColors.TextSecondary)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun groupTitle(snapshot: VaultSnapshot, groupId: String?): String =
    if (groupId == null) {
        "根分组"
    } else {
        snapshot.groupById(groupId)?.title?.ifBlank { "(未命名分组)" } ?: "根分组"
    }
