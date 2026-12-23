package com.nadi2.client.desktop.demo

import com.nadi2.client.data.notify.ChatAlert
import com.nadi2.client.data.notify.SystemNotifier
import com.nadi2.client.desktop.fake.FakeBots
import java.awt.Component
import java.awt.EventQueue
import java.awt.Window
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import java.io.File
import kotlin.concurrent.thread

/**
 * Works the demo's window from a file, for screenshots of the real app without taking the mouse:
 * each line added to [file] is one step, with points from the window's top left corner. `click x
 * y`, `menu x y` (right click), `move x y`, `wheel x y n` (down by n notches), `key CODE [meta]` with a [KeyEvent] code, `type words`, `size w h`, and
 * `alert`, a bot's news as a notification.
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
        "wheel" -> {
            val target = canvas(window)
            val at = javax.swing.SwingUtilities.convertPoint(window, numbers[0], numbers[1], target)
            target.dispatchEvent(MouseWheelEvent(target, MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(), 0, at.x, at.y, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 1, numbers[2]))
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

/** The component Compose draws on, which hears the window's mouse and keys. */
private fun canvas(window: Window): Component {
    fun all(c: Component): List<Component> = listOf(c) + ((c as? java.awt.Container)?.components?.flatMap(::all) ?: emptyList())
    return all(window).last { it.mouseListeners.isNotEmpty() || it.mouseMotionListeners.isNotEmpty() }
}
