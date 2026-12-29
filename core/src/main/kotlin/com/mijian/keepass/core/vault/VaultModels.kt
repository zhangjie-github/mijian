package com.mijian.keepass.core.vault

import com.mijian.keepass.core.passkey.PasskeyMeta
import com.mijian.keepass.core.passkey.PasskeyRecord

/**
 * Identifies a KDBX database independently of the platform that stores it.
 */
data class DatabaseRef(
    val id: String,
    val name: String,
    val filePath: String
)

/**
 * Holds the unlock material and wipes it when the operation finishes.
 */
class UnlockCredential(
    password: CharArray? = null,
    keyFileData: ByteArray? = null
) : AutoCloseable {

    private var passwordChars: CharArray? = password?.copyOf()
    private var keyFileBytes: ByteArray? = keyFileData?.copyOf()

    val password: CharArray?
        get() = passwordChars

    val keyFileData: ByteArray?
        get() = keyFileBytes

    override fun close() {
        passwordChars?.fill('\u0000')
        keyFileBytes?.fill(0)
        passwordChars = null
        keyFileBytes = null
    }
}

data class SaveOptions(
    val preserveVersion: Boolean = true,
    val createBackup: Boolean = true,
    val allowUnsupportedDataLoss: Boolean = false
)

/**
 * Represents one successfully opened database.
 *
 * Platform engines may implement this interface with additional handles
 * (database object, credential, file descriptor, ...).
 */
interface VaultSession {
    val ref: DatabaseRef
}

sealed interface VaultState {
    data object Locked : VaultState
    data class Unlocking(val ref: DatabaseRef) : VaultState
    data class Unlocked(val ref: DatabaseRef, val generation: Long) : VaultState
    data class Error(val message: String) : VaultState
}

/**
 * Platform-specific backend used by [VaultRepository].
 */
interface VaultEngine {
    suspend fun unlock(ref: DatabaseRef, credential: UnlockCredential): VaultSession

    fun snapshot(session: VaultSession): VaultSnapshot

    fun createEntry(session: VaultSession, draft: EntryDraft): EntryMutation

    fun updateEntry(session: VaultSession, entryId: String, draft: EntryDraft): EntryMutation

    fun deleteEntry(session: VaultSession, entryId: String): EntryMutation

    fun createGroup(
        session: VaultSession,
        parentGroupId: String?,
        title: String,
        standardIconId: Int? = null
    ): GroupMutation

    fun renameGroup(
        session: VaultSession,
        groupId: String,
        newTitle: String
    ): GroupMutation

    fun deleteGroup(
        session: VaultSession,
        groupId: String
    ): GroupMutation

    /**
     * Deletes a group; when [moveEntriesToParent] is true, its direct entries
     * and child groups are safely reparented to the parent group before removal.
     */
    fun deleteGroup(
        session: VaultSession,
        groupId: String,
        moveEntriesToParent: Boolean
    ): GroupMutation = deleteGroup(session, groupId)

    /**
     * Moves one or more entries into [targetGroupId] (or root group when null)
     * in a single atomic save without reading or rewriting entry secrets.
     */
    fun moveEntries(
        session: VaultSession,
        entryIds: List<String>,
        targetGroupId: String?
    ): GroupMutation = throw UnsupportedOperationException("当前引擎不支持移动条目")

    /**
     * Reads the password of one entry on demand.
     *
     * Deliberately not part of [EntryItem]: snapshots may live in the UI for a
     * long time, so secrets are fetched only when the user asks to see them.
     * The caller owns the returned buffer and should wipe it after use.
     */
    fun readPassword(session: VaultSession, entryId: String): CharArray?

    /**
     * Reads editable custom fields (including protected values) on demand.
     */
    fun readExtraFields(session: VaultSession, entryId: String): List<FieldDraft>

    /**
     * Computes the current TOTP/HOTP code on demand without exposing the OTP secret.
     */
    fun readTotp(session: VaultSession, entryId: String): TotpCode?

    /**
     * Reads a Passkey (including protected private key PEM) on demand.
     * Caller MUST invoke [PasskeyRecord.close] immediately after signing.
     */
    fun readPasskey(session: VaultSession, entryId: String): PasskeyRecord? = null

    /**
     * Saves a Passkey into [entryId] (attaching `KPEX_PASSKEY_*` attributes) or creates
     * a new entry when [entryId] is null.
     */
    fun savePasskey(
        session: VaultSession,
        entryId: String?,
        title: String,
        url: String,
        passkey: PasskeyMeta,
        privateKeyPem: CharArray
    ): EntryMutation = throw UnsupportedOperationException("当前引擎不支持保存通行密钥")

    /**
     * @param beforeCommit Checked immediately before the new file replaces the old
     * one. Returning false must abort the commit and leave the original file intact.
     */
    suspend fun save(
        session: VaultSession,
        options: SaveOptions,
        beforeCommit: () -> Boolean
    )

    suspend fun lock(session: VaultSession)
}
