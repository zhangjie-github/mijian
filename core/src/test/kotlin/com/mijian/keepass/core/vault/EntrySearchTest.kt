package com.mijian.keepass.core.vault

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EntrySearchTest {

    private fun entry(
        id: String,
        title: String,
        username: String = "",
        url: String = "",
        notes: String = "",
        tags: List<String> = emptyList(),
        extraFields: List<CustomFieldMeta> = emptyList()
    ) = EntryItem(
        id = id,
        groupId = null,
        title = title,
        username = username,
        url = url,
        notes = notes,
        tags = tags,
        extraFields = extraFields,
        standardIconId = 1,
        customIconId = null,
        hasTotp = false,
        isExpired = false
    )

    private val entries = listOf(
        entry("1", "GitHub", "octocat", "https://github.com", tags = listOf("dev")),
        entry("2", "公司邮箱", "alice@corp.example", "https://mail.corp.example"),
        entry("3", "路由器", "admin", "http://192.168.1.1", notes = "放在书房")
    )

    @Test
    fun `blank query returns everything`() {
        assertEquals(entries.size, entries.filter { it.matches("") }.size)
        assertEquals(entries.size, entries.filter { it.matches("   ") }.size)
    }

    @Test
    fun `matches title case insensitively`() {
        val hits = entries.filter { it.matches("github") }
        assertEquals(1, hits.size)
        assertEquals("GitHub", hits.first().title)
    }

    @Test
    fun `matches username url notes and tags`() {
        assertEquals("公司邮箱", entries.filter { it.matches("alice") }.single().title)
        assertEquals("路由器", entries.filter { it.matches("192.168") }.single().title)
        assertEquals("路由器", entries.filter { it.matches("书房") }.single().title)
        assertEquals("GitHub", entries.filter { it.matches("dev") }.single().title)
    }

    @Test
    fun `returns nothing for unknown query`() {
        assertTrue(entries.filter { it.matches("nope-not-here") }.isEmpty())
    }

    @Test
    fun `snapshot search uses the same rules`() {
        val snapshot = VaultSnapshot(groups = emptyList(), entries = entries)
        assertEquals(3, snapshot.search("").size)
        assertEquals(listOf("GitHub"), snapshot.search("GIT").map { it.title })
        assertFalse(snapshot.search("corp").isEmpty())
    }

    @Test
    fun `supports multi-token queries across fields`() {
        assertEquals(listOf("GitHub"), entries.searchFuzzy("git dev").map { it.title })
        assertEquals(listOf("公司邮箱"), entries.searchFuzzy("公司 alice").map { it.title })
        assertEquals(listOf("路由器"), entries.searchFuzzy("书房 路由").map { it.title })
        assertTrue(entries.searchFuzzy("github unknown").isEmpty())
    }

    @Test
    fun `supports subsequence fuzzy matching for camelcase initials and skipped chars`() {
        val extended = entries + listOf(
            entry("4", "Google Cloud Engine", "ops@gcp.example"),
            entry("5", "招商银行信用卡", "6225****1234")
        )
        assertEquals(listOf("GitHub"), extended.searchFuzzy("gh").map { it.title })
        assertEquals(listOf("GitHub"), extended.searchFuzzy("gthb").map { it.title })
        assertEquals(listOf("Google Cloud Engine"), extended.searchFuzzy("gce").map { it.title })
        assertEquals(listOf("路由器"), extended.searchFuzzy("路器").map { it.title })
        assertEquals(listOf("招商银行信用卡"), extended.searchFuzzy("银行卡").map { it.title })
    }

    @Test
    fun `supports typo tolerance for deletion transposition substitution and chinese typo`() {
        assertEquals(listOf("GitHub"), entries.searchFuzzy("gihub").map { it.title })
        assertEquals(listOf("GitHub"), entries.searchFuzzy("githbu").map { it.title })
        assertEquals(listOf("GitHub"), entries.searchFuzzy("githob").map { it.title })
        assertEquals(listOf("GitHub"), entries.searchFuzzy("gitthub").map { it.title })
        assertEquals(listOf("公司邮箱"), entries.searchFuzzy("alcie").map { it.title })
        assertEquals(listOf("路由器"), entries.searchFuzzy("路由起").map { it.title })
    }

    @Test
    fun `supports chinese pinyin initials full pinyin polyphones mixed latin and pinyin typo`() {
        val chineseEntries = listOf(
            entry("1", "公司邮箱", "alice@corp.example"),
            entry("2", "路由器", "admin", notes = "放在书房"),
            entry("3", "招商银行", "6225"),
            entry("4", "QQ邮箱", "12345@qq.com"),
            entry("5", "坚果云", "user@example.com", "https://dav.jianguoyun.com/dav/"),
            entry("6", "哔哩哔哩", "bili_user")
        )

        assertEquals(listOf("公司邮箱"), chineseEntries.searchFuzzy("gsyx").map { it.title })
        assertEquals(listOf("公司邮箱"), chineseEntries.searchFuzzy("gongsi").map { it.title })
        assertEquals(listOf("公司邮箱"), chineseEntries.searchFuzzy("gongsiyx").map { it.title })
        assertEquals(listOf("路由器"), chineseEntries.searchFuzzy("lyq").map { it.title })
        assertEquals(listOf("路由器"), chineseEntries.searchFuzzy("luyou").map { it.title })
        assertEquals(listOf("招商银行"), chineseEntries.searchFuzzy("zsyh").map { it.title })
        assertEquals(listOf("招商银行"), chineseEntries.searchFuzzy("yinhang").map { it.title })
        assertEquals(listOf("招商银行"), chineseEntries.searchFuzzy("zhsh").map { it.title })
        assertEquals(listOf("QQ邮箱"), chineseEntries.searchFuzzy("qqyx").map { it.title })
        assertEquals(listOf("坚果云"), chineseEntries.searchFuzzy("jgy").map { it.title })
        assertEquals(listOf("坚果云"), chineseEntries.searchFuzzy("jianguyun").map { it.title })
        assertEquals(listOf("哔哩哔哩"), chineseEntries.searchFuzzy("blbl").map { it.title })
    }

    @Test
    fun `ranks exact and prefix title matches ahead of substring fuzzy and notes matches`() {
        val pool = listOf(
            entry("1", "备忘录", notes = "contains git command"),
            entry("2", "DigitalOcean", "ops"),
            entry("3", "GitHub", "octocat"),
            entry("4", "Git", "dev")
        )
        val ranked = pool.searchFuzzy("git").map { it.title }
        assertEquals(listOf("Git", "GitHub", "DigitalOcean", "备忘录"), ranked)
    }

    @Test
    fun `avoids sparse subsequence false positives inside long notes`() {
        val longNoteEntry = entry(
            "1",
            "备忘录",
            notes = "alpha something beta something gamma something delta"
        )
        assertFalse(longNoteEntry.matches("abgd"))
    }

    @Test
    fun `matches custom field name and plain value with fuzzy and pinyin`() {
        val customEntry = entry(
            "1",
            "银行账户",
            extraFields = listOf(
                CustomFieldMeta(name = "安全密保", protected = false, plainValue = "北京海淀"),
                CustomFieldMeta(name = "PIN", protected = true, plainValue = null)
            )
        )
        assertTrue(customEntry.matches("aqmb"))
        assertTrue(customEntry.matches("haidian"))
        assertTrue(customEntry.matches("pin"))
    }
}
