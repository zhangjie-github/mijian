package com.mijian.keepass.platform.desktop

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class DesktopPathsTest {

    @Test
    fun `webdav working copies live outside the engine cache`() {
        val cache = DesktopPaths.cacheDir.toPath().toAbsolutePath().normalize()
        val webdav = DesktopPaths.webDavDir.toPath().toAbsolutePath().normalize()

        // Locking wipes cacheDir recursively, so a webdav copy under it would
        // vanish and the unlock page would report a missing file.
        assertFalse(
            webdav.startsWith(cache),
            "webdav dir $webdav must not sit under cacheDir $cache"
        )
        assertFalse(cache.startsWith(webdav))
    }
}
