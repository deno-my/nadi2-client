package com.nadi2.client.desktop.demo

import androidx.compose.runtime.tooling.ComposeToolingApi
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextRange
import com.nadi2.client.data.notify.ChatAlert
import com.nadi2.client.data.notify.SystemNotifier
import com.nadi2.client.desktop.fake.FakeBots
import java.awt.Component
import java.awt.EventQueue
import java.awt.Window
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTargetDragEvent
import java.awt.dnd.DropTargetDropEvent
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import java.io.File
import kotlin.concurrent.thread
import org.jetbrains.skia.Image
import org.jetbrains.skiko.SkiaLayer

/**
 * Works the demo's window from a file, for screenshots of the real app without taking the mouse:
 * each line added to [file] is one step, with points from the window's top left corner. `click x
 * y`, `menu x y` (right click), `move x y`, `drag x y x y` (from one point to the other), `drop x y FILE` (a file dragged from the Finder), `wheel x y n` (down by n notches), `swipe x y n` (two fingers on a trackpad, n points to the right), `key CODE [meta]` with a [KeyEvent] code, `type words`, `size w h`, and
 * `alert`, a bot's news as a notification. `menus`, `window` and `fields` print the menus, the window's place and what is typed in its fields, and
 * `choose File > New…` picks a menu's item; one title alone is of the menu bar icon's menu.
 * `shot FILE` saves what the window shows as a PNG, where the screen itself cannot be captured.
 * `press , 43 meta` presses a key as macOS does, with its key code on the keyboard.
 */
internal fun followSteps(window: Window, file: File, notifier: SystemNotifier) = thread(isDaemon = true, name = "demo steps") {
    file.writeText("")
    var done = 0
    while (true) {
        val steps = file.readLines()
        for (step in steps.drop(done)) {
            val words = step.split(' ').filter { it.isNotEmpty() }
            if (words.firstOrNull() == "alert") {
                notifier.show(ChatAlert(ChatAlert.Kind.REPLY, "Travel planner", "Your Penang day plan is ready.", FakeBots.TRAVEL), sound = false)
            } else if (words.firstOrNull() == "menus") {
                NativeMenus.describe(::println)
            } else if (words.firstOrNull() == "choose") {
                val path = step.substringAfter(' ').split(" > ")
                NativeMenus.choose(path) { println("Menu ${path.joinToString(" > ")}: ${if (it) "chosen" else "not there"}") }
            } else if (words.firstOrNull() == "press") {
                val held = mapOf("shift" to 1L, "ctrl" to 2L, "alt" to 4L, "meta" to 8L)
                NativeMenus.press(words[1], words[2].toInt(), words.drop(3).sumOf { held.getValue(it) } shl 17)
            } else if (words.firstOrNull() == "shot") {
                EventQueue.invokeAndWait {
                    val skia = all(window).filterIsInstance<SkiaLayer>().first()
                    skia.screenshot()?.use { shown -> Image.makeFromBitmap(shown).use { File(step.substringAfter(' ')).writeBytes(checkNotNull(it.encodeToData()).bytes) } }
                }
            } else if (words.firstOrNull() == "fields") {
                EventQueue.invokeAndWait { println("Fields: ${fields(window as ComposeWindow)}") }
            } else if (words.firstOrNull() == "window") {
                EventQueue.invokeAndWait { println("Window: visible ${window.isVisible}, ${window.bounds}, state ${(window as java.awt.Frame).extendedState}, focused ${window.isFocused}, keys go to ${java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().focusOwner?.javaClass?.name}") }
            } else {
                EventQueue.invokeAndWait { take(window, words) }
            }
            Thread.sleep(STEP_MS)
        }
        done = steps.size
        Thread.sleep(STEP_MS)
    }
}

private const val STEP_MS = 120L

private fun take(window: Window, step: List<String>) {
    val numbers = step.drop(1).mapNotNull { it.toIntOrNull() }
    when (step.firstOrNull()) {
        "click" -> press(window, numbers[0], numbers[1], MouseEvent.BUTTON1, InputEvent.BUTTON1_DOWN_MASK)
        "menu" -> press(window, numbers[0], numbers[1], MouseEvent.BUTTON3, InputEvent.BUTTON3_DOWN_MASK)
        "move" -> mouse(window, MouseEvent.MOUSE_MOVED, numbers[0], numbers[1])
        "drag" -> {
            val (fromX, fromY, toX, toY) = numbers
            mouse(window, MouseEvent.MOUSE_MOVED, fromX, fromY)
            mouse(window, MouseEvent.MOUSE_PRESSED, fromX, fromY, MouseEvent.BUTTON1, InputEvent.BUTTON1_DOWN_MASK)
            for (i in 1..DRAG_MOVES) mouse(window, MouseEvent.MOUSE_DRAGGED, fromX + (toX - fromX) * i / DRAG_MOVES, fromY + (toY - fromY) * i / DRAG_MOVES, MouseEvent.NOBUTTON, InputEvent.BUTTON1_DOWN_MASK)
            mouse(window, MouseEvent.MOUSE_RELEASED, toX, toY, MouseEvent.BUTTON1)
        }
        "drop" -> drop(window, numbers[0], numbers[1], File(step.drop(3).joinToString(" ")))
        "wheel" -> {
            val target = canvas(window)
            val at = javax.swing.SwingUtilities.convertPoint(window, numbers[0], numbers[1], target)
            target.dispatchEvent(MouseWheelEvent(target, MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(), 0, at.x, at.y, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 1, numbers[2]))
        }
        "swipe" -> {
            val target = canvas(window)
            val at = javax.swing.SwingUtilities.convertPoint(window, numbers[0], numbers[1], target)
            // As Java hands a trackpad over: sideways with Shift, in parts of a notch that it adds up to whole ones.
            var left = 0.0
            repeat(SWIPE_MOVES) {
                val turn = numbers[2] / 10.0 / SWIPE_MOVES
                left += turn
                val notches = Math.round(left).toInt()
                left -= notches
                target.dispatchEvent(MouseWheelEvent(target, MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(), InputEvent.SHIFT_DOWN_MASK, at.x, at.y, 0, 0, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 1, -notches, -turn))
            }
        }
        "type" -> {
            val target = canvas(window)
            for (c in step.drop(1).joinToString(" ")) {
                val event = KeyEvent(target, KeyEvent.KEY_TYPED, System.currentTimeMillis(), 0, KeyEvent.VK_UNDEFINED, c)
                for (l in target.keyListeners) l.keyTyped(event)
            }
        }
        "size" -> window.setSize(numbers[0], numbers[1])
        "key" -> for (kind in listOf(KeyEvent.KEY_PRESSED, KeyEvent.KEY_RELEASED)) {
            val target = canvas(window)
            val event = KeyEvent(target, kind, System.currentTimeMillis(), if ("meta" in step) InputEvent.META_DOWN_MASK else 0, numbers[0], KeyEvent.CHAR_UNDEFINED)
            // Handed over directly: the system gives keys only to the window in front.
            for (l in target.keyListeners) if (kind == KeyEvent.KEY_PRESSED) l.keyPressed(event) else l.keyReleased(event)
        }
    }
}

private const val DRAG_MOVES = 12
private const val SWIPE_MOVES = 12

/** Lets [file] go over the window, as the Finder does. Only a real drag has a source to ask, so the events carry the file themselves. */
private fun drop(window: Window, x: Int, y: Int, file: File) {
    val target = all(window).firstNotNullOf { it.dropTarget?.takeIf { drop -> drop.isActive } }
    val at = javax.swing.SwingUtilities.convertPoint(window, x, y, target.component)
    val carried = object : Transferable {
        override fun getTransferDataFlavors() = arrayOf(DataFlavor.javaFileListFlavor)
        override fun isDataFlavorSupported(flavor: DataFlavor) = flavor == DataFlavor.javaFileListFlavor
        override fun getTransferData(flavor: DataFlavor): Any = listOf(file)
    }
    val copy = DnDConstants.ACTION_COPY
    fun over() = object : DropTargetDragEvent(target.dropTargetContext, at, copy, copy) {
        override fun getTransferable() = carried
        override fun getCurrentDataFlavors() = carried.transferDataFlavors
        override fun getCurrentDataFlavorsAsList() = carried.transferDataFlavors.toList()
        override fun isDataFlavorSupported(flavor: DataFlavor) = carried.isDataFlavorSupported(flavor)
        override fun acceptDrag(action: Int) = Unit
        override fun rejectDrag() = Unit
    }
    target.dragEnter(over())
    target.dragOver(over())
    target.drop(object : DropTargetDropEvent(target.dropTargetContext, at, copy, copy) {
        override fun getTransferable() = carried
        override fun getCurrentDataFlavors() = carried.transferDataFlavors
        override fun getCurrentDataFlavorsAsList() = carried.transferDataFlavors.toList()
        override fun isDataFlavorSupported(flavor: DataFlavor) = carried.isDataFlavorSupported(flavor)
        override fun acceptDrop(action: Int) = Unit
        override fun rejectDrop() = Unit
        override fun dropComplete(success: Boolean) = Unit
    })
}

private fun press(window: Window, x: Int, y: Int, button: Int, mask: Int) {
    mouse(window, MouseEvent.MOUSE_MOVED, x, y)
    mouse(window, MouseEvent.MOUSE_PRESSED, x, y, button, mask)
    mouse(window, MouseEvent.MOUSE_RELEASED, x, y, button)
}

private fun mouse(window: Window, kind: Int, x: Int, y: Int, button: Int = MouseEvent.NOBUTTON, mask: Int = 0) {
    val target = canvas(window)
    val at = javax.swing.SwingUtilities.convertPoint(window, x, y, target)
    target.dispatchEvent(MouseEvent(target, kind, System.currentTimeMillis(), mask, at.x, at.y, if (button == MouseEvent.NOBUTTON) 0 else 1, false, button))
}

/** The component Compose draws on: the one that hears both the mouse and the keys, as the menu bar hears only the mouse. */
private fun canvas(window: Window): Component = all(window).last { it.keyListeners.isNotEmpty() && it.mouseListeners.isNotEmpty() }

/** [c] and everything in it. */
private fun all(c: Component): List<Component> = listOf(c) + ((c as? java.awt.Container)?.components?.flatMap(::all) ?: emptyList())

/** What each text field holds, with the selected part in brackets. */
@OptIn(ComposeToolingApi::class)
private fun fields(window: ComposeWindow): List<String> {
    fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)
    return window.semanticsOwners.flatMap { all(it.rootSemanticsNode) }.mapNotNull { node ->
        val text = node.config.getOrNull(SemanticsProperties.EditableText)?.text ?: return@mapNotNull null
        val selection = node.config.getOrNull(SemanticsProperties.TextSelectionRange) ?: TextRange.Zero
        text.substring(0, selection.min) + "[" + text.substring(selection.min, selection.max) + "]" + text.substring(selection.max)
    }
}
