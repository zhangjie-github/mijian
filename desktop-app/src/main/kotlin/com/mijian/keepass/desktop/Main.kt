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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.platform.LocalTextInputService
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.EditCommand
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.ImeOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.PlatformTextInputService
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TextInputService
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.mijian.keepass.core.security.PasswordGenerator
import com.mijian.keepass.core.vault.CustomFieldValidator
import com.mijian.keepass.core.vault.DatabaseRef
import com.mijian.keepass.core.vault.EntryDraft
import com.mijian.keepass.core.vault.EntryItem
import com.mijian.keepass.core.vault.EntrySortOrder
import com.mijian.keepass.core.vault.FieldDraft
import com.mijian.keepass.core.vault.GroupItem
import com.mijian.keepass.core.vault.GroupTreeNode
import com.mijian.keepass.core.vault.TotpCode
import com.mijian.keepass.core.vault.UnlockCredential
import com.mijian.keepass.core.vault.VaultRepositoryImpl
import com.mijian.keepass.core.vault.VaultSnapshot
import com.mijian.keepass.core.vault.searchFuzzy
import com.mijian.keepass.core.vault.sortedByOrder
import com.mijian.keepass.core.webdav.SyncBaseline
import com.mijian.keepass.core.webdav.SyncDirection
import com.mijian.keepass.core.webdav.SyncOutcome
import com.mijian.keepass.core.webdav.WebDavClient
import com.mijian.keepass.core.webdav.WebDavConfig
import com.mijian.keepass.core.webdav.WebDavSyncService
import com.mijian.keepass.platform.desktop.ClipboardService
import com.mijian.keepass.platform.desktop.DesktopPaths
import com.mijian.keepass.platform.desktop.ImeController
import com.mijian.keepass.platform.desktop.RecentFilesStore
import com.mijian.keepass.platform.desktop.WebDavSettingsStore
import com.mijian.keepass.platform.desktop.WebDavSyncStateStore
import com.mijian.keepass.platform.desktop.pickKdbxFile
import com.mijian.keepass.platform.desktop.pickKeyFile
import com.mijian.keepass.platform.desktop.restoreRemote
import com.mijian.keepass.vault.kdbx.KdbxVaultEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Where the open database came from. Remote sources are uploaded back after
 * every save with ETag/Last-Modified conflict protection.
 */
private sealed interface VaultSource {
    val file: File

    data class Local(override val file: File) : VaultSource

    data class Remote(
        override val file: File,
        val config: WebDavConfig,
        val baseline: SyncBaseline? = null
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

/**
 * Reopens whatever was selected last time.
 *
 * A WebDAV working copy wins when it is the most recent choice, provided its
 * connection settings are still usable — the password only comes from the
 * DPAPI-protected settings store, never from the recent marker. Anything
 * missing or undecryptable falls back to the last local database.
 */
private fun restoreLastDatabase(recents: RecentFilesStore): Screen? {
    restoreRemote(recents, WebDavSettingsStore(), WebDavSyncStateStore())?.let { restorable ->
        return Screen.Unlock(
            VaultSource.Remote(restorable.file, restorable.config, restorable.baseline)
        )
    }
    return recents.lastOpened()?.let { Screen.Unlock(VaultSource.Local(it)) }
}

fun main(args: Array<String>) = application {
    val repository = remember {
        VaultRepositoryImpl(KdbxVaultEngine(DesktopPaths.cacheDir))
    }
    val webDavClient = remember { WebDavClient() }
    val webDavSyncService = remember { WebDavSyncService(webDavClient) }
    val syncStateStore = remember { WebDavSyncStateStore() }
    val clipboard = remember { ClipboardService() }
    val recents = remember { RecentFilesStore() }
    var screen by remember {
        mutableStateOf<Screen>(
            args.firstOrNull()
                ?.let(::File)
                ?.takeIf { it.isFile }
                ?.let { Screen.Unlock(VaultSource.Local(it)) }
                // No explicit argument: reopen the database chosen last time,
                // local or WebDAV (a missing copy falls through to the start page).
                ?: restoreLastDatabase(recents)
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
        when (source) {
            // Either kind of database becomes the default for the next start.
            is VaultSource.Local -> recents.remember(source.file)
            is VaultSource.Remote -> recents.rememberRemote(
                file = source.file,
                serverUrl = source.config.serverUrl,
                remotePath = source.config.remotePath,
                username = source.config.username
            )
        }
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
        CompositionLocalProvider(LocalDesktopWindow provides window) {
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
                        onOpenFile = { file, config, baseline ->
                            open(VaultSource.Remote(file, config, baseline))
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
                        syncService = webDavSyncService,
                        syncStateStore = syncStateStore,
                        clipboard = clipboard,
                        onSnapshotChange = { updated, updatedSource ->
                            screen = Screen.Unlocked(updated, updatedSource)
                        },
                        onRequireReunlock = { updatedSource ->
                            screen = Screen.Unlock(updatedSource)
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
}

internal val LocalDesktopWindow = compositionLocalOf<java.awt.Window?> { null }

/**
 * Suppresses OS-level CJK IME while the enclosed text field holds active input
 * focus so users can type English passwords directly without switching input
 * methods. Automatically restores normal IME on blur or disposal.
 */
@Composable
internal fun EnglishImeField(
    content: @Composable () -> Unit
) {
    val window = LocalDesktopWindow.current
    val activeHandle = remember { mutableStateOf<AutoCloseable?>(null) }

    val noImeService = remember(window) {
        TextInputService(
            object : PlatformTextInputService {
                override fun startInput(
                    value: TextFieldValue,
                    imeOptions: ImeOptions,
                    onEditCommand: (List<EditCommand>) -> Unit,
                    onImeActionPerformed: (ImeAction) -> Unit
                ) {
                    if (window != null && activeHandle.value == null) {
                        activeHandle.value = ImeController.acquireDisableIme(window)
                    } else if (window != null) {
                        ImeController.enforceIfDisabled(window)
                    }
                }

                override fun stopInput() {
                    activeHandle.value?.close()
                    activeHandle.value = null
                }

                override fun showSoftwareKeyboard() = Unit
                override fun hideSoftwareKeyboard() = Unit
                override fun updateState(oldValue: TextFieldValue?, newValue: TextFieldValue) = Unit
            }
        )
    }

    DisposableEffect(window) {
        onDispose {
            activeHandle.value?.close()
            activeHandle.value = null
        }
    }

    @Suppress("DEPRECATION")
    CompositionLocalProvider(LocalTextInputService provides noImeService) {
        content()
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
            .clip(RoundedCornerShape((size * 0.225f).dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF3B82F6),
                        Color(0xFF5A5FF0),
                        Color(0xFF7C4DFF)
                    )
                )
            )
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.17f), Color.Transparent),
                        center = Offset(this.size.width * 0.22f, this.size.height * 0.16f),
                        radius = this.size.maxDimension * 0.72f
                    )
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Image(
            imageVector = MijianIcons.LogoForeground,
            contentDescription = "密鉴",
            modifier = Modifier.size(size.dp)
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
    var passwordVisible by remember { mutableStateOf(false) }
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
                    EnglishImeField {
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = ImeController.filterAsciiPassword(it) },
                            label = { Text("主密码", fontSize = 13.sp) },
                            placeholder = { Text("仅支持英文，无需切换输入法", fontSize = 12.sp) },
                            singleLine = true,
                            enabled = !busy,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                autoCorrectEnabled = false
                            ),
                            visualTransformation = if (passwordVisible) VisualTransformation.None
                            else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(
                                    onClick = { passwordVisible = !passwordVisible },
                                    enabled = !busy,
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
                            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester)
                        )
                    }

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
    syncService: WebDavSyncService,
    syncStateStore: WebDavSyncStateStore,
    clipboard: ClipboardService,
    onSnapshotChange: (VaultSnapshot, VaultSource) -> Unit,
    onRequireReunlock: (VaultSource) -> Unit,
    onLock: () -> Unit,
    onOpenOther: () -> Unit
) {
    var selectedGroupId by remember { mutableStateOf<String?>(null) }
    var selectedEntryId by remember { mutableStateOf<String?>(null) }
    var editingEntryId by remember { mutableStateOf<String?>(null) }
    var creatingEntry by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var sortOrder by remember { mutableStateOf(EntrySortOrder.TITLE_ASC) }
    var syncStatus by remember { mutableStateOf<String?>(null) }
    var syncConflict by remember { mutableStateOf<SyncOutcome.Conflict?>(null) }
    var syncBusy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val entries = remember(snapshot, selectedGroupId, searchQuery, sortOrder) {
        snapshot.entriesInGroup(selectedGroupId)
            .searchFuzzy(searchQuery, fallbackOrder = sortOrder)
    }
    val selected = entries.firstOrNull { it.id == selectedEntryId }

    val editing = editingEntryId?.let { id ->
        snapshot.entries.firstOrNull { it.id == id }
    }

    suspend fun runRemoteSync(
        targetSource: VaultSource,
        latestSnapshot: VaultSnapshot,
        direction: SyncDirection
    ) {
        if (targetSource !is VaultSource.Remote) {
            syncStatus = "已保存到本地"
            onSnapshotChange(latestSnapshot, targetSource)
            return
        }
        syncBusy = true
        syncConflict = null
        syncStatus = when (direction) {
            SyncDirection.DOWNLOAD -> "正在从 WebDAV 下载…"
            SyncDirection.AUTO -> "正在同步 WebDAV…"
            else -> "正在上传到 WebDAV…"
        }
        try {
            val baseline = targetSource.baseline
                ?: syncStateStore.load(targetSource.config.fullUrl)
            val outcome = withContext(Dispatchers.IO) {
                syncService.sync(
                    config = targetSource.config,
                    localFile = targetSource.file,
                    direction = direction,
                    baseline = baseline,
                    conflictDirectory = targetSource.file.parentFile ?: DesktopPaths.cacheDir,
                    beforeLocalReplace = {
                        runBlocking { repository.lock() }
                    }
                )
            }
            when (outcome) {
                is SyncOutcome.Uploaded -> {
                    syncStateStore.save(targetSource.config.fullUrl, outcome.baseline)
                    val updatedSource = targetSource.copy(baseline = outcome.baseline)
                    syncStatus = "已同步到 WebDAV"
                    onSnapshotChange(latestSnapshot, updatedSource)
                }
                is SyncOutcome.UpToDate -> {
                    syncStateStore.save(targetSource.config.fullUrl, outcome.baseline)
                    val updatedSource = targetSource.copy(baseline = outcome.baseline)
                    syncStatus = outcome.message
                    onSnapshotChange(latestSnapshot, updatedSource)
                }
                is SyncOutcome.Downloaded -> {
                    syncStateStore.save(targetSource.config.fullUrl, outcome.baseline)
                    val updatedSource = targetSource.copy(baseline = outcome.baseline)
                    onRequireReunlock(updatedSource)
                }
                is SyncOutcome.Conflict -> {
                    syncConflict = outcome
                    syncStatus = outcome.message
                    onSnapshotChange(latestSnapshot, targetSource)
                }
            }
        } catch (t: Throwable) {
            syncStatus = "已保存到本地，同步失败：${t.message}"
            onSnapshotChange(latestSnapshot, targetSource)
        } finally {
            syncBusy = false
        }
    }

    fun reloadSnapshotAndSync() {
        scope.launch {
            val updated = withContext(Dispatchers.IO) { repository.snapshot() }
            onSnapshotChange(updated, source)
            runRemoteSync(source, updated, SyncDirection.UPLOAD)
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
                reloadSnapshotAndSync()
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
                reloadSnapshotAndSync()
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
            onCreateGroup = { parentId, title ->
                scope.launch {
                    try {
                        val created = withContext(Dispatchers.IO) {
                            repository.createGroup(parentId, title)
                        }
                        selectedGroupId = created.id
                        selectedEntryId = null
                        val updated = withContext(Dispatchers.IO) { repository.snapshot() }
                        onSnapshotChange(updated, source)
                        runRemoteSync(source, updated, SyncDirection.UPLOAD)
                    } catch (t: Throwable) {
                        syncStatus = "新建分组失败：${t.message}"
                    }
                }
            },
            onRenameGroup = { group, newTitle ->
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            repository.renameGroup(group.id, newTitle)
                        }
                        val updated = withContext(Dispatchers.IO) { repository.snapshot() }
                        onSnapshotChange(updated, source)
                        runRemoteSync(source, updated, SyncDirection.UPLOAD)
                    } catch (t: Throwable) {
                        syncStatus = "重命名失败：${t.message}"
                    }
                }
            },
            onDeleteGroup = { group, moveEntriesToParent ->
                scope.launch {
                    try {
                        val removedIds = if (moveEntriesToParent) {
                            setOf(group.id)
                        } else {
                            snapshot.groupIdsIncluding(group.id)
                        }
                        withContext(Dispatchers.IO) {
                            repository.deleteGroup(group.id, moveEntriesToParent)
                        }
                        if (selectedGroupId in removedIds) {
                            selectedGroupId = if (moveEntriesToParent) {
                                group.parentId?.takeUnless { snapshot.isRootGroup(it) }
                            } else {
                                null
                            }
                            selectedEntryId = null
                        }
                        val updated = withContext(Dispatchers.IO) { repository.snapshot() }
                        onSnapshotChange(updated, source)
                        runRemoteSync(source, updated, SyncDirection.UPLOAD)
                    } catch (t: Throwable) {
                        syncStatus = "删除分组失败：${t.message}"
                    }
                }
            },
            syncStatus = syncStatus,
            syncConflict = syncConflict,
            syncBusy = syncBusy,
            onSyncNow = {
                scope.launch { runRemoteSync(source, snapshot, SyncDirection.AUTO) }
            },
            onForceUpload = {
                scope.launch { runRemoteSync(source, snapshot, SyncDirection.FORCE_UPLOAD) }
            },
            onDownloadRemote = {
                scope.launch { runRemoteSync(source, snapshot, SyncDirection.DOWNLOAD) }
            },
            onLock = onLock,
            onOpenOther = onOpenOther
        )
        VDivider()
        EntryListPane(
            entries = entries,
            snapshot = snapshot,
            selectedId = selected?.id,
            query = searchQuery,
            sortOrder = sortOrder,
            customIcons = snapshot.customIcons,
            onQueryChange = { searchQuery = it },
            onSortOrderChange = { sortOrder = it },
            onSelect = { selectedEntryId = it },
            onCreate = { creatingEntry = true },
            onMoveEntries = { entryIds, targetGroupId ->
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            repository.moveEntries(entryIds, targetGroupId)
                        }
                        val updated = withContext(Dispatchers.IO) { repository.snapshot() }
                        onSnapshotChange(updated, source)
                        runRemoteSync(source, updated, SyncDirection.UPLOAD)
                    } catch (t: Throwable) {
                        syncStatus = "移动条目失败：${t.message}"
                    }
                }
            }
        )
        VDivider()
        DetailPane(
            entry = selected,
            snapshot = snapshot,
            repository = repository,
            clipboard = clipboard,
            modifier = Modifier.weight(1f),
            onEdit = { entry -> editingEntryId = entry.id },
            onMoveToGroup = { entry, targetGroupId ->
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            repository.moveEntries(listOf(entry.id), targetGroupId)
                        }
                        val updated = withContext(Dispatchers.IO) { repository.snapshot() }
                        onSnapshotChange(updated, source)
                        runRemoteSync(source, updated, SyncDirection.UPLOAD)
                    } catch (t: Throwable) {
                        syncStatus = "移动分组失败：${t.message}"
                    }
                }
            },
            onDelete = { entry ->
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { repository.deleteEntry(entry.id) }
                        selectedEntryId = null
                        val updated = withContext(Dispatchers.IO) { repository.snapshot() }
                        onSnapshotChange(updated, source)
                        runRemoteSync(source, updated, SyncDirection.UPLOAD)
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
    onCreateGroup: (parentId: String?, title: String) -> Unit,
    onRenameGroup: (GroupItem, String) -> Unit,
    onDeleteGroup: (GroupItem, moveEntriesToParent: Boolean) -> Unit,
    syncStatus: String?,
    syncConflict: SyncOutcome.Conflict?,
    syncBusy: Boolean,
    onSyncNow: () -> Unit,
    onForceUpload: () -> Unit,
    onDownloadRemote: () -> Unit,
    onLock: () -> Unit,
    onOpenOther: () -> Unit
) {
    var creatingGroup by remember { mutableStateOf(false) }
    var newGroupName by remember { mutableStateOf("") }
    var newGroupParentId by remember { mutableStateOf<String?>(null) }
    var parentMenuOpen by remember { mutableStateOf(false) }

    var renamingGroup by remember { mutableStateOf<GroupItem?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deletingGroup by remember { mutableStateOf<GroupItem?>(null) }
    var collapsedGroupIds by remember { mutableStateOf(setOf<String>()) }

    val orderedNodes = remember(snapshot) { snapshot.orderedTreeGroups() }
    val groupById = remember(snapshot) { snapshot.groups.associateBy { it.id } }
    val visibleNodes = remember(orderedNodes, collapsedGroupIds) {
        orderedNodes.filter { node ->
            var ancestorId = node.group.parentId
            var hidden = false
            val seen = HashSet<String>()
            while (ancestorId != null && seen.add(ancestorId)) {
                if (ancestorId in collapsedGroupIds) {
                    hidden = true
                    break
                }
                ancestorId = groupById[ancestorId]?.parentId
            }
            !hidden
        }
    }

    if (creatingGroup) {
        AlertDialog(
            onDismissRequest = { creatingGroup = false },
            title = { Text("新建分组", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newGroupName,
                        onValueChange = { newGroupName = it },
                        label = { Text("分组名称", fontSize = 13.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(MijianDimens.Control),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("上级分组", fontSize = 12.sp, color = MijianColors.TextSecondary)
                        Spacer(Modifier.weight(1f))
                        Box {
                            TextButton(onClick = { parentMenuOpen = true }) {
                                Text(groupTitle(snapshot, newGroupParentId), fontSize = 12.sp)
                            }
                            DropdownMenu(
                                expanded = parentMenuOpen,
                                onDismissRequest = { parentMenuOpen = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("根分组", fontSize = 12.sp) },
                                    onClick = {
                                        newGroupParentId = null
                                        parentMenuOpen = false
                                    }
                                )
                                orderedNodes.forEach { node ->
                                    DropdownMenuItem(
                                        text = { Text(indentedGroupLabel(node), fontSize = 12.sp) },
                                        onClick = {
                                            newGroupParentId = node.group.id
                                            parentMenuOpen = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = newGroupName.isNotBlank(),
                    onClick = {
                        val title = newGroupName.trim()
                        val parent = newGroupParentId
                        if (parent != null) {
                            collapsedGroupIds = collapsedGroupIds - parent
                        }
                        creatingGroup = false
                        newGroupName = ""
                        onCreateGroup(parent, title)
                    }
                ) { Text("创建") }
            },
            dismissButton = {
                TextButton(onClick = { creatingGroup = false }) { Text("取消") }
            }
        )
    }

    renamingGroup?.let { group ->
        AlertDialog(
            onDismissRequest = { renamingGroup = null },
            title = { Text("重命名分组", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("新名称", fontSize = 13.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(MijianDimens.Control),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameText.isNotBlank(),
                    onClick = {
                        val next = renameText.trim()
                        renamingGroup = null
                        onRenameGroup(group, next)
                    }
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { renamingGroup = null }) { Text("取消") }
            }
        )
    }

    deletingGroup?.let { group ->
        val name = group.title.ifBlank { "(未命名分组)" }
        val count = snapshot.entriesInGroup(group.id).size
        val hasChildren = snapshot.childGroupsOf(group.id).isNotEmpty()
        val hasContents = count > 0 || hasChildren
        AlertDialog(
            onDismissRequest = { deletingGroup = null },
            title = { Text("删除分组「$name」", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                if (!hasContents) {
                    Text("确定删除空分组「$name」？此操作不可撤销。", fontSize = 13.sp)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            buildString {
                                append("该分组下有 ")
                                if (count > 0) append("$count 个条目")
                                if (count > 0 && hasChildren) append("和")
                                if (hasChildren) append("子分组")
                                append("，请选择删除方式：")
                            },
                            fontSize = 13.sp,
                            color = MijianColors.TextSecondary
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MijianColors.AccentSoft)
                                .border(1.dp, MijianColors.Accent.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                                .clickable {
                                    deletingGroup = null
                                    onDeleteGroup(group, true)
                                }
                                .padding(12.dp)
                        ) {
                            Text(
                                "仅删除分组（推荐）",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MijianColors.Accent
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "保留所有条目与子分组，自动移至上级分组",
                                fontSize = 11.5.sp,
                                color = MijianColors.TextSecondary
                            )
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MijianColors.Danger.copy(alpha = 0.06f))
                                .border(1.dp, MijianColors.Danger.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                .clickable {
                                    deletingGroup = null
                                    onDeleteGroup(group, false)
                                }
                                .padding(12.dp)
                        ) {
                            Text(
                                "连同条目一并删除",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MijianColors.Danger
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "永久删除该分组及其下全部条目与子分组，不可撤销",
                                fontSize = 11.5.sp,
                                color = MijianColors.TextSecondary
                            )
                        }
                    }
                }
            },
            confirmButton = {
                if (!hasContents) {
                    TextButton(onClick = {
                        deletingGroup = null
                        onDeleteGroup(group, false)
                    }) { Text("删除", color = MijianColors.Danger) }
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingGroup = null }) { Text("取消") }
            }
        )
    }

    Column(
        Modifier.width(240.dp).fillMaxHeight()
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

        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "分组",
                fontSize = 10.sp,
                color = MijianColors.TextSecondary,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    newGroupName = ""
                    newGroupParentId = selectedGroupId?.takeUnless { snapshot.isRootGroup(it) }
                    creatingGroup = true
                },
                modifier = Modifier.size(24.dp)
            ) {
                Icon(
                    MijianIcons.CreateNewFolder,
                    contentDescription = "新建分组",
                    tint = MijianColors.TextSecondary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
        Spacer(Modifier.height(4.dp))

        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            item {
                GroupRow(
                    title = "全部条目",
                    count = snapshot.entries.size,
                    depth = 0,
                    hasChildren = false,
                    expanded = false,
                    selected = selectedGroupId == null,
                    editable = false,
                    onClick = { onSelectGroup(null) },
                    onToggleExpand = {},
                    onCreateChild = {},
                    onRename = {},
                    onDelete = {}
                )
            }
            items(visibleNodes, key = { it.group.id }) { node ->
                val group = node.group
                val expanded = group.id !in collapsedGroupIds
                GroupRow(
                    title = group.title.ifBlank { "(未命名分组)" },
                    count = snapshot.entriesInGroup(group.id).size,
                    depth = node.depth.coerceAtMost(4),
                    hasChildren = node.hasChildren,
                    expanded = expanded,
                    selected = selectedGroupId == group.id,
                    editable = true,
                    onClick = { onSelectGroup(group.id) },
                    onToggleExpand = {
                        collapsedGroupIds = if (expanded) {
                            collapsedGroupIds + group.id
                        } else {
                            collapsedGroupIds - group.id
                        }
                    },
                    onCreateChild = {
                        newGroupName = ""
                        newGroupParentId = group.id
                        collapsedGroupIds = collapsedGroupIds - group.id
                        creatingGroup = true
                    },
                    onRename = {
                        renamingGroup = group
                        renameText = group.title
                    },
                    onDelete = { deletingGroup = group }
                )
            }
        }

        syncConflict?.let { conflict ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MijianColors.Danger.copy(alpha = 0.08f))
                    .border(1.dp, MijianColors.Danger.copy(alpha = 0.28f), RoundedCornerShape(8.dp))
                    .padding(8.dp)
            ) {
                Text(
                    conflict.message,
                    fontSize = 10.sp,
                    color = MijianColors.Danger,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "覆盖云端",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MijianColors.Danger,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = !syncBusy, onClick = onForceUpload)
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                    Text(
                        "使用云端",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MijianColors.Accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = !syncBusy, onClick = onDownloadRemote)
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
            }
        } ?: syncStatus?.let { status ->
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
        if (source is VaultSource.Remote) {
            SidebarAction(
                label = if (syncBusy) "正在同步…" else "立即同步 WebDAV",
                icon = MijianIcons.Sync,
                onClick = { if (!syncBusy) onSyncNow() }
            )
        }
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
    depth: Int,
    hasChildren: Boolean,
    expanded: Boolean,
    selected: Boolean,
    editable: Boolean,
    onClick: () -> Unit,
    onToggleExpand: () -> Unit,
    onCreateChild: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 1.5.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) MijianColors.AccentSoft else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(start = (6 + depth * 12).dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (hasChildren) {
            IconButton(
                onClick = onToggleExpand,
                modifier = Modifier.size(20.dp)
            ) {
                Icon(
                    if (expanded) MijianIcons.ExpandMore else MijianIcons.ChevronRight,
                    contentDescription = if (expanded) "收起子分组" else "展开子分组",
                    tint = MijianColors.TextSecondary,
                    modifier = Modifier.size(14.dp)
                )
            }
        } else {
            Spacer(Modifier.width(20.dp))
        }
        Icon(
            MijianIcons.Folder,
            contentDescription = null,
            tint = if (selected) MijianColors.Accent else MijianColors.TextSecondary,
            modifier = Modifier.size(15.dp)
        )
        Spacer(Modifier.width(7.dp))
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
            color = if (selected) MijianColors.Accent else MijianColors.TextSecondary
        )
        if (editable) {
            Spacer(Modifier.width(2.dp))
            Box {
                IconButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier.size(22.dp)
                ) {
                    Icon(
                        MijianIcons.MoreVert,
                        contentDescription = "分组操作",
                        tint = if (selected) MijianColors.Accent else MijianColors.TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("新建子分组", fontSize = 12.5.sp) },
                        onClick = {
                            menuOpen = false
                            onCreateChild()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("重命名", fontSize = 12.5.sp) },
                        onClick = {
                            menuOpen = false
                            onRename()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("删除分组", fontSize = 12.5.sp, color = MijianColors.Danger) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        }
                    )
                }
            }
        } else {
            Spacer(Modifier.width(4.dp))
        }
    }
}

@Composable
private fun EntryListPane(
    entries: List<EntryItem>,
    snapshot: VaultSnapshot,
    selectedId: String?,
    query: String,
    sortOrder: EntrySortOrder,
    customIcons: Map<String, ByteArray>,
    onQueryChange: (String) -> Unit,
    onSortOrderChange: (EntrySortOrder) -> Unit,
    onSelect: (String) -> Unit,
    onCreate: () -> Unit,
    onMoveEntries: (List<String>, String?) -> Unit
) {
    var sortMenuOpen by remember { mutableStateOf(false) }
    var batchMode by remember { mutableStateOf(false) }
    var checkedIds by remember { mutableStateOf(setOf<String>()) }
    var moveMenuOpen by remember { mutableStateOf(false) }

    val visibleIds = remember(entries) { entries.map { it.id }.toSet() }
    LaunchedEffect(visibleIds) {
        if (checkedIds.isNotEmpty()) {
            checkedIds = checkedIds.intersect(visibleIds)
        }
    }

    Column(
        Modifier.width(312.dp).fillMaxHeight().background(MijianColors.Surface)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text("搜索标题、拼音或账号", fontSize = 13.sp) },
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

        if (batchMode) {
            val allChecked = entries.isNotEmpty() && checkedIds.size == entries.size
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MijianColors.AccentSoft)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "已选 ${checkedIds.size} 项",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = MijianColors.Accent
                )
                Spacer(Modifier.weight(1f))
                Text(
                    if (allChecked) "全不选" else "全选",
                    fontSize = 11.5.sp,
                    color = MijianColors.Accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(enabled = entries.isNotEmpty()) {
                            checkedIds = if (allChecked) emptySet() else visibleIds
                        }
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                )
                Spacer(Modifier.width(4.dp))
                Box {
                    Text(
                        "移至分组",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (checkedIds.isNotEmpty()) MijianColors.Accent else MijianColors.TextSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = checkedIds.isNotEmpty()) { moveMenuOpen = true }
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                    MoveGroupDropdownMenu(
                        expanded = moveMenuOpen,
                        snapshot = snapshot,
                        currentGroupId = null,
                        showCurrentTag = false,
                        onDismiss = { moveMenuOpen = false },
                        onSelectGroup = { targetGroupId ->
                            val ids = checkedIds.toList()
                            moveMenuOpen = false
                            batchMode = false
                            checkedIds = emptySet()
                            if (ids.isNotEmpty()) {
                                onMoveEntries(ids, targetGroupId)
                            }
                        }
                    )
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    "完成",
                    fontSize = 11.5.sp,
                    color = MijianColors.TextSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            batchMode = false
                            checkedIds = emptySet()
                        }
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${entries.size} 项",
                    fontSize = 11.sp,
                    color = MijianColors.TextSecondary
                )
                Spacer(Modifier.weight(1f))
                if (entries.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                batchMode = true
                                checkedIds = emptySet()
                            }
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            MijianIcons.Checklist,
                            contentDescription = "批量整理",
                            tint = MijianColors.TextSecondary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("整理", fontSize = 11.sp, color = MijianColors.TextSecondary)
                    }
                    Spacer(Modifier.width(4.dp))
                }
                Box {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { sortMenuOpen = true }
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            MijianIcons.Sort,
                            contentDescription = "排序方式",
                            tint = MijianColors.TextSecondary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(sortOrder.label, fontSize = 11.sp, color = MijianColors.TextSecondary)
                    }
                    DropdownMenu(
                        expanded = sortMenuOpen,
                        onDismissRequest = { sortMenuOpen = false }
                    ) {
                        EntrySortOrder.entries.forEach { order ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        order.label,
                                        fontSize = 12.5.sp,
                                        color = if (order == sortOrder) MijianColors.Accent else MijianColors.TextPrimary,
                                        fontWeight = if (order == sortOrder) FontWeight.Medium else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    onSortOrderChange(order)
                                    sortMenuOpen = false
                                }
                            )
                        }
                    }
                }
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
            items(entries, key = { it.id }) { entry ->
                val isChecked = entry.id in checkedIds
                EntryRow(
                    entry = entry,
                    selected = if (batchMode) isChecked else entry.id == selectedId,
                    batchMode = batchMode,
                    checked = isChecked,
                    customIcons = customIcons,
                    onClick = {
                        if (batchMode) {
                            checkedIds = if (isChecked) checkedIds - entry.id else checkedIds + entry.id
                        } else {
                            onSelect(entry.id)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun EntryRow(
    entry: EntryItem,
    selected: Boolean,
    batchMode: Boolean = false,
    checked: Boolean = false,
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
        if (batchMode) {
            Checkbox(
                checked = checked,
                onCheckedChange = { onClick() },
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(8.dp))
        }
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
    snapshot: VaultSnapshot,
    repository: VaultRepositoryImpl,
    clipboard: ClipboardService,
    modifier: Modifier,
    onEdit: (EntryItem) -> Unit,
    onMoveToGroup: (EntryItem, String?) -> Unit,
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

    var password by remember(entry.id, entry.lastModificationTimeMillis) { mutableStateOf<String?>(null) }
    var confirmDelete by remember(entry.id) { mutableStateOf(false) }
    var moveMenuOpen by remember(entry.id) { mutableStateOf(false) }
    var footerMoveMenuOpen by remember(entry.id) { mutableStateOf(false) }
    var copiedHint by remember(entry.id) { mutableStateOf<String?>(null) }
    var totp by remember(entry.id) { mutableStateOf<TotpCode?>(null) }
    var extraFields by remember(entry.id, entry.lastModificationTimeMillis) {
        mutableStateOf<List<FieldDraft>>(emptyList())
    }
    val scope = rememberCoroutineScope()

    LaunchedEffect(copiedHint) {
        if (copiedHint != null) {
            delay(1500)
            copiedHint = null
        }
    }

    LaunchedEffect(entry.id, entry.hasTotp) {
        if (!entry.hasTotp) {
            totp = null
            return@LaunchedEffect
        }
        while (true) {
            totp = withContext(Dispatchers.IO) {
                runCatching { repository.readTotp(entry.id) }.getOrNull()
            }
            delay(1_000)
        }
    }

    LaunchedEffect(entry.id, entry.lastModificationTimeMillis) {
        extraFields = withContext(Dispatchers.IO) {
            runCatching { repository.readExtraFields(entry.id) }.getOrDefault(emptyList())
        }.filter { it.name.isNotBlank() || it.value.isNotBlank() }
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
                customIcons = snapshot.customIcons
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
            Box {
                IconAction(MijianIcons.DriveFileMove, "移至分组", MijianColors.TextSecondary) {
                    moveMenuOpen = true
                }
                MoveGroupDropdownMenu(
                    expanded = moveMenuOpen,
                    snapshot = snapshot,
                    currentGroupId = entry.groupId,
                    showCurrentTag = true,
                    onDismiss = { moveMenuOpen = false },
                    onSelectGroup = { targetGroupId ->
                        moveMenuOpen = false
                        val currentGroupId = entry.groupId
                        val alreadyThere = (targetGroupId == null && (currentGroupId == null || snapshot.isRootGroup(currentGroupId))) ||
                            (targetGroupId != null && currentGroupId == targetGroupId)
                        if (!alreadyThere) {
                            onMoveToGroup(entry, targetGroupId)
                            copiedHint = "已移至「${groupTitle(snapshot, targetGroupId)}」"
                        }
                    }
                )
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

        totp?.let { code ->
            val progress = (code.secondsRemaining.toFloat() / code.periodSeconds.coerceAtLeast(1))
                .coerceIn(0f, 1f)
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
                            MijianIcons.Schedule,
                            contentDescription = null,
                            tint = MijianColors.Accent,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("一次性验证码 (TOTP)", fontSize = 11.sp, color = MijianColors.TextSecondary)
                        Spacer(Modifier.weight(1f))
                        Text(
                            "${code.secondsRemaining}s",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (code.secondsRemaining <= 5) MijianColors.Danger else MijianColors.Accent
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                code.formattedToken,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 1.5.sp,
                                color = MijianColors.TextPrimary
                            )
                            val subtitle = listOf(code.issuer, code.accountName)
                                .filter { it.isNotBlank() }
                                .joinToString(" · ")
                            if (subtitle.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(subtitle, fontSize = 11.sp, color = MijianColors.TextSecondary)
                            }
                        }
                        IconButton(
                            onClick = {
                                clipboard.copySensitive(code.token)
                                copiedHint = "已复制验证码，30 秒后自动清除"
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                MijianIcons.ContentCopy,
                                contentDescription = "复制验证码",
                                tint = MijianColors.Accent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier.fillMaxWidth().height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MijianColors.Divider)
                    ) {
                        Box(
                            Modifier.fillMaxWidth(progress).height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(
                                    if (code.secondsRemaining <= 5) MijianColors.Danger else MijianColors.Accent
                                )
                        )
                    }
                }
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

        if (extraFields.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Card(
                shape = RoundedCornerShape(MijianDimens.Card),
                colors = CardDefaults.cardColors(containerColor = MijianColors.Surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MijianColors.Divider),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(vertical = 4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            MijianIcons.Tag,
                            contentDescription = null,
                            tint = MijianColors.TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("自定义字段", fontSize = 11.sp, color = MijianColors.TextSecondary)
                    }
                    extraFields.forEachIndexed { index, field ->
                        if (index > 0) {
                            HorizontalDivider(
                                color = MijianColors.Divider,
                                modifier = Modifier.padding(horizontal = 14.dp)
                            )
                        }
                        DesktopExtraFieldRow(
                            field = field,
                            onCopy = {
                                clipboard.copySensitive(field.value)
                                copiedHint = if (field.protected) {
                                    "已复制「${field.name}」，30 秒后自动清除"
                                } else {
                                    "已复制「${field.name}」"
                                }
                            }
                        )
                    }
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

        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "分组：${groupTitle(snapshot, entry.groupId)}",
                fontSize = 11.sp,
                color = MijianColors.TextSecondary
            )
            Spacer(Modifier.width(6.dp))
            Box {
                Text(
                    "更换",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = MijianColors.Accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { footerMoveMenuOpen = true }
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
                MoveGroupDropdownMenu(
                    expanded = footerMoveMenuOpen,
                    snapshot = snapshot,
                    currentGroupId = entry.groupId,
                    showCurrentTag = true,
                    onDismiss = { footerMoveMenuOpen = false },
                    onSelectGroup = { targetGroupId ->
                        footerMoveMenuOpen = false
                        val currentGroupId = entry.groupId
                        val alreadyThere = (targetGroupId == null && (currentGroupId == null || snapshot.isRootGroup(currentGroupId))) ||
                            (targetGroupId != null && currentGroupId == targetGroupId)
                        if (!alreadyThere) {
                            onMoveToGroup(entry, targetGroupId)
                            copiedHint = "已移至「${groupTitle(snapshot, targetGroupId)}」"
                        }
                    }
                )
            }
            if (entry.lastModificationTimeMillis > 0L) {
                Text(
                    "  ·  最后修改：${formatTimestamp(entry.lastModificationTimeMillis)}",
                    fontSize = 11.sp,
                    color = MijianColors.TextSecondary
                )
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun DesktopExtraFieldRow(
    field: FieldDraft,
    onCopy: () -> Unit
) {
    var revealed by remember(field) { mutableStateOf(!field.protected) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(field.name.ifBlank { "(未命名)" }, fontSize = 11.sp, color = MijianColors.TextSecondary)
            Spacer(Modifier.height(2.dp))
            Text(
                if (revealed) field.value.ifEmpty { "—" } else "•".repeat(field.value.length.coerceIn(6, 14)),
                fontSize = 13.sp,
                fontFamily = if (field.protected) FontFamily.Monospace else FontFamily.Default,
                color = MijianColors.TextPrimary
            )
        }
        if (field.protected) {
            IconButton(onClick = { revealed = !revealed }, modifier = Modifier.size(32.dp)) {
                Icon(
                    if (revealed) MijianIcons.VisibilityOff else MijianIcons.Visibility,
                    contentDescription = if (revealed) "隐藏字段" else "显示字段",
                    tint = MijianColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        IconButton(onClick = onCopy, modifier = Modifier.size(32.dp)) {
            Icon(
                MijianIcons.ContentCopy,
                contentDescription = "复制字段",
                tint = MijianColors.TextSecondary,
                modifier = Modifier.size(15.dp)
            )
        }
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

private data class DesktopFieldDraft(
    val id: Long,
    val name: String,
    val value: String,
    val protected: Boolean
)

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
    var showPassword by remember(entry?.id) { mutableStateOf(false) }
    var url by remember(entry?.id) { mutableStateOf(entry?.url.orEmpty()) }
    var notes by remember(entry?.id) { mutableStateOf(entry?.notes.orEmpty()) }
    var groupId by remember(entry?.id) { mutableStateOf(defaultGroupId) }
    var extraFields by remember(entry?.id) { mutableStateOf<List<DesktopFieldDraft>>(emptyList()) }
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
        val fields = withContext(Dispatchers.IO) { repository.readExtraFields(active.id) }
        extraFields = fields.mapIndexed { index, field ->
            DesktopFieldDraft(
                id = index.toLong(),
                name = field.name,
                value = field.value,
                protected = field.protected
            )
        }
        loadingPassword = false
    }

    if (showGenerator) {
        PasswordGeneratorDialog(
            onDismiss = { showGenerator = false },
            onUse = { generated ->
                password = generated
                showPassword = true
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
                            Box(Modifier.weight(1f)) {
                                EnglishImeField {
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
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Password,
                                            autoCorrectEnabled = false
                                        ),
                                        visualTransformation = if (showPassword) VisualTransformation.None
                                        else PasswordVisualTransformation(),
                                        trailingIcon = {
                                            IconButton(
                                                onClick = { showPassword = !showPassword },
                                                enabled = !saving && !loadingPassword
                                            ) {
                                                Icon(
                                                    if (showPassword) MijianIcons.VisibilityOff else MijianIcons.Visibility,
                                                    contentDescription = "显示密码",
                                                    tint = MijianColors.TextSecondary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        },
                                        shape = RoundedCornerShape(MijianDimens.Control),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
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
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                MijianIcons.Tag,
                                contentDescription = null,
                                tint = MijianColors.TextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("自定义字段", fontSize = 13.sp, color = MijianColors.TextPrimary)
                            Spacer(Modifier.weight(1f))
                            TextButton(
                                onClick = {
                                    extraFields = extraFields + DesktopFieldDraft(
                                        id = System.nanoTime(),
                                        name = "",
                                        value = "",
                                        protected = false
                                    )
                                },
                                enabled = !saving && !loadingPassword
                            ) {
                                Text("+ 添加字段", fontSize = 12.sp)
                            }
                        }
                        if (extraFields.isEmpty()) {
                            Text(
                                "可添加 PIN、API Key 等自定义字段；已有 TOTP 与附件会自动保留。",
                                fontSize = 11.sp,
                                color = MijianColors.TextSecondary
                            )
                        } else {
                            extraFields.forEach { field ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = field.name,
                                        onValueChange = { next ->
                                            extraFields = extraFields.map {
                                                if (it.id == field.id) it.copy(name = next) else it
                                            }
                                        },
                                        label = { Text("字段名", fontSize = 12.sp) },
                                        singleLine = true,
                                        enabled = !saving,
                                        shape = RoundedCornerShape(MijianDimens.Control),
                                        modifier = Modifier.weight(0.4f)
                                    )
                                    OutlinedTextField(
                                        value = field.value,
                                        onValueChange = { next ->
                                            extraFields = extraFields.map {
                                                if (it.id == field.id) it.copy(value = next) else it
                                            }
                                        },
                                        label = { Text("值", fontSize = 12.sp) },
                                        singleLine = true,
                                        enabled = !saving,
                                        visualTransformation = if (field.protected) PasswordVisualTransformation()
                                        else VisualTransformation.None,
                                        shape = RoundedCornerShape(MijianDimens.Control),
                                        modifier = Modifier.weight(0.6f)
                                    )
                                    IconButton(
                                        onClick = {
                                            extraFields = extraFields.map {
                                                if (it.id == field.id) it.copy(protected = !it.protected) else it
                                            }
                                        },
                                        enabled = !saving,
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            if (field.protected) MijianIcons.Lock else MijianIcons.LockOpen,
                                            contentDescription = if (field.protected) "取消保护" else "保护字段",
                                            tint = if (field.protected) MijianColors.Accent else MijianColors.TextSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            extraFields = extraFields.filterNot { it.id == field.id }
                                        },
                                        enabled = !saving,
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            MijianIcons.Delete,
                                            contentDescription = "删除字段",
                                            tint = MijianColors.Danger,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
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
                                snapshot.orderedTreeGroups().forEach { node ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                indentedGroupLabel(node),
                                                fontSize = 13.sp
                                            )
                                        },
                                        onClick = {
                                            groupId = node.group.id
                                            groupMenuOpen = false
                                        }
                                    )
                                }
                            }
                        }
                    }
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
                        val fieldDrafts = extraFields
                            .filterNot { it.name.isBlank() && it.value.isBlank() }
                            .map { FieldDraft(it.name.trim(), it.value, it.protected) }
                        CustomFieldValidator.validate(fieldDrafts)?.let { validationError ->
                            error = validationError
                            return@Button
                        }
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
                                    extraFields = fieldDrafts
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
                    val next = options.copy(useUpper = it)
                    if (next.useUpper || next.useLower || next.useDigits || next.useSymbols) options = next
                }
                GeneratorOptionRow("小写字母", "a-z", options.useLower) {
                    val next = options.copy(useLower = it)
                    if (next.useUpper || next.useLower || next.useDigits || next.useSymbols) options = next
                }
                GeneratorOptionRow("数字", "0-9", options.useDigits) {
                    val next = options.copy(useDigits = it)
                    if (next.useUpper || next.useLower || next.useDigits || next.useSymbols) options = next
                }
                GeneratorOptionRow("特殊符号", "!@#\$%^&*", options.useSymbols) {
                    val next = options.copy(useSymbols = it)
                    if (next.useUpper || next.useLower || next.useDigits || next.useSymbols) options = next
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

@Composable
private fun MoveGroupDropdownMenu(
    expanded: Boolean,
    snapshot: VaultSnapshot,
    currentGroupId: String?,
    showCurrentTag: Boolean,
    onDismiss: () -> Unit,
    onSelectGroup: (String?) -> Unit
) {
    val orderedNodes = remember(snapshot) { snapshot.orderedTreeGroups() }
    val inRoot = currentGroupId == null || snapshot.isRootGroup(currentGroupId)
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        DropdownMenuItem(
            text = {
                Text(
                    if (showCurrentTag && inRoot) "根分组（当前）" else "根分组",
                    fontSize = 12.5.sp,
                    color = if (showCurrentTag && inRoot) MijianColors.Accent else MijianColors.TextPrimary,
                    fontWeight = if (showCurrentTag && inRoot) FontWeight.Medium else FontWeight.Normal
                )
            },
            onClick = { onSelectGroup(null) }
        )
        orderedNodes.forEach { node ->
            val isCurrent = showCurrentTag && currentGroupId == node.group.id
            DropdownMenuItem(
                text = {
                    Text(
                        indentedGroupLabel(node) + if (isCurrent) "（当前）" else "",
                        fontSize = 12.5.sp,
                        color = if (isCurrent) MijianColors.Accent else MijianColors.TextPrimary,
                        fontWeight = if (isCurrent) FontWeight.Medium else FontWeight.Normal
                    )
                },
                onClick = { onSelectGroup(node.group.id) }
            )
        }
    }
}

private fun indentedGroupLabel(node: GroupTreeNode): String {
    val indent = "  ".repeat(node.depth.coerceAtMost(4))
    val prefix = if (node.depth > 0) "└ " else ""
    return "$indent$prefix${node.group.title.ifBlank { "(未命名分组)" }}"
}

private fun groupTitle(snapshot: VaultSnapshot, groupId: String?): String =
    if (groupId == null || snapshot.isRootGroup(groupId)) {
        "根分组"
    } else {
        snapshot.groupById(groupId)?.title?.ifBlank { "(未命名分组)" } ?: "根分组"
    }

private fun formatTimestamp(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(millis))
