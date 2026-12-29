package com.mijian.keepass.platform.desktop

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef.HWND
import com.sun.jna.platform.win32.WinUser
import com.sun.jna.win32.StdCallLibrary
import java.awt.Component
import java.awt.Container
import java.awt.Window
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.util.WeakHashMap
import javax.swing.SwingUtilities

/**
 * Temporarily disables OS-level CJK Input Method Editors (IME) on a desktop
 * AWT/Compose window while a password field has focus so users do not need to
 * manually toggle Chinese IME to English before typing passwords.
 *
 * On Windows 10/11 this combines AWT's `enableInputMethods(false)` with Win32
 * `ImmAssociateContextEx(hWnd, NULL, 0)` (which suppresses both legacy IMM32
 * and modern TSF Chinese IMEs such as Microsoft Pinyin, Sogou, and WeType on
 * the target window only, without altering the user's global IME state). When
 * all active disable tokens are released, `IACE_DEFAULT` restores full IME
 * support for normal fields such as search, entry titles, and notes.
 */
object ImeController {

    private const val IACE_DEFAULT = 0x0010

    private interface User32Extra : StdCallLibrary {
        fun GetFocus(): HWND?

        companion object {
            val INSTANCE: User32Extra? by lazy {
                if (!isWindows()) null
                else runCatching { Native.load("user32", User32Extra::class.java) }.getOrNull()
            }
        }
    }

    private interface Imm32 : StdCallLibrary {
        fun ImmAssociateContextEx(hWnd: HWND, hIMC: Pointer?, dwFlags: Int): Boolean
        fun ImmGetContext(hWnd: HWND): Pointer?
        fun ImmSetOpenStatus(hIMC: Pointer, fOpen: Boolean): Boolean
        fun ImmReleaseContext(hWnd: HWND, hIMC: Pointer): Boolean

        companion object {
            val INSTANCE: Imm32? by lazy {
                if (!isWindows()) null
                else runCatching { Native.load("imm32", Imm32::class.java) }.getOrNull()
            }
        }
    }

    private class WindowState(
        var disableCount: Int = 0,
        val focusListener: WindowAdapter
    )

    private val lock = Any()
    private val states = WeakHashMap<Window, WindowState>()

    fun isWindows(): Boolean =
        System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)

    /**
     * Retains only printable ASCII characters (`0x20..0x7E`): English letters,
     * digits, spaces, and standard English keyboard symbols.
     */
    fun filterAsciiPassword(input: String): String {
        if (input.all { it.code in 0x20..0x7E }) return input
        return buildString(input.length) {
            for (ch in input) {
                if (ch.code in 0x20..0x7E) append(ch)
            }
        }
    }

    /**
     * Acquires a reference-counted IME suppression handle for [window].
     * While at least one handle is open, IME stays disabled on [window] even
     * across Alt+Tab window focus changes. Closing the last handle restores
     * normal OS IME behavior.
     */
    fun acquireDisableIme(window: Window): AutoCloseable {
        var released = false
        synchronized(lock) {
            val state = states.getOrPut(window) {
                val listener = object : WindowAdapter() {
                    override fun windowGainedFocus(e: WindowEvent?) {
                        if (isDisabled(window)) {
                            applyOnEdt(window, enabled = false, deferAgain = true)
                        }
                    }

                    override fun windowActivated(e: WindowEvent?) {
                        if (isDisabled(window)) {
                            applyOnEdt(window, enabled = false, deferAgain = true)
                        }
                    }
                }
                window.addWindowFocusListener(listener)
                window.addWindowListener(listener)
                WindowState(disableCount = 0, focusListener = listener)
            }
            state.disableCount++
        }

        applyOnEdt(window, enabled = false, deferAgain = true)

        return AutoCloseable {
            val shouldRestore: Boolean
            var listenerToRemove: WindowAdapter? = null
            synchronized(lock) {
                if (released) return@AutoCloseable
                released = true
                val state = states[window] ?: return@AutoCloseable
                state.disableCount = (state.disableCount - 1).coerceAtLeast(0)
                shouldRestore = state.disableCount == 0
                if (shouldRestore) {
                    listenerToRemove = state.focusListener
                    states.remove(window)
                }
            }
            listenerToRemove?.let { listener ->
                runOnEdt {
                    window.removeWindowFocusListener(listener)
                    window.removeWindowListener(listener)
                }
            }
            if (shouldRestore) {
                applyOnEdt(window, enabled = true, deferAgain = false)
            }
        }
    }

    /**
     * Re-asserts IME suppression if at least one disable handle is currently
     * held for [window] (useful right after Compose focus transitions).
     */
    fun enforceIfDisabled(window: Window) {
        if (isDisabled(window)) {
            applyOnEdt(window, enabled = false, deferAgain = true)
        }
    }

    internal fun isDisabled(window: Window): Boolean = synchronized(lock) {
        (states[window]?.disableCount ?: 0) > 0
    }

    internal fun isWin32ImeDetached(window: Window): Boolean {
        if (!isWindows() || !window.isDisplayable) return false
        val imm = Imm32.INSTANCE ?: return false
        val ptr = runCatching { Native.getWindowPointer(window) }.getOrNull() ?: return false
        val hwnd = HWND(ptr)
        val hImc = imm.ImmGetContext(hwnd)
        if (hImc != null) {
            imm.ImmReleaseContext(hwnd, hImc)
            return false
        }
        return true
    }

    private fun runOnEdt(action: () -> Unit) {
        if (SwingUtilities.isEventDispatchThread()) {
            action()
        } else {
            SwingUtilities.invokeLater(action)
        }
    }

    private fun applyOnEdt(window: Window, enabled: Boolean, deferAgain: Boolean) {
        runOnEdt {
            // Re-check current state inside EDT in case a handle was released in between.
            val targetEnabled = !isDisabled(window)
            if (targetEnabled == enabled) {
                applyImeState(window, enabled)
            }
            if (deferAgain && !enabled) {
                // Run one EDT tick later too so we win over Compose's async resetFocus().
                SwingUtilities.invokeLater {
                    if (isDisabled(window)) {
                        applyImeState(window, enabled = false)
                    }
                }
            }
        }
    }

    private fun applyImeState(window: Window, enabled: Boolean) {
        applyAwtImeState(window, enabled)
        if (isWindows() && window.isDisplayable) {
            applyWin32ImeState(window, enabled)
        }
    }

    private fun applyAwtImeState(component: Component, enabled: Boolean) {
        if (!enabled) {
            runCatching { component.inputContext?.endComposition() }
        }
        runCatching { component.enableInputMethods(enabled) }
        if (component is Container) {
            for (child in component.components) {
                applyAwtImeState(child, enabled)
            }
        }
    }

    private fun applyWin32ImeState(window: Window, enabled: Boolean) {
        val imm = Imm32.INSTANCE ?: return
        val topPointer = runCatching { Native.getWindowPointer(window) }.getOrNull() ?: return
        val topHwnd = HWND(topPointer)
        val targets = linkedSetOf(topHwnd)

        runCatching {
            User32.INSTANCE.EnumChildWindows(
                topHwnd,
                WinUser.WNDENUMPROC { childHwnd, _ ->
                    if (childHwnd != null) {
                        targets.add(childHwnd)
                    }
                    true
                },
                null
            )
        }

        runCatching {
            val focused = User32Extra.INSTANCE?.GetFocus()
            if (focused != null) {
                val root = User32.INSTANCE.GetAncestor(focused, WinUser.GA_ROOT)
                if (focused == topHwnd || root == topHwnd) {
                    targets.add(focused)
                }
            }
        }

        for (hwnd in targets) {
            runCatching {
                if (!enabled) {
                    val hImc = imm.ImmGetContext(hwnd)
                    if (hImc != null) {
                        runCatching { imm.ImmSetOpenStatus(hImc, false) }
                        runCatching { imm.ImmReleaseContext(hwnd, hImc) }
                    }
                    imm.ImmAssociateContextEx(hwnd, null, 0)
                } else {
                    imm.ImmAssociateContextEx(hwnd, null, IACE_DEFAULT)
                }
            }
        }
    }
}
