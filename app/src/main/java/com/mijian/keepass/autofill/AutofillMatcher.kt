package com.mijian.keepass.autofill

import com.mijian.keepass.core.vault.DomainMatcher
import com.mijian.keepass.core.vault.EntryItem
import com.mijian.keepass.core.vault.VaultSnapshot

object AutofillMatcher {

    fun findMatches(
        snapshot: VaultSnapshot,
        packageName: String?,
        webDomain: String?
    ): List<EntryItem> = snapshot.entries.filter { matches(it, packageName, webDomain) }

    fun matches(entry: EntryItem, packageName: String?, webDomain: String?): Boolean {
        if (!webDomain.isNullOrBlank()) {
            if (DomainMatcher.matchesWebDomain(entry.url, webDomain)) return true
            if (entry.autofillHints.any { DomainMatcher.matchesWebDomain(it, webDomain) }) {
                return true
            }
        }

        if (!packageName.isNullOrBlank()) {
            val appUri = "androidapp://$packageName"
            if (entry.url.equals(appUri, ignoreCase = true) ||
                entry.url.contains(packageName, ignoreCase = true)
            ) {
                return true
            }
            if (entry.notes.contains(appUri, ignoreCase = true)) return true
            if (entry.autofillHints.any {
                    it.equals(appUri, ignoreCase = true) || it.contains(packageName, ignoreCase = true)
                }
            ) {
                return true
            }
        }

        return false
    }
}
