package com.mijian.keepass.core.vault

import kotlinx.coroutines.flow.StateFlow

interface VaultRepository {
    val state: StateFlow<VaultState>

    suspend fun unlock(ref: DatabaseRef, credential: UnlockCredential): VaultSession

    suspend fun snapshot(): VaultSnapshot

    suspend fun createEntry(draft: EntryDraft): EntryItem

    suspend fun updateEntry(entryId: String, draft: EntryDraft): EntryItem

    suspend fun deleteEntry(entryId: String)

    suspend fun createGroup(
        parentGroupId: String?,
        title: String,
        standardIconId: Int? = null
    ): GroupItem

    suspend fun renameGroup(groupId: String, newTitle: String): GroupItem

    suspend fun deleteGroup(groupId: String)

    /**
     * Reads a password on demand; the caller must wipe the returned buffer.
     */
    suspend fun readPassword(entryId: String): CharArray?

    /**
     * Reads editable custom fields (including protected values) on demand.
     */
    suspend fun readExtraFields(entryId: String): List<FieldDraft>

    /**
     * Computes the current OTP code on demand if the entry defines one.
     */
    suspend fun readTotp(entryId: String): TotpCode?

    suspend fun save(session: VaultSession, options: SaveOptions = SaveOptions())

    suspend fun lock()

    fun currentSession(): VaultSession?
}
