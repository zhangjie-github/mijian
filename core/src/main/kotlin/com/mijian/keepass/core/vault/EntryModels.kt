package com.mijian.keepass.core.vault

import com.mijian.keepass.core.passkey.PasskeyMeta

object KeepassIcons {
    const val STANDARD_COUNT = 69
    const val DEFAULT_KEY_ID = 0
    const val DEFAULT_FOLDER_ID = 48
}

data class GroupItem(
    val id: String,
    val title: String,
    val parentId: String?,
    val standardIconId: Int,
    val customIconId: String?,
    val tags: List<String>
)

/**
 * Snapshot-safe metadata for an editable custom field.
 *
 * Protected fields intentionally omit [plainValue] so secrets never stay in
 * long-lived UI snapshots; callers fetch protected values on demand via
 * [VaultRepository.readExtraFields].
 */
data class CustomFieldMeta(
    val name: String,
    val protected: Boolean,
    val plainValue: String? = null
)

/**
 * Snapshot of a live one-time password code computed on demand.
 */
data class TotpCode(
    val token: String,
    val formattedToken: String,
    val periodSeconds: Int,
    val secondsRemaining: Int,
    val issuer: String,
    val accountName: String
)

data class EntryItem(
    val id: String,
    val groupId: String?,
    val title: String,
    val username: String,
    val url: String,
    val notes: String,
    val tags: List<String>,
    val standardIconId: Int,
    val customIconId: String?,
    val hasTotp: Boolean,
    val isExpired: Boolean,
    val creationTimeMillis: Long = 0L,
    val lastModificationTimeMillis: Long = 0L,
    val extraFields: List<CustomFieldMeta> = emptyList(),
    /**
     * Unprotected values (e.g. KP2A_URL_* or custom fields) used by autofill
     * matching without exposing protected secrets.
     */
    val autofillHints: List<String> = emptyList(),
    /**
     * Snapshot-safe Passkey metadata when the entry contains KeePassXC/KP2A
     * `KPEX_PASSKEY_*` attributes. Private key material is never kept in snapshots.
     */
    val passkey: PasskeyMeta? = null
)

data class VaultSnapshot(
    val groups: List<GroupItem>,
    val entries: List<EntryItem>,
    /**
     * Custom icon uuid (matching [EntryItem.customIconId]) to raw image bytes.
     * Empty when the database defines no custom icons.
     */
    val customIcons: Map<String, ByteArray> = emptyMap(),
    val rootGroupId: String? = null
) {
    fun groupById(groupId: String): GroupItem? = groups.firstOrNull { it.id == groupId }

    fun entryById(entryId: String): EntryItem? = entries.firstOrNull { it.id == entryId }

    fun isRootGroup(groupId: String): Boolean = rootGroupId != null && groupId == rootGroupId

    /**
     * Immediate children of the root group (or top-level groups when root is unknown).
     */
    fun topLevelGroups(): List<GroupItem> =
        if (rootGroupId != null) {
            groups.filter { it.parentId == rootGroupId }
        } else {
            groups.filter { it.parentId == null }
        }

    fun nonRootGroups(): List<GroupItem> =
        if (rootGroupId != null) groups.filter { it.id != rootGroupId } else groups

    /**
     * Nesting depth relative to the root group (root = 0, top-level = 1, ...).
     */
    fun groupDepth(groupId: String): Int {
        val byId = groups.associateBy { it.id }
        var depth = 0
        var current = byId[groupId]
        val visited = HashSet<String>()
        while (current?.parentId != null && visited.add(current.id)) {
            depth++
            current = byId[current.parentId]
        }
        return depth
    }

    /**
     * Returns the group itself plus all descendants.
     */
    fun groupIdsIncluding(groupId: String): Set<String> {
        val children = groups.groupBy { it.parentId }
        val result = LinkedHashSet<String>()
        fun visit(id: String) {
            if (!result.add(id)) return
            children[id].orEmpty().forEach { visit(it.id) }
        }
        visit(groupId)
        return result
    }

    fun entriesInGroup(groupId: String?): List<EntryItem> {
        if (groupId == null) return entries
        val ids = groupIdsIncluding(groupId)
        return entries.filter { it.groupId in ids }
    }
}

data class FieldDraft(
    val name: String,
    val value: String,
    val protected: Boolean
)

/**
 * Immutable input for creating or updating an entry.
 *
 * The password is held in a separate buffer and wiped when [close] is called.
 * When [groupId] is null on update, the entry keeps its current group; on
 * create it is placed in the database root group.
 *
 * [extraFields] of null means "leave the existing custom fields untouched",
 * which is what a partial edit form needs; an empty list clears them.
 */
class EntryDraft(
    val groupId: String?,
    val title: String,
    username: String,
    password: CharArray,
    val url: String,
    val notes: String,
    val standardIconId: Int?,
    val extraFields: List<FieldDraft>? = null
) : AutoCloseable {

    val username: String = username
    private var passwordChars: CharArray = password.copyOf()

    val password: CharArray
        get() = passwordChars

    override fun close() {
        passwordChars.fill('\u0000')
        passwordChars = CharArray(0)
    }
}

/**
 * Result of a platform entry mutation.
 *
 * [rollback] restores the in-memory database if the save fails.
 * [commit] releases temporary sensitive state after a successful save.
 */
class EntryMutation(
    val item: EntryItem?,
    val commit: () -> Unit = {},
    val rollback: () -> Unit
)

/**
 * Result of a platform group mutation.
 */
class GroupMutation(
    val item: GroupItem?,
    val commit: () -> Unit = {},
    val rollback: () -> Unit
)
