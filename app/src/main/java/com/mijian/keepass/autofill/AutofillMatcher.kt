package com.mijian.keepass.autofill

import com.mijian.keepass.core.vault.EntryItem
import com.mijian.keepass.core.vault.VaultSnapshot
import com.mijian.keepass.util.Formats

object AutofillMatcher {

    fun findMatches(
        snapshot: VaultSnapshot,
        packageName: String?,
        webDomain: String?
    ): List<EntryItem> = snapshot.entries.filter { matches(it, packageName, webDomain) }

    fun matches(entry: EntryItem, packageName: String?, webDomain: String?): Boolean {
        if (!webDomain.isNullOrBlank()) {
            val host = Formats.hostOf(entry.url)
            if (host != null) {
                if (host == webDomain) return true
                if (host.endsWith(".$webDomain")) return true
                if (webDomain.endsWith(".$host")) return true
            }
        }

        if (!packageName.isNullOrBlank()) {
            if (entry.url.contains(packageName, ignoreCase = true)) return true
            val appUri = "androidapp://$packageName"
            if (entry.notes.contains(appUri, ignoreCase = true)) return true
            if (entry.autofillHints.any { it.contains(packageName, ignoreCase = true) }) {
                return true
            }
        }

        return false
    }
}
