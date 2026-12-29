package com.mijian.keepass.core.webdav

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class WebDavProviderTest {

    @Test
    fun `defaults to jianguoyun when url is null or blank`() {
        assertEquals(WebDavProvider.JIANGUOYUN, WebDavProvider.fromServerUrl(null))
        assertEquals(WebDavProvider.JIANGUOYUN, WebDavProvider.fromServerUrl(""))
        assertEquals(WebDavProvider.JIANGUOYUN, WebDavProvider.fromServerUrl("   "))
        assertEquals("", WebDavProvider.initialCustomUrl(null))
        assertEquals("", WebDavProvider.initialCustomUrl("  "))
    }

    @Test
    fun `recognizes jianguoyun url regardless of trailing slash or case`() {
        val variants = listOf(
            "https://dav.jianguoyun.com/dav/",
            "https://dav.jianguoyun.com/dav",
            "  https://dav.jianguoyun.com/dav///  ",
            "HTTPS://DAV.JIANGUOYUN.COM/dav/"
        )
        variants.forEach { url ->
            assertEquals(WebDavProvider.JIANGUOYUN, WebDavProvider.fromServerUrl(url), "url=$url")
            assertEquals("", WebDavProvider.initialCustomUrl(url), "url=$url")
        }
    }

    @Test
    fun `treats custom server and subpath urls as custom`() {
        val customUrls = listOf(
            "https://nas.example.com:5006/dav",
            "https://cloud.nextcloud.org/remote.php/dav/files/alice/",
            "https://dav.jianguoyun.com/dav/keepass"
        )
        customUrls.forEach { url ->
            assertEquals(WebDavProvider.CUSTOM, WebDavProvider.fromServerUrl(url), "url=$url")
            assertEquals(url, WebDavProvider.initialCustomUrl("  $url  "), "url=$url")
        }
    }

    @Test
    fun `resolves effective server url for preset and custom providers`() {
        assertEquals(
            "https://dav.jianguoyun.com/dav/",
            WebDavProvider.JIANGUOYUN.resolveServerUrl("https://ignored.example.com")
        )
        assertEquals(
            "https://nas.example.com/dav/",
            WebDavProvider.CUSTOM.resolveServerUrl("  https://nas.example.com/dav/  ")
        )
    }
}
