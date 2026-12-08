package com.mijian.keepass.core.vault

data class GroupItem(
    val id: String,
    val title: String,
    val parentId: String?,
    val standardIconId: Int,
    val customIconId: String?,
    val tags: List<String>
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
    val isExpired: Boolean
)

data class VaultSnapshot(
    val groups: List<GroupItem>,
    val entries: List<EntryItem>,
    /**
     * Custom icon uuid (matching [EntryItem.customIconId]) to raw image bytes.
     * Empty when the database defines no custom icons.
     */
    val customIcons: Map<String, ByteArray> = emptyMap()
) {
    fun groupById(groupId: String): GroupItem? = groups.firstOrNull { it.id == groupId }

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
