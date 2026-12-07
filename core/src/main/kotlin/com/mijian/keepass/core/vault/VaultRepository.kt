package com.mijian.keepass.core.vault

import kotlinx.coroutines.flow.StateFlow

interface VaultRepository {
    val state: StateFlow<VaultState>

    suspend fun unlock(ref: DatabaseRef, credential: UnlockCredential): VaultSession

    suspend fun snapshot(): VaultSnapshot

    suspend fun createEntry(draft: EntryDraft): EntryItem

    suspend fun updateEntry(entryId: String, draft: EntryDraft): EntryItem

    suspend fun deleteEntry(entryId: String)

    /**
     * Reads a password on demand; the caller must wipe the returned buffer.
     */
    suspend fun readPassword(entryId: String): CharArray?

    suspend fun save(session: VaultSession, options: SaveOptions = SaveOptions())

    suspend fun lock()

    fun currentSession(): VaultSession?
}
