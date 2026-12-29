package com.mijian.keepass.core.vault

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DomainMatcherTest {

    @Test
    fun `matches exact host and sibling subdomains under same registrable domain`() {
        assertTrue(DomainMatcher.matchesWebDomain("https://github.com/login", "github.com"))
        assertTrue(DomainMatcher.matchesWebDomain("https://github.com", "gist.github.com"))
        assertTrue(DomainMatcher.matchesWebDomain("https://mail.qq.com", "wx.qq.com"))
        assertTrue(DomainMatcher.matchesWebDomain("https://account.aliyun.com.cn:8443/login", "www.aliyun.com.cn"))
    }

    @Test
    fun `rejects unrelated domains sharing multi-part public suffixes`() {
        assertFalse(DomainMatcher.matchesWebDomain("https://foo.com.cn", "bar.com.cn"))
        assertFalse(DomainMatcher.matchesWebDomain("https://com.cn", "aliyun.com.cn"))
        assertFalse(DomainMatcher.matchesWebDomain("https://evilgithub.com", "github.com"))
        assertFalse(DomainMatcher.matchesWebDomain("http://192.168.1.1", "192.168.1.2"))
        assertFalse(DomainMatcher.matchesWebDomain("androidapp://com.example.app", "example.com"))
    }

    @Test
    fun `extracts registrable domains accurately`() {
        assertEquals("github.com", DomainMatcher.registrableDomain("api.v2.github.com"))
        assertEquals("aliyun.com.cn", DomainMatcher.registrableDomain("ecs.console.aliyun.com.cn"))
        assertEquals("bbc.co.uk", DomainMatcher.registrableDomain("www.bbc.co.uk"))
        assertEquals("192.168.1.1", DomainMatcher.registrableDomain("192.168.1.1"))
    }
}
