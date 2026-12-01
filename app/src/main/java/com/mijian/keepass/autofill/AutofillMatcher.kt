package com.mijian.keepass.autofill

import com.kunzisoft.keepass.database.element.Entry
import com.mijian.keepass.data.VaultRepository
import com.mijian.keepass.util.Formats

object AutofillMatcher {

    fun findMatches(packageName: String?, webDomain: String?): List<Entry> {
        val all = VaultRepository.allEntries()
        return all.filter { matches(it, packageName, webDomain) }
    }

    fun matches(entry: Entry, packageName: String?, webDomain: String?): Boolean {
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
            if (entry.getExtraFields().any { field ->
                    val value = field.protectedValue.toString()
                    value.contains(packageName, ignoreCase = true) ||
                        field.name.contains(packageName, ignoreCase = true)
                }
            ) return true
        }

        return false
    }
}
