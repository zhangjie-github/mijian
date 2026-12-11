package com.mijian.keepass

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.viewModelScope
import com.mijian.keepass.core.io.AtomicFileWriter
import com.mijian.keepass.core.vault.CustomFieldValidator
import com.mijian.keepass.core.vault.DatabaseRef
import com.mijian.keepass.core.vault.EntryDraft
import com.mijian.keepass.core.vault.EntryItem
import com.mijian.keepass.core.vault.EntrySortOrder
import com.mijian.keepass.core.vault.FieldDraft
import com.mijian.keepass.core.vault.GroupItem
import com.mijian.keepass.core.vault.TotpCode
import com.mijian.keepass.core.vault.VaultSnapshot
import com.mijian.keepass.core.vault.VaultState
import com.mijian.keepass.core.vault.matches
import com.mijian.keepass.core.vault.sortedByOrder
import com.mijian.keepass.core.webdav.SyncDirection
import com.mijian.keepass.core.webdav.SyncOutcome
import com.mijian.keepass.core.webdav.WebDavClient
import com.mijian.keepass.core.webdav.WebDavConfig
import com.mijian.keepass.core.webdav.WebDavSyncService
import com.mijian.keepass.platform.android.AndroidVaultSession
import com.mijian.keepass.platform.android.DatabaseRecord
import com.mijian.keepass.platform.android.DatabaseStore
import com.mijian.keepass.platform.android.SyncConfigStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

sealed interface Screen {
    data object Home : Screen
    data class Unlock(val record: DatabaseRecord) : Screen
    data object Vault : Screen
    data class EntryDetail(val entryId: String) : Screen
    data class AddEntry(val groupId: String?) : Screen
    data class EditEntry(val entryId: String) : Screen
    data object Settings : Screen
    data object WebDavOpen : Screen
}

data class UiMessage(val text: String, val id: Long = System.nanoTime())

data class SyncConflictInfo(
    val message: String,
    val conflictCopyName: String?
)

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val databaseStore = DatabaseStore(application)
    private val syncStore = SyncConfigStore(application)
    private val webDavClient = WebDavClient()
    private val syncService = WebDavSyncService(webDavClient)

    var databases by mutableStateOf<List<DatabaseRecord>>(emptyList())
        private set

    var screen by mutableStateOf<Screen>(Screen.Home)
        private set

    var unlockedRecord by mutableStateOf<DatabaseRecord?>(null)
        private set

    var snapshot by mutableStateOf<VaultSnapshot?>(null)
        private set

    var selectedGroupId by mutableStateOf<String?>(null)
        private set

    var sortOrder by mutableStateOf(EntrySortOrder.TITLE_ASC)
        private set

    var searchQuery by mutableStateOf("")

    var unlocking by mutableStateOf(false)
        private set

    var unlockError by mutableStateOf<String?>(null)
        private set

    var importing by mutableStateOf(false)
        private set

    var saving by mutableStateOf(false)
        private set

    var syncBusy by mutableStateOf(false)
        private set

    var syncConflict by mutableStateOf<SyncConflictInfo?>(null)
        private set

    var webDavBusy by mutableStateOf(false)
        private set

    var webDavError by mutableStateOf<String?>(null)
        private set

    var message by mutableStateOf<UiMessage?>(null)
        private set

    /** 每次进入后台加一，用于重置解锁页的输入状态。 */
    var lockEpoch by mutableStateOf(0)
        private set

    private var inBackground = false

    val entries: List<EntryItem>
        get() = snapshot?.entries.orEmpty()

    val topGroups: List<GroupItem>
        get() = snapshot?.topLevelGroups().orEmpty()

    val selectableGroups: List<GroupItem>
        get() = snapshot?.nonRootGroups().orEmpty()

    private val processLifecycleObserver = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) {
            inBackground = false
        }

        override fun onStop(owner: LifecycleOwner) {
            inBackground = true
            val record = unlockedRecord ?: return
            lockEpoch++
            clearLockedUi(goHome = false)
            screen = Screen.Unlock(record)
        }
    }

    init {
        observeSharedSession()
        ProcessLifecycleOwner.get().lifecycle.addObserver(processLifecycleObserver)
        refreshDatabases()
        openLastDatabase()
    }

    override fun onCleared() {
        ProcessLifecycleOwner.get().lifecycle.removeObserver(processLifecycleObserver)
        super.onCleared()
    }

    private fun openLastDatabase() {
        val record = databaseStore.lastOpenedRecord() ?: return
        if (record.file.exists()) {
            screen = Screen.Unlock(record)
        }
    }

    fun refreshDatabases() {
        databases = databaseStore.list()
    }

    fun refreshAfterExternalChange() {
        refreshDatabases()
        if (unlockedRecord != null) {
            viewModelScope.launch {
                runCatching { AndroidVaultSession.snapshot() }.onSuccess { updated ->
                    if (!inBackground && unlockedRecord != null) {
                        snapshot = updated
                    }
                }
            }
        }
    }

    fun showMessage(text: String) {
        message = UiMessage(text)
    }

    fun consumeMessage(id: Long) {
        if (message?.id == id) message = null
    }

    fun clearSyncConflict() {
        syncConflict = null
    }

    fun updateSortOrder(order: EntrySortOrder) {
        sortOrder = order
    }

    fun importDatabase(uri: Uri) {
        if (importing) return
        importing = true
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { databaseStore.import(uri) }
            }
            importing = false
            result.onSuccess { record ->
                refreshDatabases()
                screen = Screen.Unlock(record)
            }.onFailure {
                showMessage("导入失败：${it.message ?: "无法读取文件"}")
            }
        }
    }

    fun openDatabase(record: DatabaseRecord) {
        val activeRef = AndroidVaultSession.activeRef
        if (unlockedRecord != null && activeRef != null && activeRef.id == record.id) {
            unlockedRecord = record
            selectedGroupId = null
            searchQuery = ""
            screen = Screen.Vault
            viewModelScope.launch {
                runCatching { AndroidVaultSession.snapshot() }.onSuccess { snapshot = it }
            }
        } else {
            databaseStore.touch(record)
            unlockError = null
            screen = Screen.Unlock(record)
        }
    }

    fun unlock(record: DatabaseRecord, password: String, keyFileData: ByteArray?) {
        if (unlocking) return
        unlocking = true
        unlockError = null
        viewModelScope.launch {
            val passwordChars = password.toCharArray()
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    AndroidVaultSession.unlock(record, passwordChars, keyFileData)
                }.also {
                    passwordChars.fill('\u0000')
                }
            }
            unlocking = false
            val failure = result.exceptionOrNull()
            if (failure != null) {
                unlockError = friendlyUnlockError(failure)
                return@launch
            }
            val loadedSnapshot = result.getOrThrow()
            databaseStore.touch(record)
            if (inBackground) {
                AndroidVaultSession.lock()
                clearLockedUi(goHome = false)
                screen = Screen.Unlock(record)
            } else {
                unlockedRecord = record
                snapshot = loadedSnapshot
                selectedGroupId = null
                searchQuery = ""
                syncConflict = null
                screen = Screen.Vault
            }
            refreshDatabases()
        }
    }

    fun lock(goHome: Boolean = true) {
        clearLockedUi(goHome)
        viewModelScope.launch { AndroidVaultSession.lock() }
        showMessage("数据库已锁定")
    }

    private fun clearLockedUi(goHome: Boolean) {
        unlockedRecord = null
        snapshot = null
        selectedGroupId = null
        searchQuery = ""
        syncConflict = null
        if (goHome) screen = Screen.Home
    }

    private fun observeSharedSession() {
        viewModelScope.launch {
            val stateFlow = AndroidVaultSession.state ?: return@launch
            stateFlow.collect { state ->
                when (state) {
                    is VaultState.Unlocked -> syncSharedUnlock(state.ref)
                    VaultState.Locked -> syncSharedLock()
                    else -> Unit
                }
            }
        }
    }

    private suspend fun syncSharedUnlock(ref: DatabaseRef) {
        if (inBackground) return
        if (unlockedRecord?.id == ref.id && snapshot != null) return
        val record = databaseStore.list().firstOrNull { it.id == ref.id } ?: return
        val loaded = runCatching { AndroidVaultSession.snapshot() }.getOrNull() ?: return
        if (inBackground) return
        unlockedRecord = record
        snapshot = loaded
        selectedGroupId = null
        searchQuery = ""
        if (screen is Screen.Unlock) {
            screen = Screen.Vault
        }
        refreshDatabases()
    }

    private fun syncSharedLock() {
        val record = unlockedRecord ?: return
        clearLockedUi(goHome = false)
        screen = Screen.Unlock(record)
    }

    fun selectGroup(groupId: String?) {
        selectedGroupId = groupId
    }

    fun openEntry(entryId: String) {
        screen = Screen.EntryDetail(entryId)
    }

    fun openAddEntry(groupId: String? = selectedGroupId) {
        if (unlockedRecord == null) {
            showMessage("请先解锁数据库")
            return
        }
        screen = Screen.AddEntry(groupId)
    }

    fun openEditEntry(entryId: String) {
        if (unlockedRecord == null) {
            showMessage("请先解锁数据库")
            return
        }
        screen = Screen.EditEntry(entryId)
    }

    suspend fun readPassword(entryId: String): CharArray? =
        runCatching { AndroidVaultSession.readPassword(entryId) }.getOrNull()

    suspend fun readExtraFields(entryId: String): List<FieldDraft> =
        runCatching { AndroidVaultSession.readExtraFields(entryId) }.getOrDefault(emptyList())

    suspend fun readTotp(entryId: String): TotpCode? =
        runCatching { AndroidVaultSession.readTotp(entryId) }.getOrNull()

    fun addEntry(
        groupId: String?,
        title: String,
        username: String,
        password: CharArray,
        url: String,
        notes: String,
        iconId: Int,
        extraFields: List<FieldDraft> = emptyList()
    ) {
        if (saving) return
        if (title.isBlank()) {
            password.fill('\u0000')
            showMessage("请填写条目标题")
            return
        }
        CustomFieldValidator.validate(extraFields)?.let {
            password.fill('\u0000')
            showMessage(it)
            return
        }
        saving = true
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    AndroidVaultSession.createEntry(
                        EntryDraft(
                            groupId = groupId,
                            title = title,
                            username = username,
                            password = password,
                            url = url,
                            notes = notes,
                            standardIconId = iconId,
                            extraFields = extraFields
                        )
                    )
                    AndroidVaultSession.snapshot()
                }.also {
                    password.fill('\u0000')
                }
            }
            saving = false
            result.onSuccess { updated ->
                if (!inBackground) {
                    snapshot = updated
                    selectedGroupId = null
                    searchQuery = ""
                    screen = Screen.Vault
                    showMessage("已保存「${title.trim()}」")
                }
                unlockedRecord?.let { databaseStore.touch(it) }
            }.onFailure {
                showMessage("保存失败：${it.message ?: "无法写入数据库"}")
            }
        }
    }

    fun updateEntry(
        entryId: String,
        groupId: String?,
        title: String,
        username: String,
        password: CharArray,
        url: String,
        notes: String,
        iconId: Int?,
        extraFields: List<FieldDraft>
    ) {
        if (saving) return
        if (title.isBlank()) {
            password.fill('\u0000')
            showMessage("请填写条目标题")
            return
        }
        CustomFieldValidator.validate(extraFields)?.let {
            password.fill('\u0000')
            showMessage(it)
            return
        }
        saving = true
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    AndroidVaultSession.updateEntry(
                        entryId = entryId,
                        draft = EntryDraft(
                            groupId = groupId,
                            title = title,
                            username = username,
                            password = password,
                            url = url,
                            notes = notes,
                            standardIconId = iconId,
                            extraFields = extraFields
                        )
                    )
                    AndroidVaultSession.snapshot()
                }.also {
                    password.fill('\u0000')
                }
            }
            saving = false
            result.onSuccess { updated ->
                if (!inBackground) {
                    snapshot = updated
                    screen = Screen.EntryDetail(entryId)
                    showMessage("修改已保存")
                }
                unlockedRecord?.let { databaseStore.touch(it) }
            }.onFailure {
                showMessage("保存失败：${it.message ?: "无法写入数据库"}")
            }
        }
    }

    fun deleteEntry(entry: EntryItem) {
        if (saving) return
        val record = unlockedRecord ?: return
        val titleText = entry.title
        saving = true
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    AndroidVaultSession.deleteEntry(entry.id)
                    AndroidVaultSession.snapshot()
                }
            }
            saving = false
            result.onSuccess { updated ->
                if (!inBackground) {
                    snapshot = updated
                    selectedGroupId = null
                    searchQuery = ""
                    screen = Screen.Vault
                    showMessage("已删除「$titleText」")
                }
                databaseStore.touch(record)
            }.onFailure {
                showMessage("删除失败：${it.message ?: "无法写入数据库"}")
            }
        }
    }

    fun createGroup(parentGroupId: String?, title: String) {
        if (saving) return
        val trimmed = title.trim()
        if (trimmed.isEmpty()) {
            showMessage("请填写分组名称")
            return
        }
        saving = true
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    AndroidVaultSession.createGroup(parentGroupId, trimmed)
                    AndroidVaultSession.snapshot()
                }
            }
            saving = false
            result.onSuccess { updated ->
                if (!inBackground) {
                    snapshot = updated
                    showMessage("已创建分组「$trimmed」")
                }
                unlockedRecord?.let { databaseStore.touch(it) }
            }.onFailure {
                showMessage("创建分组失败：${it.message ?: "无法写入数据库"}")
            }
        }
    }

    fun renameGroup(groupId: String, newTitle: String) {
        if (saving) return
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) {
            showMessage("请填写分组名称")
            return
        }
        saving = true
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    AndroidVaultSession.renameGroup(groupId, trimmed)
                    AndroidVaultSession.snapshot()
                }
            }
            saving = false
            result.onSuccess { updated ->
                if (!inBackground) {
                    snapshot = updated
                    showMessage("分组已重命名为「$trimmed」")
                }
                unlockedRecord?.let { databaseStore.touch(it) }
            }.onFailure {
                showMessage("重命名失败：${it.message ?: "无法写入数据库"}")
            }
        }
    }

    fun deleteGroup(group: GroupItem) {
        if (saving) return
        saving = true
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    AndroidVaultSession.deleteGroup(group.id)
                    AndroidVaultSession.snapshot()
                }
            }
            saving = false
            result.onSuccess { updated ->
                if (!inBackground) {
                    val removedIds = snapshot?.groupIdsIncluding(group.id).orEmpty()
                    if (selectedGroupId in removedIds) {
                        selectedGroupId = null
                    }
                    snapshot = updated
                    showMessage("已删除分组「${group.title}」")
                }
                unlockedRecord?.let { databaseStore.touch(it) }
            }.onFailure {
                showMessage("删除分组失败：${it.message ?: "无法写入数据库"}")
            }
        }
    }

    fun goBack() {
        screen = when (val current = screen) {
            is Screen.EntryDetail -> Screen.Vault
            is Screen.AddEntry -> Screen.Vault
            is Screen.EditEntry -> Screen.EntryDetail(current.entryId)
            is Screen.Unlock -> Screen.Home
            is Screen.Vault -> {
                lock(goHome = true)
                Screen.Home
            }
            is Screen.Settings -> {
                if (unlockedRecord != null) Screen.Vault else Screen.Home
            }
            is Screen.WebDavOpen -> Screen.Home
            is Screen.Home -> Screen.Home
        }
    }

    fun selectTab(index: Int) {
        screen = when (index) {
            0 -> if (unlockedRecord != null) Screen.Vault else Screen.Home
            else -> Screen.Settings
        }
    }

    fun visibleEntries(): List<EntryItem> {
        val current = snapshot ?: return emptyList()
        val base = current.entriesInGroup(selectedGroupId)
        val filtered = if (searchQuery.isBlank()) base else base.filter { it.matches(searchQuery) }
        return filtered.sortedByOrder(sortOrder)
    }

    private fun friendlyUnlockError(error: Throwable): String {
        var cause: Throwable? = error
        while (cause?.cause != null) cause = cause.cause
        val text = cause?.message ?: error.message ?: ""
        return when {
            text.contains("key", ignoreCase = true) ||
                text.contains("hash", ignoreCase = true) ||
                text.contains("password", ignoreCase = true) -> "无法解锁：密码或密钥文件不正确"
            text.contains("memory", ignoreCase = true) -> "解锁失败：设备内存不足，无法完成密钥派生"
            else -> "无法解锁：${text.ifBlank { "密码或密钥文件不正确" }}"
        }
    }

    fun loadSyncConfig(): WebDavConfig? {
        val record = unlockedRecord ?: return null
        return syncStore.load(record.id)
    }

    fun hasSyncConfig(databaseId: String): Boolean = syncStore.hasConfig(databaseId)

    fun openWebDavScreen() {
        webDavError = null
        screen = Screen.WebDavOpen
    }

    fun clearWebDavError() {
        webDavError = null
    }

    fun lastWebDavConnection(): WebDavConfig? = syncStore.lastConnection()

    fun rememberWebDavConnection(config: WebDavConfig) {
        syncStore.rememberConnection(config.serverUrl, config.username, config.password)
    }

    fun openWebDavDatabase(config: WebDavConfig) {
        if (webDavBusy) return
        webDavBusy = true
        webDavError = null
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { downloadWebDavDatabase(config) }
            }
            webDavBusy = false
            result.onSuccess { record ->
                syncStore.save(record.id, config)
                refreshDatabases()
                clearLockedUi(goHome = false)
                screen = Screen.Unlock(record)
            }.onFailure {
                webDavError = "打开失败：${it.message ?: "无法下载数据库"}"
            }
        }
    }

    private suspend fun downloadWebDavDatabase(config: WebDavConfig): DatabaseRecord {
        if (config.remotePath.isBlank()) {
            throw IOException("请选择要打开的数据库文件")
        }
        val remoteUrl = config.fullUrl
        val mapped = databaseStore.mappedFile(remoteUrl)
        val target = mapped ?: databaseStore.uniqueTarget(
            databaseStore.sanitizeFileName(config.remotePath.substringAfterLast('/'))
        )
        val temp = File(databaseStore.databasesDir, ".webdav_download_${System.currentTimeMillis()}.tmp")

        try {
            val remoteInfo = webDavClient.downloadWithMetadata(config, temp)
            if (!WebDavSyncService.isKdbxFile(temp)) {
                throw IOException("云端文件不是有效的 KDBX 数据库")
            }
            if (AndroidVaultSession.activeRef?.id == target.name) {
                AndroidVaultSession.lock()
            }
            AtomicFileWriter.write(target.toPath()) { output ->
                temp.inputStream().use { it.copyTo(output) }
            }
            target.setLastModified(remoteInfo.lastModified ?: System.currentTimeMillis())
            databaseStore.setRemoteMapping(remoteUrl, target.name)
            syncStore.saveBaseline(target.name, WebDavSyncService.createBaseline(target, remoteInfo))
            val record = DatabaseRecord(
                id = target.name,
                name = target.nameWithoutExtension,
                filePath = target.absolutePath,
                lastOpened = System.currentTimeMillis()
            )
            databaseStore.touch(record)
            return record
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    fun saveSyncConfig(config: WebDavConfig) {
        val record = unlockedRecord ?: return
        syncStore.save(record.id, config)
        showMessage("同步配置已保存")
    }

    fun testSyncConfig(config: WebDavConfig) {
        if (syncBusy) return
        syncBusy = true
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { webDavClient.test(config) } }
            syncBusy = false
            result.onSuccess { showMessage(it) }
                .onFailure { showMessage("连接失败：${it.message ?: "请检查服务器地址"}") }
        }
    }

    fun sync(direction: SyncDirection) {
        val record = unlockedRecord ?: run {
            showMessage("请先解锁数据库")
            return
        }
        val config = syncStore.load(record.id) ?: run {
            showMessage("请先配置 WebDAV")
            return
        }
        if (syncBusy) return
        syncBusy = true
        syncConflict = null
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val baseline = syncStore.loadBaseline(record.id)
                    syncService.sync(
                        config = config,
                        localFile = record.file,
                        direction = direction,
                        baseline = baseline,
                        conflictDirectory = databaseStore.databasesDir,
                        beforeLocalReplace = {
                            if (AndroidVaultSession.activeRef?.id == record.id) {
                                kotlinx.coroutines.runBlocking { AndroidVaultSession.lock() }
                            }
                        }
                    )
                }
            }
            syncBusy = false
            result.onSuccess { outcome ->
                when (outcome) {
                    is SyncOutcome.UpToDate -> {
                        syncStore.saveBaseline(record.id, outcome.baseline)
                        showMessage(outcome.message)
                    }
                    is SyncOutcome.Uploaded -> {
                        syncStore.saveBaseline(record.id, outcome.baseline)
                        showMessage(outcome.message)
                    }
                    is SyncOutcome.Downloaded -> {
                        syncStore.saveBaseline(record.id, outcome.baseline)
                        databaseStore.touch(record)
                        clearLockedUi(goHome = true)
                        refreshDatabases()
                        showMessage(outcome.message)
                    }
                    is SyncOutcome.Conflict -> {
                        refreshDatabases()
                        syncConflict = SyncConflictInfo(
                            message = outcome.message,
                            conflictCopyName = outcome.conflictCopy?.name
                        )
                        showMessage(outcome.message)
                    }
                }
            }.onFailure {
                showMessage("同步失败：${it.message ?: "网络错误"}")
            }
        }
    }
}
