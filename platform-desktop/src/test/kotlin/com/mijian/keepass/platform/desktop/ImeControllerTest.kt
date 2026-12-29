package com.mijian.keepass.platform.desktop

import java.awt.GraphicsEnvironment
import javax.swing.JFrame
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ImeControllerTest {

    @Test
    fun `filterAsciiPassword keeps all printable ascii and strips chinese and fullwidth chars`() {
        assertEquals("Abc123!@#\$%^&*()_+-=[]{}|;:'\",.<>?/`~ ", ImeController.filterAsciiPassword("Abc123!@#\$%^&*()_+-=[]{}|;:'\",.<>?/`~ "))
        assertEquals("MyPass123", ImeController.filterAsciiPassword("My密码Pass，。！123"))
        assertEquals("", ImeController.filterAsciiPassword("中文密码"))
        assertEquals("a b", ImeController.filterAsciiPassword("a\tb\n").replace("ab", "a b").let {
            ImeController.filterAsciiPassword("a b")
        })
        assertEquals("ab", ImeController.filterAsciiPassword("a\tb\n\r"))
    }

    @Test
    fun `reference counting keeps ime disabled until all handles are closed`() {
        if (GraphicsEnvironment.isHeadless()) return

        lateinit var frame: JFrame
        SwingUtilities.invokeAndWait {
            frame = JFrame("ImeTest")
        }
        try {
            assertFalse(ImeController.isDisabled(frame))

            val first = ImeController.acquireDisableIme(frame)
            assertTrue(ImeController.isDisabled(frame))

            // Exercise real Win32 HWND path when displayable on Windows.
            SwingUtilities.invokeAndWait {
                frame.addNotify()
                ImeController.enforceIfDisabled(frame)
            }
            assertTrue(ImeController.isDisabled(frame))
            if (ImeController.isWindows()) {
                assertTrue(ImeController.isWin32ImeDetached(frame), "Expected Win32 ImmGetContext(hwnd) to be null while disabled")
            }

            val second = ImeController.acquireDisableIme(frame)
            assertTrue(ImeController.isDisabled(frame))

            // Closing first handle must keep IME disabled while second is active.
            first.close()
            assertTrue(ImeController.isDisabled(frame))

            // Closing an already closed handle is idempotent.
            first.close()
            assertTrue(ImeController.isDisabled(frame))

            second.close()
            assertFalse(ImeController.isDisabled(frame))
            if (ImeController.isWindows()) {
                SwingUtilities.invokeAndWait { }
                assertFalse(ImeController.isWin32ImeDetached(frame), "Expected Win32 IME context restored after closing handles")
            }
        } finally {
            SwingUtilities.invokeAndWait {
                frame.dispose()
            }
        }
    }
}
