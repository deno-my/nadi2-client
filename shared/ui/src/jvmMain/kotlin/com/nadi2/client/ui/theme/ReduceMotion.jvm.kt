package com.nadi2.client.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.sun.jna.Function
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * System Settings > Accessibility > Motion > Reduce Motion on a Mac. macOS tells of a change only
 * through an Objective-C observer, so the setting is read again every second instead.
 * Windows and Linux are not read yet: motion stays on there.
 */
@Composable
actual fun systemReducesMotion(): Boolean {
    val reduced by produceState(MacReduceMotion.isOn()) {
        if (!MacReduceMotion.available) return@produceState
        while (true) {
            value = withContext(Dispatchers.IO) {
                delay(CHECK_EVERY_MS)
                MacReduceMotion.isOn()
            }
        }
    }
    return reduced
}

private const val CHECK_EVERY_MS = 1000L

/** `NSWorkspace.sharedWorkspace.accessibilityDisplayShouldReduceMotion`, called through JNA. */
internal object MacReduceMotion {
    val available: Boolean by lazy {
        System.getProperty("os.name").orEmpty().startsWith("Mac") && runCatching { workspace != null }.getOrDefault(false)
    }

    fun isOn(): Boolean = available && runCatching {
        // An Objective-C BOOL is one byte; the rest of the register is not defined.
        send.invokeInt(arrayOf(workspace, selector("accessibilityDisplayShouldReduceMotion"))) and 0xFF != 0
    }.getOrDefault(false)

    private val objc: NativeLibrary by lazy {
        NativeLibrary.getInstance("AppKit")
        NativeLibrary.getInstance("objc")
    }
    private val send: Function by lazy { objc.getFunction("objc_msgSend") }
    private val workspace: Pointer? by lazy {
        val type = objc.getFunction("objc_getClass").invokePointer(arrayOf("NSWorkspace"))
        send.invokePointer(arrayOf(type, selector("sharedWorkspace")))
    }

    private fun selector(name: String): Pointer = objc.getFunction("sel_registerName").invokePointer(arrayOf(name))
}
