package com.mijian.keepass.core.vault

/**
 * Case-insensitive search over the fields a user is likely to remember.
 */
fun EntryItem.matches(query: String): Boolean {
    val needle = query.trim()
    if (needle.isEmpty()) return true
    return title.contains(needle, ignoreCase = true) ||
        username.contains(needle, ignoreCase = true) ||
        url.contains(needle, ignoreCase = true) ||
        notes.contains(needle, ignoreCase = true) ||
        tags.any { it.contains(needle, ignoreCase = true) } ||
        extraFields.any { field ->
            field.name.contains(needle, ignoreCase = true) ||
                field.plainValue?.contains(needle, ignoreCase = true) == true
        }
}

/**
 * Filters a snapshot by [query]; a blank query returns every entry.
 */
fun VaultSnapshot.search(query: String): List<EntryItem> =
    if (query.isBlank()) entries else entries.filter { it.matches(query) }
