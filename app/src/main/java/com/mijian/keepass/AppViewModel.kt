package com.mijian.keepass

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kunzisoft.keepass.database.element.Entry
import com.kunzisoft.keepass.database.element.Field
import com.kunzisoft.keepass.database.element.Group
import com.mijian.keepass.data.DatabaseRecord
import com.mijian.keepass.data.DatabaseStore
import com.mijian.keepass.data.ExtraFields
import com.mijian.keepass.data.SyncConfigStore
import com.mijian.keepass.data.VaultRepository
import com.mijian.keepass.data.WebDavClient
import com.mijian.keepass.data.WebDavConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.Collator
import java.util.Locale

sealed interface Screen {
    data object Home : Screen
    data class Unlock(val record: DatabaseRecord) : Screen
    data object Vault : Screen
    data class EntryDetail(val entry: Entry) : Screen
    data class AddEntry(val group: Group?) : Screen
    data class EditEntry(val entry: Entry) : Screen
    data object Settings : Screen
    data object WebDavOpen : Screen
}

data class UiMessage(val text: String, val id: Long = System.nanoTime())

enum class SyncMode { AUTO, UPLOAD, DOWNLOAD }

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val databaseStore = DatabaseStore(application)
    private val syncStore = SyncConfigStore(application)
    private val webDavClient = WebDavClient()
    private val collator = Collator.getInstance(Locale.CHINA)

    var databases by mutableStateOf<List<DatabaseRecord>>(emptyList())
        private set

    var screen by mutableStateOf<Screen>(Screen.Home)
        private set

    var unlockedRecord by mutableStateOf<DatabaseRecord?>(null)
        private set

    var entries by mutableStateOf<List<Entry>>(emptyList())
        private set

    var groups by mutableStateOf<List<Group>>(emptyList())
        private set

    var selectedGroup by mutableStateOf<Group?>(null)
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

    init {
        refreshDatabases()
        openLastDatabase()
    }

    /**
     * 启动时直接进入最近使用数据库的解锁页，符合 KeePass 类应用的习惯。
     * 用户可通过返回键回到数据库列表。
     */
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
            entries = sortEntries(VaultRepository.allEntries())
            groups = VaultRepository.topGroups()
        }
    }

    fun showMessage(text: String) {
        message = UiMessage(text)
    }

    fun consumeMessage(id: Long) {
        if (message?.id == id) message = null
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
        val session = VaultRepository.session
        if (session != null && session.record.id == record.id) {
            unlockedRecord = session.record
            entries = sortEntries(VaultRepository.allEntries())
            groups = VaultRepository.topGroups()
            selectedGroup = null
            searchQuery = ""
            screen = Screen.Vault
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
                    VaultRepository.unlock(
                        getApplication(),
                        record,
                        passwordChars,
                        keyFileData
                    )
                    VaultRepository.allEntries()
                }.also {
                    passwordChars.fill('\u0000')
                }
            }
            unlocking = false
            result.onSuccess { allEntries ->
                databaseStore.touch(record)
                if (inBackground) {
                    // 解锁期间已切到后台，不要在后台保留已解锁的数据库
                    VaultRepository.lock()
                    entries = emptyList()
                    groups = emptyList()
                    selectedGroup = null
                    searchQuery = ""
                    screen = Screen.Unlock(record)
                } else {
                    unlockedRecord = record
                    entries = sortEntries(allEntries)
                    groups = VaultRepository.topGroups()
                    selectedGroup = null
                    searchQuery = ""
                    screen = Screen.Vault
                }
                refreshDatabases()
            }.onFailure {
                unlockError = friendlyUnlockError(it)
            }
        }
    }

    fun lock(goHome: Boolean = true) {
        VaultRepository.lock()
        unlockedRecord = null
        entries = emptyList()
        groups = emptyList()
        selectedGroup = null
        searchQuery = ""
        if (goHome) screen = Screen.Home
        showMessage("数据库已锁定")
    }

    fun onAppForeground() {
        inBackground = false
    }

    /**
     * 应用进入后台时立即锁定，返回前台后停留在该数据库的解锁页。
     */
    fun lockForBackground() {
        inBackground = true
        lockEpoch++
        val record = unlockedRecord ?: return
        VaultRepository.lock()
        unlockedRecord = null
        entries = emptyList()
        groups = emptyList()
        selectedGroup = null
        searchQuery = ""
        screen = Screen.Unlock(record)
    }

    fun selectGroup(group: Group?) {
        selectedGroup = group
    }

    fun openEntry(entry: Entry) {
        screen = Screen.EntryDetail(entry)
    }

    /**
     * 打开新建条目表单。默认落在当前选中的分组，没有选中则交给根分组。
     */
    fun openAddEntry(group: Group? = selectedGroup) {
        if (VaultRepository.session == null) {
            showMessage("请先解锁数据库")
            return
        }
        screen = Screen.AddEntry(group)
    }

    /**
     * 新建条目并立即写回本地 KDBX 文件。
     * 写入失败时回滚内存中的改动，避免界面出现文件里并不存在的条目。
     */
    fun addEntry(
        group: Group?,
        title: String,
        username: String,
        password: CharArray,
        url: String,
        notes: String,
        iconId: Int,
        extraFields: List<Field> = emptyList()
    ) {
        if (saving) return
        if (title.isBlank()) {
            showMessage("请填写条目标题")
            return
        }
        validateExtraFields(extraFields)?.let {
            showMessage(it)
            return
        }
        saving = true
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val targetGroup = group
                        ?: VaultRepository.rootGroup()
                        ?: throw IllegalStateException("数据库根分组不可用")
                    val entry = VaultRepository.createEntry(
                        group = targetGroup,
                        title = title,
                        username = username,
                        password = password,
                        url = url,
                        notes = notes,
                        iconId = iconId,
                        extraFields = extraFields
                    )
                    try {
                        VaultRepository.save(getApplication())
                    } catch (error: Exception) {
                        targetGroup.removeChildEntry(entry)
                        throw error
                    }
                    VaultRepository.allEntries()
                }.also {
                    password.fill('\u0000')
                }
            }
            saving = false
            result.onSuccess { allEntries ->
                if (!inBackground) {
                    entries = sortEntries(allEntries)
                    groups = VaultRepository.topGroups()
                    selectedGroup = null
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

    fun openEditEntry(entry: Entry) {
        if (VaultRepository.session == null) {
            showMessage("请先解锁数据库")
            return
        }
        screen = Screen.EditEntry(entry)
    }

    /**
     * 更新条目并写回文件。写盘失败时把字段恢复成修改前的值，
     * 避免内存与文件不一致。
     */
    fun updateEntry(
        entry: Entry,
        group: Group?,
        title: String,
        username: String,
        password: CharArray,
        url: String,
        notes: String,
        iconId: Int?,
        extraFields: List<Field>
    ) {
        if (saving) return
        if (title.isBlank()) {
            showMessage("请填写条目标题")
            return
        }
        validateExtraFields(extraFields)?.let {
            showMessage(it)
            return
        }
        saving = true
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val oldTitle = entry.title
                    val oldUsername = entry.username
                    val oldPassword = entry.password.copyOf()
                    val oldUrl = entry.url
                    val oldNotes = entry.notes
                    val oldParent = entry.parent
                    val oldIcon = entry.icon
                    val oldExtraFields = ExtraFields.editable(entry).map { Field(it) }
                    try {
                        VaultRepository.updateEntry(
                            entry = entry,
                            group = group,
                            title = title,
                            username = username,
                            password = password,
                            url = url,
                            notes = notes,
                            iconId = iconId,
                            extraFields = extraFields
                        )
                        VaultRepository.save(getApplication())
                    } catch (error: Exception) {
                        VaultRepository.updateEntry(
                            entry = entry,
                            group = oldParent,
                            title = oldTitle,
                            username = oldUsername,
                            password = oldPassword,
                            url = oldUrl,
                            notes = oldNotes,
                            iconId = null,
                            extraFields = oldExtraFields
                        )
                        entry.icon = oldIcon
                        oldPassword.fill('\u0000')
                        throw error
                    }
                    VaultRepository.allEntries()
                }.also {
                    password.fill('\u0000')
                }
            }
            saving = false
            result.onSuccess { allEntries ->
                if (!inBackground) {
                    entries = sortEntries(allEntries)
                    groups = VaultRepository.topGroups()
                    screen = Screen.EntryDetail(entry)
                    showMessage("修改已保存")
                }
                unlockedRecord?.let { databaseStore.touch(it) }
            }.onFailure {
                showMessage("保存失败：${it.message ?: "无法写入数据库"}")
            }
        }
    }

    /**
     * 删除条目并写回文件。写盘失败时把条目放回原分组。
     */
    fun deleteEntry(entry: Entry) {
        if (saving) return
        val record = unlockedRecord ?: return
        val titleText = entry.title
        saving = true
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val parent = entry.parent
                    VaultRepository.deleteEntry(entry)
                    try {
                        VaultRepository.save(getApplication())
                    } catch (error: Exception) {
                        if (parent != null) {
                            parent.addChildEntry(entry)
                            entry.parent = parent
                        }
                        throw error
                    }
                    VaultRepository.allEntries()
                }
            }
            saving = false
            result.onSuccess { allEntries ->
                if (!inBackground) {
                    entries = sortEntries(allEntries)
                    groups = VaultRepository.topGroups()
                    selectedGroup = null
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

    fun goBack() {
        screen = when (val current = screen) {
            is Screen.EntryDetail -> Screen.Vault
            is Screen.AddEntry -> Screen.Vault
            is Screen.EditEntry -> Screen.EntryDetail(current.entry)
            is Screen.Unlock -> Screen.Home
            is Screen.Vault -> {
                lock(goHome = true)
                Screen.Home
            }
            is Screen.Settings -> {
                if (VaultRepository.session != null) Screen.Vault else Screen.Home
            }
            is Screen.WebDavOpen -> Screen.Home
            is Screen.Home -> Screen.Home
        }
    }

    fun selectTab(index: Int) {
        screen = when (index) {
            0 -> if (VaultRepository.session != null) Screen.Vault else Screen.Home
            else -> Screen.Settings
        }
    }

    fun visibleEntries(): List<Entry> {
        val base = selectedGroup?.let { VaultRepository.collectEntries(it) } ?: entries
        val query = searchQuery.trim()
        val filtered = if (query.isEmpty()) base else base.filter { entryMatches(it, query) }
        return sortEntries(filtered)
    }

    private fun entryMatches(entry: Entry, query: String): Boolean {
        if (entry.title.contains(query, ignoreCase = true)) return true
        if (entry.username.contains(query, ignoreCase = true)) return true
        if (entry.url.contains(query, ignoreCase = true)) return true
        if (entry.notes.contains(query, ignoreCase = true)) return true
        if (entry.tags.toStringList().any { it.contains(query, ignoreCase = true) }) return true
        return entry.getExtraFields().any { field ->
            field.name.contains(query, ignoreCase = true) ||
                field.protectedValue.toString().contains(query, ignoreCase = true)
        }
    }

    private fun sortEntries(source: List<Entry>): List<Entry> {
        return source.sortedWith { a, b -> collator.compare(a.title, b.title) }
    }

    private fun validateExtraFields(fields: List<Field>): String? {
        if (fields.any { it.name.isBlank() && it.protectedValue.length() > 0 }) {
            return "请填写自定义字段名称"
        }
        if (fields.any {
                it.name.isNotBlank() &&
                    (ExtraFields.isReserved(it.name) || ExtraFields.isStandard(it.name))
            }
        ) {
            return "自定义字段名称不可用"
        }
        val names = fields.filter { it.name.isNotBlank() }
            .map { it.name.trim().lowercase(Locale.ROOT) }
        if (names.size != names.distinct().size) {
            return "自定义字段名称不能重复"
        }
        return null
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
                unlockedRecord = null
                entries = emptyList()
                groups = emptyList()
                screen = Screen.Unlock(record)
            }.onFailure {
                webDavError = "打开失败：${it.message ?: "无法下载数据库"}"
            }
        }
    }

    private fun downloadWebDavDatabase(config: WebDavConfig): DatabaseRecord {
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
            webDavClient.download(config, temp)
            if (!isKdbx(temp)) {
                throw IOException("云端文件不是有效的 KDBX 数据库")
            }
            if (VaultRepository.session?.record?.id == target.name) {
                VaultRepository.lock()
            }
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            databaseStore.setRemoteMapping(remoteUrl, target.name)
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
                .onFailure { showMessage("连接失败：${it.message ?: "请检查服务器地址" }") }
        }
    }

    fun sync(mode: SyncMode) {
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
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { performSync(record, config, mode) }
            }
            syncBusy = false
            result.onSuccess { msg ->
                if (msg.contains("重新解锁")) {
                    unlockedRecord = null
                    entries = emptyList()
                    groups = emptyList()
                    screen = Screen.Home
                    refreshDatabases()
                }
                showMessage(msg)
            }.onFailure { showMessage("同步失败：${it.message ?: "网络错误"}") }
        }
    }

    private fun performSync(record: DatabaseRecord, config: WebDavConfig, mode: SyncMode): String {
        val localFile = record.file
        if (!localFile.exists()) throw IOException("本地数据库文件不存在")

        return when (mode) {
            SyncMode.UPLOAD -> {
                webDavClient.upload(config, localFile)
                "已上传到云端"
            }
            SyncMode.DOWNLOAD -> {
                downloadAndReplace(record, config)
                "已从云端更新，请重新解锁"
            }
            SyncMode.AUTO -> {
                val remote = webDavClient.info(config)
                if (!remote.exists) {
                    webDavClient.upload(config, localFile)
                    return "云端尚无文件，已上传本地数据库"
                }
                val remoteTime = remote.lastModified
                    ?: throw IOException("服务器未返回修改时间，请手动选择上传或下载")
                val localTime = localFile.lastModified()
                if (remoteTime > localTime + 2_000) {
                    downloadAndReplace(record, config, remoteTime)
                    "已从云端更新，请重新解锁"
                } else if (localTime > remoteTime + 2_000) {
                    webDavClient.upload(config, localFile)
                    "已上传本地更改"
                } else {
                    "云端已是最新"
                }
            }
        }
    }

    private fun downloadAndReplace(
        record: DatabaseRecord,
        config: WebDavConfig,
        remoteModified: Long? = null
    ) {
        val localFile = record.file
        val temp = File(localFile.parentFile, "${localFile.name}.download")
        try {
            webDavClient.download(config, temp)
            if (!isKdbx(temp)) {
                throw IOException("云端文件不是有效的 KDBX 数据库")
            }
            val wasUnlocked = VaultRepository.session?.record?.id == record.id
            if (wasUnlocked) {
                VaultRepository.lock()
            }
            if (!temp.renameTo(localFile)) {
                temp.copyTo(localFile, overwrite = true)
                temp.delete()
            }
            localFile.setLastModified(remoteModified ?: System.currentTimeMillis())
            if (VaultRepository.session?.record?.id == record.id) {
                VaultRepository.lock()
            }
            databaseStore.touch(record)
            refreshDatabases()
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    private fun isKdbx(file: File): Boolean {
        if (file.length() < 12) return false
        return try {
            val header = ByteArray(4)
            file.inputStream().use { it.read(header) }
            header.contentEquals(byteArrayOf(0x03, 0xD9.toByte(), 0xA2.toByte(), 0x9A.toByte()))
        } catch (_: Exception) {
            false
        }
    }
}
