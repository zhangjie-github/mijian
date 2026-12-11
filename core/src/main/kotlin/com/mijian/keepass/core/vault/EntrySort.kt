package com.mijian.keepass.core.vault

import java.text.Collator
import java.util.Locale

enum class EntrySortOrder(val label: String) {
    TITLE_ASC("标题 A→Z"),
    TITLE_DESC("标题 Z→A"),
    MODIFIED_DESC("最近修改"),
    CREATED_DESC("最近创建")
}

/**
 * Sorts entries using locale-aware collation (Chinese pinyin + Latin A-Z by default).
 */
fun List<EntryItem>.sortedByOrder(
    order: EntrySortOrder = EntrySortOrder.TITLE_ASC,
    locale: Locale = Locale.CHINA
): List<EntryItem> {
    val collator = Collator.getInstance(locale)
    return when (order) {
        EntrySortOrder.TITLE_ASC -> sortedWith { a, b ->
            collator.compare(a.title, b.title).takeIf { it != 0 } ?: a.id.compareTo(b.id)
        }
        EntrySortOrder.TITLE_DESC -> sortedWith { a, b ->
            collator.compare(b.title, a.title).takeIf { it != 0 } ?: a.id.compareTo(b.id)
        }
        EntrySortOrder.MODIFIED_DESC -> sortedWith { a, b ->
            b.lastModificationTimeMillis.compareTo(a.lastModificationTimeMillis)
                .takeIf { it != 0 }
                ?: collator.compare(a.title, b.title).takeIf { it != 0 }
                ?: a.id.compareTo(b.id)
        }
        EntrySortOrder.CREATED_DESC -> sortedWith { a, b ->
            b.creationTimeMillis.compareTo(a.creationTimeMillis)
                .takeIf { it != 0 }
                ?: collator.compare(a.title, b.title).takeIf { it != 0 }
                ?: a.id.compareTo(b.id)
        }
    }
}
