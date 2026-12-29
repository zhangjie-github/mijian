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
import com.mijian.keepass.core.vault.searchFuzzy
import com.mijian.keepass.core.vault.sortedByOrder
import com.mijian.keepass.core.webdav.SyncDirection
import com.mijian.keepass.core.webdav.SyncOutcome
import com.mijian.keepass.core.webdav.WebDavClient
import com.mijian.keepass.core.webdav.WebDavConfig
import com.mijian.keepass.core.webdav.WebDavSyncService
import com.mijian.keepass.platform.android.AndroidVaultSession
import com.mijian.keepass.platform.android.AppPreferences
import com.mijian.keepass.platform.android.BiometricCredentialStore
import com.mijian.keepass.platform.android.DatabaseRecord
import com.mijian.keepass.platform.android.DatabaseStore
import com.mijian.keepass.platform.android.NetworkStatus
import com.mijian.keepass.platform.android.SyncConfigStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

sealed interface Screen {
    data class Setup(val canCancel: Boolean = false) : Screen
    data class Unlock(
        val record: DatabaseRecord,
        val autoTriggerBiometric: Boolean = true
    ) : Screen
    data object Vault : Screen
    data class EntryDetail(val entryId: String) : Screen
    data class AddEntry(val groupId: String?) : Screen
    data class EditEntry(val entryId: String) : Screen
    data object Settings : Screen
    data class WebDavOpen(val returnCanCancel: Boolean = false) : Screen
}

data class UiMessage(val text: String, val id: Long = System.nanoTime())

data class SyncConflictInfo(
    val message: String,
    val conflictCopyName: String?
)

data class PendingVaultImport(
    val uri: Uri,
    val displayName: String
)

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val databaseStore = DatabaseStore(application)
    private val syncStore = SyncConfigStore(application)
    private val biometricStore = BiometricCredentialStore(application)
    private val appPrefs = AppPreferences(application)
    private val webDavClient = WebDavClient()
    private val syncService = WebDavSyncService(webDavClient)

    private val initialVault: DatabaseRecord? = databaseStore.currentVault()

    var vault by mutableStateOf(initialVault)
        private set

    var screen by mutableStateOf<Screen>(
        if (initialVault != null) {
            Screen.Unlock(initialVault, autoTriggerBiometric = true)
        } else {
            Screen.Setup(canCancel = false)
        }
    )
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

    var creatingVault by mutableStateOf(false)
        private set

    var saving by mutableStateOf(false)
        private set

    var syncBusy by mutableStateOf(false)
        private set

    var backgroundSyncing by mutableStateOf(false)
        private set

    var backgroundSyncStatus by mutableStateOf<String?>(null)
        private set

    var lastSyncTimeMillis by mutableStateOf(initialVault?.let { appPrefs.lastSyncTime(it.id) } ?: 0L)
        private set

    var syncConflict by mutableStateOf<SyncConflictInfo?>(null)
        private set

    var blockScreenshots by mutableStateOf(appPrefs.blockScreenshots)
        private set

    var maskNotes by mutableStateOf(appPrefs.maskNotes)
        private set

    var autoBackgroundSync by mutableStateOf(appPrefs.autoBackgroundSync)
        private set

    var wifiOnlySync by mutableStateOf(appPrefs.wifiOnlySync)
        private set

    var pendingIncomingImport by mutableStateOf<PendingVaultImport?>(null)
        private set

    private var pendingBackgroundSync = false

    var webDavBusy by mutableStateOf(false)
        private set

    var webDavError by mutableStateOf<String?>(null)
        private set

    var message by mutableStateOf<UiMessage?>(null)
        private set

    /** 每次锁定或更换密码库时递增，用于清空解锁页输入状态。 */
    var lockEpoch by mutableStateOf(0)
        private set

    /** 每次切回前台到解锁页时递增，用于重新触发指纹自动扫描（不清空密钥文件等状态）。 */
    var biometricTriggerEpoch by mutableStateOf(0)
        private set

    private var inBackground = false
    private var stoppedWhileLocked = false
    private var suppressNextResumeBiometric = false

    val entries: List<EntryItem>
        get() = snapshot?.entries.orEmpty()

    val topGroups: List<GroupItem>
        get() = snapshot?.topLevelGroups().orEmpty()

    val orderedGroups: List<com.mijian.keepass.core.vault.GroupTreeNode>
        get() = snapshot?.orderedTreeGroups().orEmpty()

    val selectableGroups: List<GroupItem>
        get() = snapshot?.orderedTreeGroups()?.map { it.group }.orEmpty()

    private val processLifecycleObserver = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) {
            inBackground = false
            if (stoppedWhileLocked) {
                stoppedWhileLocked = false
                if (suppressNextResumeBiometric) {
                    suppressNextResumeBiometric = false
                    return
                }
                val currentVault = databaseStore.currentVault()
                vault = currentVault
                if (screen is Screen.Unlock) {
                    if (currentVault != null) {
                        biometricTriggerEpoch++
                        screen = Screen.Unlock(currentVault, autoTriggerBiometric = true)
                    } else {
                        screen = Screen.Setup(canCancel = false)
                    }
                }
            }
        }

        override fun onStop(owner: LifecycleOwner) {
            inBackground = true
            val record = unlockedRecord
            if (record != null) {
                lockEpoch++
                clearLockedUi()
                screen = Screen.Unlock(record, autoTriggerBiometric = true)
                stoppedWhileLocked = false
            } else if (screen is Screen.Unlock) {
                stoppedWhileLocked = true
            }
        }
    }

    init {
        observeSharedSession()
        ProcessLifecycleOwner.get().lifecycle.addObserver(processLifecycleObserver)
    }

    override fun onCleared() {
        ProcessLifecycleOwner.get().lifecycle.removeObserver(processLifecycleObserver)
        super.onCleared()
    }

    fun refreshVault() {
        vault = databaseStore.currentVault()
    }

    fun refreshAfterExternalChange() {
        val current = databaseStore.currentVault()
        vault = current
        if (current == null) {
            clearLockedUi()
            if (screen !is Screen.Setup && screen !is Screen.WebDavOpen) {
                screen = Screen.Setup(canCancel = false)
            }
            return
        }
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

    fun updateBlockScreenshots(enabled: Boolean) {
        appPrefs.blockScreenshots = enabled
        blockScreenshots = enabled
        showMessage(if (enabled) "已开启防截屏与多任务遮罩" else "已关闭防截屏保护")
    }

    fun updateMaskNotes(enabled: Boolean) {
        appPrefs.maskNotes = enabled
        maskNotes = enabled
        showMessage(if (enabled) "查看条目时将默认隐藏备注" else "查看条目时将直接显示备注")
    }

    fun updateAutoBackgroundSync(enabled: Boolean) {
        appPrefs.autoBackgroundSync = enabled
        autoBackgroundSync = enabled
        if (enabled && pendingBackgroundSync) {
            unlockedRecord?.let { scheduleBackgroundSync(it) }
        }
    }

    fun updateWifiOnlySync(enabled: Boolean) {
        appPrefs.wifiOnlySync = enabled
        wifiOnlySync = enabled
        if (!enabled && pendingBackgroundSync) {
            unlockedRecord?.let { scheduleBackgroundSync(it) }
        }
    }

    fun handleIncomingVaultUri(uri: Uri) {
        val displayName = databaseStore.resolveDisplayName(uri)
        if (vault == null) {
            importDatabase(uri)
        } else {
            pendingIncomingImport = PendingVaultImport(uri, displayName)
        }
    }

    fun confirmIncomingVaultImport() {
        val pending = pendingIncomingImport ?: return
        pendingIncomingImport = null
        importDatabase(pending.uri)
    }

    fun dismissIncomingVaultImport() {
        pendingIncomingImport = null
    }

    fun onLaunchingExternalPicker() {
        suppressNextResumeBiometric = true
    }

    fun openVaultSetup(canCancel: Boolean = true) {
        webDavError = null
        unlockError = null
        screen = Screen.Setup(canCancel = canCancel && vault != null)
    }

    fun importDatabase(uri: Uri) {
        if (importing || creatingVault) return
        importing = true
        viewModelScope.launch {
            val previousId = vault?.id
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val newRecord = databaseStore.replaceWithImported(uri)
                    AndroidVaultSession.lock()
                    cleanupOldVaultMetadata(previousId, newRecord.id)
                    newRecord
                }
            }
            importing = false
            result.onSuccess { record ->
                vault = record
                clearLockedUi()
                unlockError = null
                lockEpoch++
                screen = Screen.Unlock(record, autoTriggerBiometric = false)
                showMessage("已设置密码库「${record.name}」")
            }.onFailure {
                showMessage("导入失败：${it.message ?: "无法读取文件"}")
            }
        }
    }

    fun createNewVault(name: String, password: String) {
        if (creatingVault || importing) return
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) {
            showMessage("请填写密码库名称")
            return
        }
        if (password.isEmpty()) {
            showMessage("请设置主密码")
            return
        }
        creatingVault = true
        viewModelScope.launch {
            val previousId = vault?.id
            val result = withContext(Dispatchers.IO) {
                val createPwd = password.toCharArray()
                val unlockPwd = password.toCharArray()
                val temp = File(
                    databaseStore.databasesDir,
                    ".create_${System.currentTimeMillis()}.kdbx"
                )
                try {
                    runCatching {
                        AndroidVaultSession.createDatabase(
                            targetFile = temp,
                            databaseName = trimmedName,
                            password = createPwd
                        )
                        AndroidVaultSession.lock()
                        val record = databaseStore.replaceWithFile(temp, "$trimmedName.kdbx")
                        cleanupOldVaultMetadata(previousId, record.id)
                        val loadedSnapshot = AndroidVaultSession.unlock(record, unlockPwd, null)
                        record to loadedSnapshot
                    }
                } finally {
                    createPwd.fill('\u0000')
                    unlockPwd.fill('\u0000')
                    if (temp.exists()) temp.delete()
                }
            }
            creatingVault = false
            result.onSuccess { (record, loadedSnapshot) ->
                vault = record
                unlockError = null
                if (inBackground) {
                    AndroidVaultSession.lock()
                    clearLockedUi()
                    lockEpoch++
                    screen = Screen.Unlock(record, autoTriggerBiometric = false)
                } else {
                    unlockedRecord = record
                    snapshot = loadedSnapshot
                    selectedGroupId = null
                    searchQuery = ""
                    syncConflict = null
                    screen = Screen.Vault
                    showMessage("已创建密码库「${record.name}」")
                }
            }.onFailure {
                showMessage("创建失败：${it.message ?: "无法创建密码库"}")
            }
        }
    }

    fun removeVault() {
        val currentId = vault?.id
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                AndroidVaultSession.lock()
                val clearedId = databaseStore.clearVault()
                listOfNotNull(currentId, clearedId).distinct().forEach { id ->
                    biometricStore.remove(id)
                    syncStore.remove(id)
                }
            }
            clearLockedUi()
            vault = null
            lastSyncTimeMillis = 0L
            backgroundSyncStatus = null
            pendingBackgroundSync = false
            unlockError = null
            lockEpoch++
            screen = Screen.Setup(canCancel = false)
            showMessage("已移除密码库")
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
            vault = databaseStore.currentVault() ?: record
            lastSyncTimeMillis = appPrefs.lastSyncTime(record.id)
            if (inBackground) {
                AndroidVaultSession.lock()
                clearLockedUi()
                lockEpoch++
                screen = Screen.Unlock(record, autoTriggerBiometric = true)
            } else {
                unlockedRecord = record
                snapshot = loadedSnapshot
                selectedGroupId = null
                searchQuery = ""
                syncConflict = null
                screen = Screen.Vault
                val stale = System.currentTimeMillis() - lastSyncTimeMillis > 60_000L
                if (autoBackgroundSync && syncStore.hasConfig(record.id) && (pendingBackgroundSync || stale)) {
                    scheduleBackgroundSync(record, SyncDirection.AUTO)
                }
            }
        }
    }

    fun lock() {
        val target = unlockedRecord ?: vault ?: databaseStore.currentVault()
        clearLockedUi()
        unlockError = null
        lockEpoch++
        screen = if (target != null && target.file.exists()) {
            Screen.Unlock(target, autoTriggerBiometric = false)
        } else {
            vault = null
            Screen.Setup(canCancel = false)
        }
        viewModelScope.launch { AndroidVaultSession.lock() }
        showMessage("密码库已锁定")
    }

    private fun clearLockedUi() {
        unlockedRecord = null
        snapshot = null
        selectedGroupId = null
        searchQuery = ""
        syncConflict = null
    }

    private fun cleanupOldVaultMetadata(previousId: String?, newId: String) {
        listOfNotNull(previousId, newId).distinct().forEach { id ->
            biometricStore.remove(id)
            syncStore.remove(id)
            appPrefs.clearSyncTime(id)
        }
        lastSyncTimeMillis = 0L
        backgroundSyncStatus = null
        pendingBackgroundSync = false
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
        val record = databaseStore.currentVault()?.takeIf { it.id == ref.id } ?: return
        val loaded = runCatching { AndroidVaultSession.snapshot() }.getOrNull() ?: return
        if (inBackground) return
        vault = record
        unlockedRecord = record
        snapshot = loaded
        selectedGroupId = null
        searchQuery = ""
        if (screen is Screen.Unlock) {
            screen = Screen.Vault
        }
    }

    private fun syncSharedLock() {
        val record = unlockedRecord ?: return
        clearLockedUi()
        lockEpoch++
        screen = Screen.Unlock(record, autoTriggerBiometric = true)
    }

    fun selectGroup(groupId: String?) {
        selectedGroupId = groupId
    }

    fun openEntry(entryId: String) {
        screen = Screen.EntryDetail(entryId)
    }

    fun openAddEntry(groupId: String? = selectedGroupId) {
        if (unlockedRecord == null) {
            showMessage("请先解锁密码库")
            return
        }
        screen = Screen.AddEntry(groupId)
    }

    fun openEditEntry(entryId: String) {
        if (unlockedRecord == null) {
            showMessage("请先解锁密码库")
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
                unlockedRecord?.let { record ->
                    databaseStore.touch(record)
                    scheduleBackgroundSync(record)
                }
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
                unlockedRecord?.let { record ->
                    databaseStore.touch(record)
                    scheduleBackgroundSync(record)
                }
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
                scheduleBackgroundSync(record)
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
                unlockedRecord?.let { record ->
                    databaseStore.touch(record)
                    scheduleBackgroundSync(record)
                }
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
                unlockedRecord?.let { record ->
                    databaseStore.touch(record)
                    scheduleBackgroundSync(record)
                }
            }.onFailure {
                showMessage("重命名失败：${it.message ?: "无法写入数据库"}")
            }
        }
    }

    fun deleteGroup(group: GroupItem, moveEntriesToParent: Boolean = false) {
        if (saving) return
        saving = true
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    AndroidVaultSession.deleteGroup(group.id, moveEntriesToParent)
                    AndroidVaultSession.snapshot()
                }
            }
            saving = false
            result.onSuccess { updated ->
                if (!inBackground) {
                    val removedIds = if (moveEntriesToParent) {
                        setOf(group.id)
                    } else {
                        snapshot?.groupIdsIncluding(group.id).orEmpty()
                    }
                    if (selectedGroupId in removedIds) {
                        selectedGroupId = group.parentId?.takeUnless { updated.isRootGroup(it) }
                    }
                    snapshot = updated
                    showMessage(
                        if (moveEntriesToParent) {
                            "已删除分组「${group.title}」，条目已移至上级分组"
                        } else {
                            "已删除分组「${group.title}」"
                        }
                    )
                }
                unlockedRecord?.let { record ->
                    databaseStore.touch(record)
                    scheduleBackgroundSync(record)
                }
            }.onFailure {
                showMessage("删除分组失败：${it.message ?: "无法写入数据库"}")
            }
        }
    }

    fun moveEntries(entryIds: List<String>, targetGroupId: String?) {
        if (saving || entryIds.isEmpty()) return
        saving = true
        val targetName = targetGroupId?.let { snapshot?.groupById(it)?.title?.ifBlank { "未命名分组" } } ?: "根分组"
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    AndroidVaultSession.moveEntries(entryIds, targetGroupId)
                    AndroidVaultSession.snapshot()
                }
            }
            saving = false
            result.onSuccess { updated ->
                if (!inBackground) {
                    snapshot = updated
                    showMessage(
                        if (entryIds.size == 1) "已移至「$targetName」"
                        else "已将 ${entryIds.size} 个条目移至「$targetName」"
                    )
                }
                unlockedRecord?.let { record ->
                    databaseStore.touch(record)
                    scheduleBackgroundSync(record)
                }
            }.onFailure {
                showMessage("移动失败：${it.message ?: "无法写入数据库"}")
            }
        }
    }

    fun canHandleBack(): Boolean = when (val current = screen) {
        is Screen.Unlock -> false
        is Screen.Setup -> current.canCancel
        else -> true
    }

    fun goBack() {
        when (val current = screen) {
            is Screen.EntryDetail -> screen = Screen.Vault
            is Screen.AddEntry -> screen = Screen.Vault
            is Screen.EditEntry -> screen = Screen.EntryDetail(current.entryId)
            is Screen.Settings -> {
                screen = if (unlockedRecord != null) {
                    Screen.Vault
                } else {
                    vault?.let { Screen.Unlock(it, autoTriggerBiometric = false) }
                        ?: Screen.Setup(canCancel = false)
                }
            }
            is Screen.Vault -> lock()
            is Screen.WebDavOpen -> screen = Screen.Setup(canCancel = current.returnCanCancel)
            is Screen.Setup -> {
                if (current.canCancel) {
                    screen = if (unlockedRecord != null) {
                        Screen.Settings
                    } else {
                        vault?.let { Screen.Unlock(it, autoTriggerBiometric = false) }
                            ?: Screen.Setup(canCancel = false)
                    }
                }
            }
            is Screen.Unlock -> Unit
        }
    }

    fun selectTab(index: Int) {
        if (unlockedRecord == null) return
        screen = when (index) {
            0 -> Screen.Vault
            else -> Screen.Settings
        }
    }

    fun visibleEntries(): List<EntryItem> {
        val current = snapshot ?: return emptyList()
        val base = current.entriesInGroup(selectedGroupId)
        return base.searchFuzzy(searchQuery, fallbackOrder = sortOrder)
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

    fun openWebDavScreen(returnCanCancel: Boolean = false) {
        webDavError = null
        screen = Screen.WebDavOpen(returnCanCancel = returnCanCancel)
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
        val previousId = vault?.id
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { downloadWebDavDatabase(config, previousId) }
            }
            webDavBusy = false
            result.onSuccess { record ->
                vault = record
                clearLockedUi()
                unlockError = null
                lockEpoch++
                screen = Screen.Unlock(record, autoTriggerBiometric = false)
                showMessage("已从 WebDAV 设置密码库「${record.name}」")
            }.onFailure {
                webDavError = "打开失败：${it.message ?: "无法下载数据库"}"
            }
        }
    }

    private suspend fun downloadWebDavDatabase(
        config: WebDavConfig,
        previousId: String?
    ): DatabaseRecord {
        if (config.remotePath.isBlank()) {
            throw IOException("请选择要打开的数据库文件")
        }
        val fileName = config.remotePath.substringAfterLast('/').ifBlank { "vault.kdbx" }
        val temp = File(
            databaseStore.databasesDir,
            ".webdav_download_${System.currentTimeMillis()}.tmp"
        )
        try {
            val remoteInfo = webDavClient.downloadWithMetadata(config, temp)
            if (!WebDavSyncService.isKdbxFile(temp)) {
                throw IOException("云端文件不是有效的 KDBX 数据库")
            }
            AndroidVaultSession.lock()
            val record = databaseStore.replaceWithFile(
                sourceFile = temp,
                displayFileName = fileName,
                lastModified = remoteInfo.lastModified
            )
            cleanupOldVaultMetadata(previousId, record.id)
            syncStore.save(record.id, config)
            syncStore.saveBaseline(
                record.id,
                WebDavSyncService.createBaseline(record.file, remoteInfo)
            )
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
            showMessage("请先解锁密码库")
            return
        }
        val config = syncStore.load(record.id) ?: run {
            showMessage("请先配置 WebDAV")
            return
        }
        if (syncBusy || backgroundSyncing) return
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
                        conflictDirectory = databaseStore.conflictsDir,
                        beforeLocalReplace = {
                            if (AndroidVaultSession.activeRef?.id == record.id) {
                                runBlocking { AndroidVaultSession.lock() }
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
                        recordSyncCompleted(record.id)
                        showMessage(outcome.message)
                    }
                    is SyncOutcome.Uploaded -> {
                        syncStore.saveBaseline(record.id, outcome.baseline)
                        recordSyncCompleted(record.id)
                        showMessage(outcome.message)
                    }
                    is SyncOutcome.Downloaded -> {
                        syncStore.saveBaseline(record.id, outcome.baseline)
                        recordSyncCompleted(record.id)
                        databaseStore.touch(record)
                        clearLockedUi()
                        vault = databaseStore.currentVault() ?: record
                        lockEpoch++
                        screen = Screen.Unlock(record, autoTriggerBiometric = true)
                        showMessage(outcome.message)
                    }
                    is SyncOutcome.Conflict -> {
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

    /**
     * 本地优先保存后在后台异步执行 WebDAV 同步，不阻塞前台编辑与查看；
     * 默认使用带冲突保护的 [SyncDirection.UPLOAD]（不会覆盖远端，也不会在刚修改后误下载锁定），
     * 解锁后的低频同步检查则显式传入 [SyncDirection.AUTO]。
     */
    private fun scheduleBackgroundSync(
        record: DatabaseRecord,
        direction: SyncDirection = SyncDirection.UPLOAD
    ) {
        if (!autoBackgroundSync) return
        val config = syncStore.load(record.id) ?: return
        if (syncBusy || backgroundSyncing) {
            pendingBackgroundSync = true
            return
        }
        val appContext = getApplication<Application>()
        if (wifiOnlySync && !NetworkStatus.isWifiConnected(appContext)) {
            pendingBackgroundSync = true
            backgroundSyncStatus = "已本地保存，等待 Wi-Fi 后自动同步"
            return
        }
        if (!NetworkStatus.isOnline(appContext)) {
            pendingBackgroundSync = true
            backgroundSyncStatus = "已本地保存，联网后可自动同步"
            return
        }

        pendingBackgroundSync = false
        backgroundSyncing = true
        backgroundSyncStatus = "正在后台同步云端…"
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val baseline = syncStore.loadBaseline(record.id)
                    syncService.sync(
                        config = config,
                        localFile = record.file,
                        direction = direction,
                        baseline = baseline,
                        conflictDirectory = databaseStore.conflictsDir,
                        beforeLocalReplace = {
                            if (AndroidVaultSession.activeRef?.id == record.id) {
                                runBlocking { AndroidVaultSession.lock() }
                            }
                        }
                    )
                }
            }
            backgroundSyncing = false
            result.onSuccess { outcome ->
                when (outcome) {
                    is SyncOutcome.UpToDate, is SyncOutcome.Uploaded -> {
                        val baseline = when (outcome) {
                            is SyncOutcome.UpToDate -> outcome.baseline
                            is SyncOutcome.Uploaded -> outcome.baseline
                            else -> return@onSuccess
                        }
                        syncStore.saveBaseline(record.id, baseline)
                        recordSyncCompleted(record.id)
                    }
                    is SyncOutcome.Downloaded -> {
                        syncStore.saveBaseline(record.id, outcome.baseline)
                        recordSyncCompleted(record.id)
                        databaseStore.touch(record)
                        clearLockedUi()
                        vault = databaseStore.currentVault() ?: record
                        lockEpoch++
                        screen = Screen.Unlock(record, autoTriggerBiometric = true)
                        showMessage("云端存在较新版本，已自动下载更新，请重新解锁")
                    }
                    is SyncOutcome.Conflict -> {
                        syncConflict = SyncConflictInfo(
                            message = outcome.message,
                            conflictCopyName = outcome.conflictCopy?.name
                        )
                        backgroundSyncStatus = "检测到云端同步冲突，请前往设置处理"
                        showMessage("云端同步发现冲突，请前往「设置 → 云同步」处理")
                    }
                }
                if (pendingBackgroundSync && unlockedRecord?.id == record.id && syncConflict == null) {
                    scheduleBackgroundSync(record)
                }
            }.onFailure {
                pendingBackgroundSync = true
                backgroundSyncStatus = "本地已保存，后台同步暂未成功"
            }
        }
    }

    private fun recordSyncCompleted(databaseId: String) {
        val now = System.currentTimeMillis()
        appPrefs.recordSyncTime(databaseId, now)
        lastSyncTimeMillis = now
        pendingBackgroundSync = false
        backgroundSyncStatus = null
    }
}
