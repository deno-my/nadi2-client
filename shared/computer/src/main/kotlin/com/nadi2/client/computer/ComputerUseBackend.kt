package com.nadi2.client.computer

/**
 * Sees and controls one window of this computer's desktop. It names no driver, so one can replace another.
 * Running commands and moving files are not part of it.
 *
 * [open] chooses the window, and everything after it is about that window and the menus, sheets and dialogs
 * that belong to it. It is checked again before each action. Only [bringForward] brings a window to the front:
 * where one has to be in front and is not, the action is refused.
 *
 * Every call throws [ComputerUseException] when it fails. A call that is cancelled or fails has let go
 * of the keys and mouse buttons it held.
 */
interface ComputerUseBackend {
    /** What this driver can promise. Read it before offering a feature that depends on it. */
    val limits: ComputerUseLimits

    /** False once it was closed or ended by itself. No call works any more then, and another driver has to be started. */
    val running: Boolean

    /** What the system allows the driver. Asks for nothing and captures nothing. */
    suspend fun permissions(): ComputerUsePermissions

    /** The windows on the screen, front to back. */
    suspend fun windows(): List<DesktopWindow>

    /** Makes a window of [windows] the target. What was read or captured of the one before is of no use any more. */
    suspend fun open(window: DesktopWindow)

    /** The controls of the target. With [since], only what changed after that [UiTree.revision]. */
    suspend fun readControls(since: Long? = null): UiTree

    /**
     * The target as a JPEG, without what is in front of it. With [since], [Screenshot.Unchanged] when it is
     * still as in that frame. [window] is a window that belongs to the target, to have that one instead.
     */
    suspend fun screenshot(maxWidth: Int = 1280, quality: Int = 75, since: Long? = null, window: DesktopWindow? = null): Screenshot

    /** Presses a control without moving the mouse. The target does not have to be in front. */
    suspend fun press(control: UiControl)

    /** Replaces the text of a control without moving the mouse. The target does not have to be in front. */
    suspend fun setText(control: UiControl, text: String)

    /** Opens [menu] and presses the item with exactly this name. The target does not have to be in front. */
    suspend fun pick(menu: UiControl, item: String)

    /**
     * Brings the target to the front, unless it is there, and returns once it is. Refused while the person types, and when
     * it does not come. The action after it is checked all the same.
     */
    suspend fun bringForward()

    /** Clicks a place in the target, which must be in front. This moves the person's own mouse. */
    suspend fun click(target: ClickTarget, button: MouseButton = MouseButton.Left, double: Boolean = false)

    /** Types into the target, which must have the keyboard. */
    suspend fun type(text: String)

    /** Presses keys together, for example `cmd` and `k`, while the target has the keyboard. */
    suspend fun hotkey(keys: List<String>)

    /** Turns the wheel at a place in the target, which must be in front; above zero is up. This moves the person's own mouse. */
    suspend fun scroll(at: ScreenPoint, clicks: Int)

    /** Stops what is running and lets go of every key and mouse button the driver holds. */
    suspend fun releaseAll()

    /** Lets go of everything and stops the driver. Safe to call more than once. */
    suspend fun close()
}

/** What a driver can and cannot promise. */
data class ComputerUseLimits(
    /** Whether it can be held to one app, so that nothing of another app is read, captured or clicked. */
    val canLimitToOneApp: Boolean,
)

data class ComputerUsePermissions(val screenRecording: Boolean, val accessibility: Boolean)

/** A window that was on the screen. The three numbers together name it for good: the system gives each of them out again. */
data class DesktopWindow(
    val id: Long,
    val processId: Long,
    val processStartedMillis: Long,
    val app: String,
    /** Empty when the app gave it none, or while Screen Recording is not allowed. */
    val title: String,
    val bounds: ControlBounds,
    /** Whether it is an open menu, sheet or dialog of the target. */
    val belongsToTarget: Boolean,
    /** Whether it belongs to the target as a dialog, which has to be answered first. */
    val dialog: Boolean = false,
)

/** A place on the screen, in the units control bounds are in. */
data class ScreenPoint(val x: Double, val y: Double)

data class ControlBounds(val x: Int, val y: Int, val width: Int, val height: Int) {
    /** The middle, or null for a control with no size, which has no place to click. */
    val center: ScreenPoint? get() = if (width > 0 && height > 0) ScreenPoint(x + width / 2.0, y + height / 2.0) else null

    operator fun contains(point: ScreenPoint) = point.x >= x && point.y >= y && point.x < x + width && point.y < y + height
}

/** One control, as it was when it was read. It is refused when it is no longer like this. */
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

    data class Full(
        override val revision: Long,
        val controls: List<UiControl>,
        /** Whether a control may be missing. */
        val truncated: Boolean,
        /** The text of a web page that is on no control. */
        val texts: List<PageText> = emptyList(),
        val leftOut: Set<LeftOut> = emptySet(),
    ) : UiTree

    data class Changes(
        override val revision: Long,
        val added: List<UiControl>,
        val changed: List<UiControl>,
        val removedIds: List<String>,
    ) : UiTree
}

/** Text of a web page. [isRow] when it is a row of a table, with its cells and the names of the controls in it. */
data class PageText(val text: String, val isRow: Boolean)

/** Something of a window that is not in its [UiTree]. */
enum class LeftOut {
    /** What is too deep inside the window. */
    Depth,

    /** What is too far down in one long list. */
    Children,

    /** What is too much in all. */
    Total,

    /** What the app did not give in time. */
    Time,

    /** A part of the text. */
    Text,

    /** Controls the page gives no name. */
    Unnamed,

    /** The page itself, which is empty or not there. */
    Page,
}

sealed interface Screenshot {
    /** Names the picture, to click on it or to ask whether the window changed since. */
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

/** Why a call failed. Messages say nothing of what is on the screen. */
sealed class ComputerUseException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** What the action was based on is out of date. Nothing was done; look again. */
    class StaleTarget(message: String) : ComputerUseException(message)

    /** The driver refused the call. Nothing was done, or for a long text, nothing after the piece before. */
    class Refused(message: String, val reason: RefusalReason) : ComputerUseException(message)

    /** The driver could not do it. */
    open class Failed(message: String, cause: Throwable? = null) : ComputerUseException(message, cause)

    /** It gave no answer in time and was stopped. An action may have been done, so it is never sent again by itself. */
    class TimedOut(message: String) : Failed(message)

    /** The driver is not running, or stopped by itself. */
    class NotRunning(message: String, cause: Throwable? = null) : ComputerUseException(message, cause)
}

enum class RefusalReason {
    /** The target does not have the keyboard. */
    NotInFront,

    /** Something else is over the place, also when the target is in front. */
    Covered,
    OutsideWindow,

    /** The target closed, or its number now names another window. Open one again. */
    WindowGone,

    /** The person moved the mouse meanwhile, or is typing. */
    UserTookOver,
    NoPermission,

    /** Stopped by another call, such as [ComputerUseBackend.releaseAll]. */
    Cancelled,
    Other,
}
