package com.nadi2.client.computer

/**
 * Sees and controls the desktop of this computer. It names no driver, so one can replace another.
 * Running commands and moving files are not part of it.
 *
 * Every call throws [ComputerUseException] when it fails. A call that is cancelled or fails has let go
 * of the keys and mouse buttons it held.
 */
interface ComputerUseBackend {
    /** What this driver can promise. Read it before offering a feature that depends on it. */
    val limits: ComputerUseLimits

    /** The controls of the front app. With [since], only what changed after that [UiTree.revision]. */
    suspend fun readControls(since: Long? = null): UiTree

    /** The main screen as a JPEG. With [since], [Screenshot.Unchanged] when nothing changed after that frame. */
    suspend fun screenshot(maxWidth: Int = 1280, quality: Int = 75, since: Long? = null): Screenshot

    /** Presses a control without moving the mouse. */
    suspend fun press(control: UiControl)

    /** Replaces the text of a control without moving the mouse. */
    suspend fun setText(control: UiControl, text: String)

    /** Clicks a place on the screen. This moves the person's own mouse. */
    suspend fun click(target: ClickTarget, button: MouseButton = MouseButton.Left, double: Boolean = false)

    /** Types into whatever has the keyboard. */
    suspend fun type(text: String)

    /** Presses keys together, for example `cmd` and `k`. */
    suspend fun hotkey(keys: List<String>)

    /** Turns the wheel at a place on the screen; above zero is up. This moves the person's own mouse. */
    suspend fun scroll(at: ScreenPoint, clicks: Int)

    /** Lets go of every key and mouse button the driver holds. */
    suspend fun releaseAll()

    /** Lets go of everything and stops the driver. Safe to call more than once. */
    suspend fun close()
}

/** What a driver can and cannot promise. */
data class ComputerUseLimits(
    /** Whether it can be held to one app, so that nothing of another app is read, captured or clicked. */
    val canLimitToOneApp: Boolean,
)

/** A place on the screen, in the units control bounds are in. */
data class ScreenPoint(val x: Double, val y: Double)

data class ControlBounds(val x: Int, val y: Int, val width: Int, val height: Int) {
    /** The middle, or null for a control with no size, which has no place to click. */
    val center: ScreenPoint? get() = if (width > 0 && height > 0) ScreenPoint(x + width / 2.0, y + height / 2.0) else null
}

/** One control. [id] holds only for the tree it came from. */
data class UiControl(
    val id: String,
    val role: String,
    val name: String,
    val text: String,
    val bounds: ControlBounds,
    val editable: Boolean,
    val focused: Boolean,
)

/** The controls at one moment, or what changed since an earlier one. */
sealed interface UiTree {
    val revision: Long

    data class Full(override val revision: Long, val controls: List<UiControl>, val truncated: Boolean) : UiTree

    data class Changes(
        override val revision: Long,
        val added: List<UiControl>,
        val changed: List<UiControl>,
        val removedIds: List<String>,
    ) : UiTree
}

sealed interface Screenshot {
    /** Names the picture, to click on it or to ask whether the screen changed since. */
    val frame: Long

    class Image(override val frame: Long, val width: Int, val height: Int, val jpeg: ByteArray) : Screenshot

    data class Unchanged(override val frame: Long) : Screenshot
}

/** Where to click. Each names the [Screenshot.frame] it was chosen on, and the click is refused when that place has changed since. */
sealed interface ClickTarget {
    val frame: Long

    /** A pixel of a screenshot that was [imageWidth] by [imageHeight]. */
    data class InImage(val x: Double, val y: Double, val imageWidth: Int, val imageHeight: Int, override val frame: Long) : ClickTarget

    data class OnScreen(val point: ScreenPoint, override val frame: Long) : ClickTarget
}

enum class MouseButton { Left, Right, Middle }

/** Why a call failed. Messages may hold what a driver said, and never a token. */
sealed class ComputerUseException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** The screen changed where the click was meant to land. Nothing was clicked; look again. */
    class StaleTarget(message: String) : ComputerUseException(message)

    /** The driver refused the call. */
    class Refused(message: String) : ComputerUseException(message)

    /** The driver could not do it. */
    class Failed(message: String, cause: Throwable? = null) : ComputerUseException(message, cause)

    /** The driver is not running, or stopped by itself. */
    class NotRunning(message: String, cause: Throwable? = null) : ComputerUseException(message, cause)
}
