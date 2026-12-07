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
        tags: List<String> = emptyList()
    ) = EntryItem(
        id = id,
        groupId = null,
        title = title,
        username = username,
        url = url,
        notes = notes,
        tags = tags,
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
}
