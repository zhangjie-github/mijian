package com.mijian.keepass.vault.kdbx

import com.kunzisoft.keepass.database.crypto.kdf.Argon2Kdf
import com.kunzisoft.keepass.database.crypto.kdf.Limits
import com.kunzisoft.keepass.database.element.Database
import com.kunzisoft.keepass.database.element.Entry
import com.kunzisoft.keepass.database.element.Field
import com.kunzisoft.keepass.database.element.Group
import com.kunzisoft.keepass.database.element.MasterCredential
import com.kunzisoft.keepass.database.element.entry.EntryKDBX
import com.kunzisoft.keepass.database.element.icon.IconImage
import com.kunzisoft.keepass.database.element.icon.IconImageStandard
import com.kunzisoft.keepass.database.element.node.NodeIdUUID
import com.kunzisoft.keepass.database.element.security.ProtectedString
import com.mijian.keepass.core.io.AtomicFileWriter
import com.mijian.keepass.core.passkey.PasskeyFields
import com.mijian.keepass.core.passkey.PasskeyMeta
import com.mijian.keepass.core.passkey.PasskeyRecord
import com.mijian.keepass.core.vault.CustomFieldMeta
import com.mijian.keepass.core.vault.DatabaseRef
import com.mijian.keepass.core.vault.EntryDraft
import com.mijian.keepass.core.vault.EntryItem
import com.mijian.keepass.core.vault.EntryMutation
import com.mijian.keepass.core.vault.FieldDraft
import com.mijian.keepass.core.vault.GroupItem
import com.mijian.keepass.core.vault.GroupMutation
import com.mijian.keepass.core.vault.KeepassIcons
import com.mijian.keepass.core.vault.SaveOptions
import com.mijian.keepass.core.vault.TotpCode
import com.mijian.keepass.core.vault.UnlockCredential
import com.mijian.keepass.core.vault.VaultEngine
import com.mijian.keepass.core.vault.VaultSession
import com.mijian.keepass.core.vault.VaultSnapshot
import java.io.File
import java.io.FileInputStream
import java.util.UUID

/**
 * One opened KDBX database.
 *
 * Holds the mutable platform database object and the composite key so that
 * saving does not need the master password again.
 */
class KdbxVaultSession(
    override val ref: DatabaseRef,
    val database: Database,
    val credential: MasterCredential
) : VaultSession

/**
 * KDBX-backed [VaultEngine] shared by every JVM platform.
 *
 * It only needs a cache directory for temporary binary data, so Android and
 * desktop run exactly the same code path for opening, editing and saving.
 */
class KdbxVaultEngine(
    private val cacheDirectory: File
) : VaultEngine {

    init {
        cacheDirectory.mkdirs()
    }

    /**
     * Creates and saves a brand-new KDBX 4 (Argon2id + AES-256) database at [targetFile].
     * Always wipes [credential] before returning.
     */
    fun createDatabase(
        targetFile: File,
        databaseName: String,
        credential: UnlockCredential
    ) {
        val trimmedName = databaseName.trim().ifBlank { "我的密码库" }
        val database = Database()
        val masterCredential = MasterCredential(
            credential.password,
            credential.keyFileData
        )
        val cacheFile = File(
            cacheDirectory,
            "kdbx_create_${System.currentTimeMillis()}.cache"
        )
        try {
            database.createData(
                databaseName = trimmedName,
                rootName = trimmedName,
                templateGroupName = null
            )
            database.kdfEngine = Argon2Kdf(Argon2Kdf.Type.ARGON2_ID).apply {
                parameters = defaultParameters
                randomize()
            }
            AtomicFileWriter.write(targetFile.toPath()) { output ->
                database.saveData(
                    cacheFile = cacheFile,
                    databaseOutputStream = { output },
                    masterCredential = masterCredential,
                    challengeResponseRetriever = { _, _ -> ByteArray(0) },
                    limits = buildLimits()
                )
            }
        } finally {
            if (cacheFile.exists()) cacheFile.delete()
            runCatching { database.clearAndClose(cacheDirectory) }
            masterCredential.clear()
            credential.close()
        }
    }

    override suspend fun unlock(
        ref: DatabaseRef,
        credential: UnlockCredential
    ): KdbxVaultSession {
        val database = Database()
        val masterCredential = MasterCredential(
            credential.password,
            credential.keyFileData
        )

        try {
            FileInputStream(File(ref.filePath)).use { input ->
                database.loadData(
                    databaseStream = input,
                    masterCredential = masterCredential,
                    challengeResponseRetriever = { _, _ -> ByteArray(0) },
                    // Writing back requires the database to stay writable.
                    readOnly = false,
                    allowUserVerification = true,
                    cacheDirectory = cacheDirectory,
                    limits = buildLimits(),
                    fixDuplicateUUID = true,
                    progressTaskUpdater = null
                )
            }
        } catch (error: Exception) {
            runCatching { database.clearAndClose(cacheDirectory) }
            masterCredential.clear()
            throw error
        }

        return KdbxVaultSession(ref, database, masterCredential)
    }

    override fun snapshot(session: VaultSession): VaultSnapshot {
        val active = session.asKdbx()
        val groups = mutableListOf<GroupItem>()
        val entries = mutableListOf<EntryItem>()

        fun visit(group: Group) {
            groups += group.toItem()
            group.getChildEntries().forEach { entries += it.toItem() }
            group.getChildGroups().forEach { visit(it) }
        }

        val root = active.database.rootGroup
        root?.let { visit(it) }
        return VaultSnapshot(
            groups = groups,
            entries = entries,
            customIcons = collectCustomIcons(active.database),
            rootGroupId = root?.nodeIdKDBX?.id?.toString()
        )
    }

    /**
     * Custom icons live in the database icon pool as raw image bytes (usually
     * PNG). Copying them into the snapshot keeps the UI free of database
     * handles, and the pool is small enough that this stays cheap.
     */
    private fun collectCustomIcons(database: Database): Map<String, ByteArray> {
        val result = LinkedHashMap<String, ByteArray>()
        runCatching {
            database.doForEachCustomIcons { icon, binary ->
                val bytes = runCatching {
                    binary.getUnGzipInputDataStream(database.binaryCache).use { it.readBytes() }
                }.getOrNull()
                if (bytes != null && bytes.isNotEmpty()) {
                    result[icon.uuid.toString()] = bytes
                }
            }
        }
        return result
    }

    override fun createEntry(
        session: VaultSession,
        draft: EntryDraft
    ): EntryMutation {
        val database = session.asKdbx().database
        val group = draft.groupId
            ?.let { database.findGroup(it) }
            ?: database.rootGroup
            ?: throw IllegalStateException("数据库根分组不可用")

        val entry = Entry(EntryKDBX())
        applyDraft(entry, draft, isNew = true)
        database.addEntryTo(entry, group)
        entry.touch(modified = true, touchParents = true)

        return EntryMutation(entry.toItem()) {
            database.removeEntryFrom(entry, group)
            group.touch(modified = true, touchParents = true)
        }
    }

    override fun updateEntry(
        session: VaultSession,
        entryId: String,
        draft: EntryDraft
    ): EntryMutation {
        val database = session.asKdbx().database
        val entry = database.findEntry(entryId)
            ?: throw IllegalStateException("条目不存在")

        val oldTitle = entry.title
        val oldUsername = entry.username
        val oldPassword = entry.password.copyOf()
        val oldUrl = entry.url
        val oldNotes = entry.notes
        val oldIcon = entry.icon
        val oldParent = entry.parent
        val oldEditableFields = ExtraFields.editable(entry).map { Field(it) }

        applyDraft(entry, draft, isNew = false)

        draft.groupId?.let { targetGroupId ->
            val targetGroup = database.findGroup(targetGroupId)
            val currentParent = entry.parent
            if (targetGroup != null &&
                currentParent?.nodeIdKDBX?.id?.toString() != targetGroupId
            ) {
                currentParent?.let {
                    database.removeEntryFrom(entry, it)
                    it.touch(modified = true, touchParents = true)
                }
                database.addEntryTo(entry, targetGroup)
            }
        }
        entry.touch(modified = true, touchParents = true)

        return EntryMutation(
            item = entry.toItem(),
            rollback = {
                entry.title = oldTitle
                entry.username = oldUsername
                entry.password = oldPassword.copyOf()
                entry.url = oldUrl
                entry.notes = oldNotes
                entry.icon = oldIcon
                entry.getExtraFields()
                    .filterNot { ExtraFields.isReserved(it.name) }
                    .forEach { entry.entryKDBX?.removeField(it.name) }
                oldEditableFields.forEach { entry.putExtraField(Field(it)) }

                val currentParent = entry.parent
                if (oldParent != null && currentParent?.nodeId != oldParent.nodeId) {
                    currentParent?.let {
                        database.removeEntryFrom(entry, it)
                        it.touch(modified = true, touchParents = true)
                    }
                    database.addEntryTo(entry, oldParent)
                }
                entry.touch(modified = true, touchParents = true)
                oldPassword.fill('\u0000')
            },
            commit = {
                oldPassword.fill('\u0000')
            }
        )
    }

    override fun deleteEntry(
        session: VaultSession,
        entryId: String
    ): EntryMutation {
        val database = session.asKdbx().database
        val entry = database.findEntry(entryId)
            ?: throw IllegalStateException("条目不存在")
        val parent = entry.parent
            ?: throw IllegalStateException("条目不属于任何分组")

        database.removeEntryFrom(entry, parent)
        parent.touch(modified = true, touchParents = true)
        return EntryMutation(entry.toItem()) {
            database.addEntryTo(entry, parent)
            parent.touch(modified = true, touchParents = true)
        }
    }

    override fun createGroup(
        session: VaultSession,
        parentGroupId: String?,
        title: String,
        standardIconId: Int?
    ): GroupMutation {
        val trimmed = title.trim()
        require(trimmed.isNotEmpty()) { "分组名称不能为空" }

        val database = session.asKdbx().database
        val parent = parentGroupId
            ?.let { database.findGroup(it) }
            ?: database.rootGroup
            ?: throw IllegalStateException("数据库根分组不可用")

        val group = database.createGroup()
            ?: throw IllegalStateException("无法创建分组")
        group.title = trimmed
        group.icon = IconImage(IconImageStandard(standardIconId ?: KeepassIcons.DEFAULT_FOLDER_ID))
        database.addGroupTo(group, parent)
        group.touch(modified = true, touchParents = true)

        return GroupMutation(group.toItem()) {
            database.removeGroupFrom(group, parent)
            parent.touch(modified = true, touchParents = true)
        }
    }

    override fun renameGroup(
        session: VaultSession,
        groupId: String,
        newTitle: String
    ): GroupMutation {
        val trimmed = newTitle.trim()
        require(trimmed.isNotEmpty()) { "分组名称不能为空" }

        val database = session.asKdbx().database
        val group = database.findGroup(groupId)
            ?: throw IllegalStateException("分组不存在")
        val oldTitle = group.title

        group.title = trimmed
        database.updateGroup(group)
        group.touch(modified = true, touchParents = true)

        return GroupMutation(group.toItem()) {
            group.title = oldTitle
            database.updateGroup(group)
            group.touch(modified = true, touchParents = true)
        }
    }

    override fun deleteGroup(
        session: VaultSession,
        groupId: String
    ): GroupMutation = deleteGroup(session, groupId, moveEntriesToParent = false)

    override fun deleteGroup(
        session: VaultSession,
        groupId: String,
        moveEntriesToParent: Boolean
    ): GroupMutation {
        val database = session.asKdbx().database
        val group = database.findGroup(groupId)
            ?: throw IllegalStateException("分组不存在")
        if (group.nodeId == database.rootGroup?.nodeId) {
            throw IllegalArgumentException("不能删除根分组")
        }
        val parent = group.parent
            ?: throw IllegalStateException("分组不属于任何父分组")

        val snapshotItem = group.toItem()

        if (moveEntriesToParent) {
            val directEntries = group.getChildEntries().toList()
            val directChildren = group.getChildGroups().toList()

            directEntries.forEach { entry ->
                database.removeEntryFrom(entry, group)
                database.addEntryTo(entry, parent)
                entry.touch(modified = true, touchParents = false)
            }
            directChildren.forEach { child ->
                database.removeGroupFrom(child, group)
                database.addGroupTo(child, parent)
                child.touch(modified = true, touchParents = false)
            }
            database.removeGroupFrom(group, parent)
            parent.touch(modified = true, touchParents = true)

            return GroupMutation(snapshotItem) {
                database.addGroupTo(group, parent)
                directChildren.forEach { child ->
                    database.removeGroupFrom(child, parent)
                    database.addGroupTo(child, group)
                }
                directEntries.forEach { entry ->
                    database.removeEntryFrom(entry, parent)
                    database.addEntryTo(entry, group)
                }
                parent.touch(modified = true, touchParents = true)
            }
        }

        val groupPairs = mutableListOf<Pair<Group, Group>>()
        val entryPairs = mutableListOf<Pair<Entry, Group>>()
        fun collect(current: Group, currentParent: Group) {
            groupPairs += current to currentParent
            current.getChildEntries().toList().forEach { entry ->
                entryPairs += entry to current
            }
            current.getChildGroups().toList().forEach { child ->
                collect(child, current)
            }
        }
        collect(group, parent)

        entryPairs.forEach { (entry, entryParent) ->
            database.removeEntryFrom(entry, entryParent)
        }
        groupPairs.asReversed().forEach { (subGroup, subParent) ->
            database.removeGroupFrom(subGroup, subParent)
        }
        parent.touch(modified = true, touchParents = true)

        return GroupMutation(snapshotItem) {
            groupPairs.forEach { (subGroup, subParent) ->
                database.addGroupTo(subGroup, subParent)
            }
            entryPairs.forEach { (entry, entryParent) ->
                database.addEntryTo(entry, entryParent)
            }
            parent.touch(modified = true, touchParents = true)
        }
    }

    override fun moveEntries(
        session: VaultSession,
        entryIds: List<String>,
        targetGroupId: String?
    ): GroupMutation {
        val database = session.asKdbx().database
        val targetGroup = targetGroupId
            ?.let { database.findGroup(it) ?: throw IllegalStateException("目标分组不存在") }
            ?: database.rootGroup
            ?: throw IllegalStateException("数据库根分组不可用")

        val moved = mutableListOf<Pair<Entry, Group>>()
        entryIds.distinct().forEach { entryId ->
            val entry = database.findEntry(entryId) ?: return@forEach
            val oldParent = entry.parent ?: return@forEach
            if (oldParent.nodeId == targetGroup.nodeId) return@forEach
            database.removeEntryFrom(entry, oldParent)
            database.addEntryTo(entry, targetGroup)
            entry.touch(modified = true, touchParents = false)
            oldParent.touch(modified = true, touchParents = false)
            moved += entry to oldParent
        }
        if (moved.isNotEmpty()) {
            targetGroup.touch(modified = true, touchParents = true)
        }

        return GroupMutation(targetGroup.toItem()) {
            moved.forEach { (entry, oldParent) ->
                database.removeEntryFrom(entry, targetGroup)
                database.addEntryTo(entry, oldParent)
                oldParent.touch(modified = true, touchParents = false)
            }
            targetGroup.touch(modified = true, touchParents = true)
        }
    }

    override fun readPassword(session: VaultSession, entryId: String): CharArray? {
        val database = session.asKdbx().database
        val entry = database.findEntry(entryId) ?: return null
        return entry.password.copyOf()
    }

    override fun readExtraFields(session: VaultSession, entryId: String): List<FieldDraft> {
        val database = session.asKdbx().database
        val entry = database.findEntry(entryId) ?: return emptyList()
        return ExtraFields.editable(entry).map { field ->
            FieldDraft(
                name = field.name,
                value = field.protectedValue.toString(),
                protected = field.protectedValue.isProtected
            )
        }
    }

    override fun readTotp(session: VaultSession, entryId: String): TotpCode? {
        val database = session.asKdbx().database
        val entry = database.findEntry(entryId) ?: return null
        val otp = runCatching { entry.getOtpElement() }.getOrNull() ?: return null
        return try {
            val rawChars = runCatching { otp.token }.getOrNull() ?: return null
            val formattedChars = runCatching { otp.tokenFormatted }.getOrNull()
                ?: rawChars.copyOf()
            val raw = rawChars.concatToString()
            val formatted = formattedChars.concatToString()
            rawChars.fill('\u0000')
            formattedChars.fill('\u0000')
            if (raw.isEmpty()) return null
            val period = otp.period.coerceAtLeast(1)
            val remaining = otp.secondsRemaining.coerceIn(0, period)
            TotpCode(
                token = raw,
                formattedToken = formatted,
                periodSeconds = period,
                secondsRemaining = remaining,
                issuer = otp.issuer.ifBlank { entry.title },
                accountName = otp.name
            )
        } finally {
            otp.clear()
        }
    }

    override fun readPasskey(session: VaultSession, entryId: String): PasskeyRecord? {
        val entry = session.asKdbx().database.findEntry(entryId) ?: return null
        val meta = entry.extractPasskeyMeta() ?: return null
        val pemField = entry.findFieldIgnoreCase(PasskeyFields.PRIVATE_KEY_PEM) ?: return null
        val pemChars = pemField.protectedValue.charArrayValue
        if (pemChars.isEmpty()) return null
        return try {
            PasskeyRecord(
                entryId = entry.nodeId.id.toString(),
                meta = meta,
                privateKeyPem = pemChars
            )
        } finally {
            pemChars.fill('\u0000')
        }
    }

    override fun savePasskey(
        session: VaultSession,
        entryId: String?,
        title: String,
        url: String,
        passkey: PasskeyMeta,
        privateKeyPem: CharArray
    ): EntryMutation {
        val database = session.asKdbx().database
        val pemString = String(privateKeyPem)

        if (entryId != null) {
            val entry = database.findEntry(entryId)
                ?: throw IllegalStateException("条目不存在")
            val oldPasskeyFields = entry.getExtraFields()
                .filter { it.name.startsWith("KPEX_PASSKEY_", ignoreCase = true) }
                .map { Field(it) }
            val oldUrl = entry.url
            val oldUsername = entry.username

            writePasskeyFields(entry, passkey, pemString)
            if (entry.url.isBlank() && url.isNotBlank()) {
                entry.url = url.trim()
            }
            if (entry.username.isBlank() && passkey.username.isNotBlank()) {
                entry.username = passkey.username.trim()
            }
            entry.touch(modified = true, touchParents = true)

            return EntryMutation(
                item = entry.toItem(),
                rollback = {
                    entry.getExtraFields()
                        .filter { it.name.startsWith("KPEX_PASSKEY_", ignoreCase = true) }
                        .forEach { entry.entryKDBX?.removeField(it.name) }
                    oldPasskeyFields.forEach { entry.putExtraField(Field(it)) }
                    entry.url = oldUrl
                    entry.username = oldUsername
                    entry.touch(modified = true, touchParents = true)
                }
            )
        }

        val targetGroup = database.rootGroup
            ?: throw IllegalStateException("数据库根分组不可用")
        val entry = database.createEntry()
            ?: throw IllegalStateException("无法创建新条目")
        entry.title = title.trim().ifBlank { passkey.relyingParty.ifBlank { "通行密钥" } }
        entry.username = passkey.username.trim()
        entry.url = url.trim().ifBlank {
            if (passkey.relyingParty.isNotBlank()) "https://${passkey.relyingParty}" else ""
        }
        entry.icon = IconImage(IconImageStandard(IconImageStandard.KEY_ID))
        writePasskeyFields(entry, passkey, pemString)
        database.addEntryTo(entry, targetGroup)
        entry.touch(modified = true, touchParents = true)
        targetGroup.touch(modified = true, touchParents = true)

        return EntryMutation(entry.toItem()) {
            database.removeEntryFrom(entry, targetGroup)
            targetGroup.touch(modified = true, touchParents = true)
        }
    }

    override suspend fun save(
        session: VaultSession,
        options: SaveOptions,
        beforeCommit: () -> Boolean
    ) {
        val active = session.asKdbx()
        val databaseFile = File(active.ref.filePath)
        if (!databaseFile.exists()) {
            throw IllegalStateException("数据库文件不存在")
        }

        val cacheFile = File(
            cacheDirectory,
            "kdbx_save_${System.currentTimeMillis()}.cache"
        )
        try {
            AtomicFileWriter.write(databaseFile.toPath(), beforeCommit) { output ->
                active.database.saveData(
                    cacheFile = cacheFile,
                    databaseOutputStream = { output },
                    masterCredential = null,
                    challengeResponseRetriever = { _, _ -> ByteArray(0) },
                    limits = buildLimits()
                )
            }
        } finally {
            if (cacheFile.exists()) cacheFile.delete()
        }
    }

    override suspend fun lock(session: VaultSession) {
        val active = session as? KdbxVaultSession ?: return
        runCatching { active.database.clearAndClose(cacheDirectory) }
        active.credential.clear()
    }

    private fun VaultSession.asKdbx(): KdbxVaultSession =
        this as? KdbxVaultSession ?: throw IllegalArgumentException("不支持的会话类型")

    private fun applyDraft(entry: Entry, draft: EntryDraft, isNew: Boolean) {
        entry.title = draft.title.trim()
        entry.username = draft.username.trim()
        entry.password = draft.password.copyOf()
        entry.url = draft.url.trim()
        entry.notes = draft.notes.trim()

        val iconId = draft.standardIconId
        if (isNew) {
            entry.icon = IconImage(IconImageStandard(iconId ?: IconImageStandard.KEY_ID))
        } else if (iconId != null) {
            entry.icon = IconImage(IconImageStandard(iconId))
        }

        draft.extraFields?.let { fields ->
            if (!isNew) {
                // Only replace editable fields; OTP / KP2A entries must survive.
                entry.getExtraFields()
                    .filterNot { ExtraFields.isReserved(it.name) }
                    .forEach { entry.entryKDBX?.removeField(it.name) }
            }
            fields.filter { it.name.isNotBlank() }.forEach {
                entry.putExtraField(
                    Field(it.name.trim(), ProtectedString(it.protected, it.value))
                )
            }
        }
    }

    private fun Entry.toItem(): EntryItem {
        val editableMeta = ExtraFields.editable(this).map { field ->
            val isProtected = field.protectedValue.isProtected
            CustomFieldMeta(
                name = field.name,
                protected = isProtected,
                plainValue = if (isProtected) null else field.protectedValue.toString()
            )
        }
        val hints = getExtraFields()
            .filterNot { it.protectedValue.isProtected }
            .flatMap { field ->
                listOf(field.name, field.protectedValue.toString())
            }
            .filter { it.isNotBlank() }

        return EntryItem(
            id = nodeId.id.toString(),
            groupId = parent?.nodeIdKDBX?.id?.toString(),
            title = title,
            username = username,
            url = url,
            notes = notes,
            tags = tags.toStringList(),
            standardIconId = icon.standard.id,
            customIconId = icon.custom.uuid
                .takeIf { !icon.custom.isUnknown }
                ?.toString(),
            hasTotp = runCatching { getOtpElement() != null }.getOrDefault(false),
            isExpired = expires && expiryTime.isCurrentlyExpire(),
            creationTimeMillis = creationTime.toMilliseconds(),
            lastModificationTimeMillis = lastModificationTime.toMilliseconds(),
            extraFields = editableMeta,
            autofillHints = hints,
            passkey = extractPasskeyMeta()
        )
    }

    private fun writePasskeyFields(entry: Entry, passkey: PasskeyMeta, privateKeyPem: String) {
        entry.putExtraField(
            Field(PasskeyFields.CREDENTIAL_ID, ProtectedString(true, passkey.credentialId))
        )
        entry.putExtraField(
            Field(PasskeyFields.PRIVATE_KEY_PEM, ProtectedString(true, privateKeyPem))
        )
        entry.putExtraField(
            Field(PasskeyFields.RELYING_PARTY, ProtectedString(false, passkey.relyingParty))
        )
        entry.putExtraField(
            Field(PasskeyFields.USERNAME, ProtectedString(false, passkey.username))
        )
        entry.putExtraField(
            Field(PasskeyFields.USER_HANDLE, ProtectedString(true, passkey.userHandle))
        )
        if (passkey.origin.isNotBlank()) {
            entry.putExtraField(
                Field(PasskeyFields.ORIGIN, ProtectedString(false, passkey.origin))
            )
        }
        entry.putExtraField(
            Field(PasskeyFields.FLAG_BE, ProtectedString(false, if (passkey.backupEligible) "1" else "0"))
        )
        entry.putExtraField(
            Field(PasskeyFields.FLAG_BS, ProtectedString(false, if (passkey.backupState) "1" else "0"))
        )
    }

    private fun Entry.extractPasskeyMeta(): PasskeyMeta? {
        val credId = findFieldValue(PasskeyFields.CREDENTIAL_ID)?.takeIf { it.isNotBlank() } ?: return null
        val hasPrivateKey = findFieldIgnoreCase(PasskeyFields.PRIVATE_KEY_PEM)
            ?.protectedValue
            ?.let { it.length() > 0 } == true
        if (!hasPrivateKey) return null

        val rp = findFieldValue(PasskeyFields.RELYING_PARTY).orEmpty().trim()
        val user = findFieldValue(PasskeyFields.USERNAME)?.takeIf { it.isNotBlank() } ?: username
        val handle = findFieldValue(PasskeyFields.USER_HANDLE).orEmpty().trim()
        val origin = findFieldValue(PasskeyFields.ORIGIN).orEmpty().trim()
        val be = parsePasskeyFlag(findFieldValue(PasskeyFields.FLAG_BE), defaultValue = true)
        val bs = parsePasskeyFlag(findFieldValue(PasskeyFields.FLAG_BS), defaultValue = true)

        return PasskeyMeta(
            credentialId = credId.trim(),
            relyingParty = rp,
            username = user,
            userHandle = handle,
            origin = origin,
            backupEligible = be,
            backupState = bs
        )
    }

    private fun Entry.findFieldIgnoreCase(name: String): Field? =
        getExtraFields().firstOrNull { it.name.equals(name, ignoreCase = true) }

    private fun Entry.findFieldValue(name: String): String? =
        findFieldIgnoreCase(name)?.protectedValue?.toString()

    private fun parsePasskeyFlag(raw: String?, defaultValue: Boolean): Boolean {
        val value = raw?.trim()?.lowercase() ?: return defaultValue
        return when (value) {
            "1", "true" -> true
            "0", "false" -> false
            else -> defaultValue
        }
    }

    private fun Group.toItem(): GroupItem = GroupItem(
        id = nodeIdKDBX.id.toString(),
        title = title,
        parentId = parent?.nodeIdKDBX?.id?.toString(),
        standardIconId = icon.standard.id,
        customIconId = icon.custom.uuid
            .takeIf { !icon.custom.isUnknown }
            ?.toString(),
        tags = tags.toStringList()
    )

    private fun Database.findEntry(entryId: String): Entry? = runCatching {
        getEntryById(NodeIdUUID(UUID.fromString(entryId)))
    }.getOrNull()

    private fun Database.findGroup(groupId: String): Group? = runCatching {
        getGroupById(NodeIdUUID(UUID.fromString(groupId)))
    }.getOrNull()

    private fun buildLimits(): Limits = Limits(
        isMemorySufficient = { wanted, type ->
            val ratio = if (type == Limits.LimitOperationType.KDF) 0.7 else 0.3
            wanted.toLong() <= (Runtime.getRuntime().maxMemory() * ratio).toLong()
        },
        parallelism = Runtime.getRuntime().availableProcessors().toLong().coerceAtLeast(1)
    )
}
