package com.mijian.keepass.core.vault

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test

class EntrySortAndValidatorTest {

    private fun item(
        id: String,
        title: String,
        created: Long = 0L,
        modified: Long = 0L
    ) = EntryItem(
        id = id,
        groupId = null,
        title = title,
        username = "",
        url = "",
        notes = "",
        tags = emptyList(),
        standardIconId = 0,
        customIconId = null,
        hasTotp = false,
        isExpired = false,
        creationTimeMillis = created,
        lastModificationTimeMillis = modified
    )

    @Test
    fun `sorts Chinese by pinyin and English alphabetically`() {
        val entries = listOf(
            item("1", "招商银行", created = 100, modified = 300),
            item("2", "阿里云", created = 200, modified = 100),
            item("3", "GitHub", created = 300, modified = 200),
            item("4", "Apple", created = 400, modified = 400)
        )

        val asc = entries.sortedByOrder(EntrySortOrder.TITLE_ASC).map { it.title }
        assertEquals(listOf("Apple", "GitHub", "阿里云", "招商银行"), asc)

        val desc = entries.sortedByOrder(EntrySortOrder.TITLE_DESC).map { it.title }
        assertEquals(listOf("招商银行", "阿里云", "GitHub", "Apple"), desc)

        val byModified = entries.sortedByOrder(EntrySortOrder.MODIFIED_DESC).map { it.title }
        assertEquals(listOf("Apple", "招商银行", "GitHub", "阿里云"), byModified)

        val byCreated = entries.sortedByOrder(EntrySortOrder.CREATED_DESC).map { it.title }
        assertEquals(listOf("Apple", "GitHub", "阿里云", "招商银行"), byCreated)
    }

    @Test
    fun `matches editable unprotected custom fields in search but never protected values`() {
        val entry = item("1", "Bank").copy(
            extraFields = listOf(
                CustomFieldMeta("Branch", protected = false, plainValue = "Shanghai"),
                CustomFieldMeta("PIN", protected = true, plainValue = null)
            )
        )
        assertEquals(true, entry.matches("branch"))
        assertEquals(true, entry.matches("shanghai"))
        assertEquals(true, entry.matches("pin"))
    }

    @Test
    fun `validates custom field names for blank reserved standard and duplicates`() {
        assertNull(
            CustomFieldValidator.validate(
                listOf(
                    FieldDraft("PIN", "1234", true),
                    FieldDraft("API_KEY", "abc", false)
                )
            )
        )
        assertNotNull(CustomFieldValidator.validate(listOf(FieldDraft("", "value", false))))
        assertNotNull(CustomFieldValidator.validate(listOf(FieldDraft("otp", "secret", true))))
        assertNotNull(CustomFieldValidator.validate(listOf(FieldDraft("KPEX_PASSKEY_PRIVATE_KEY_PEM", "pem", true))))
        assertNotNull(CustomFieldValidator.validate(listOf(FieldDraft("KPEX_PASSKEY_CREDENTIAL_ID", "cid", false))))
        assertNotNull(CustomFieldValidator.validate(listOf(FieldDraft("Password", "x", true))))
        assertNotNull(
            CustomFieldValidator.validate(
                listOf(
                    FieldDraft("Pin", "1", true),
                    FieldDraft("pin", "2", true)
                )
            )
        )
    }
}
