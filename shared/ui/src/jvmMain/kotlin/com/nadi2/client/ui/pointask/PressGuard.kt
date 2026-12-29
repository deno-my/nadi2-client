package com.nadi2.client.ui.pointask

import com.nadi2.client.ui.files.MacSharePicker
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.awt.EventQueue
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import java.util.concurrent.CompletableFuture

/**
 * Whether a press is the person's, by the process that macOS notes as its [maker]: 0 for the mouse or keyboard itself,
 * or Apple's Screen Sharing, for someone who uses this Mac from another. One that does not say, or that cannot be
 * checked, is not.
 */
internal fun isPersons(maker: Long?, isScreenSharing: (processId: Long) -> Boolean): Boolean =
    maker == 0L || (maker != null && runCatching { isScreenSharing(maker) }.getOrDefault(false))

/** [isPersons] on this Mac. */
fun isPersonsPress(maker: Long): Boolean = isPersons(maker, MacPressGuard.screenSharing::isRunningAs)

/** Tells the person's own mouse and keyboard from presses that other programs make. */
internal interface PressGuard {
    /** While it is [on], the mouse buttons and keys that a program presses never reach this app. */
    fun guard(on: Boolean)

    /** Whether what runs now on the drawing thread comes from the person's own press. False while nothing is guarded. */
    fun isPerson(): Boolean
}

/**
 * macOS notes in each event which program made it, and nothing for one of the mouse or keyboard itself. An event
 * with a maker is dropped before Java sees it, unless [screenSharing] made it. Other remote apps stay out.
 *
 * A press by way of Accessibility, as programs for that use and VoiceOver too, makes no event at all: Java runs it
 * like any other work of its own. So [isPerson] wants an event of the mouse or a key that is being handled now, right
 * after a real one was let through.
 *
 * It does not tell a program that is allowed to use Accessibility and changes the note of who made its event, if macOS
 * delivers it so, or that turns into Screen Sharing's own program before its event arrives, nor a made-up keyboard that
 * is a device to macOS.
 */
internal object MacPressGuard : PressGuard {
    @Volatile
    private var watches = false

    /** When the last press of the person was let through. */
    @Volatile
    private var let: Long? = null

    /** What presses the mouse and the keys for someone who uses this Mac through Apple's Screen Sharing. */
    internal val screenSharing = AppleProgram("com.apple.screensharing.agent")

    private val monitor = EventMonitor(EventMonitor.PRESSES, ::onPress)

    override fun guard(on: Boolean) {
        let = null
        // The first look loads what it needs, which should not wait for the first press.
        if (on) CompletableFuture.runAsync { screenSharing.isRunningAs(ProcessHandle.current().pid()) }
        MacSharePicker.runOnMain {
            monitor.watch(on)
            watches = monitor.watches
        }
        // Counts at once, also when AppKit is busy.
        if (!on) watches = false
    }

    override fun isPerson(): Boolean {
        val event = EventQueue.getCurrentEvent()
        val since = let ?: return false
        return watches && (event is MouseEvent || event is KeyEvent) && System.nanoTime() - since < RECENT_NANOS
    }

    /** Whether the person pressed anything since it was turned on. */
    internal val hasHeard: Boolean get() = let != null

    /** The event, or null for one that is not the person's. */
    internal fun onPress(event: Pointer?): Pointer? {
        val made = runCatching { send(event, "CGEvent")?.let { graphics.CGEventGetIntegerValueField(it, SOURCE_PROCESS) } }.getOrNull()
        if (!isPersons(made, screenSharing::isRunningAs)) return null
        let = System.nanoTime()
        return event
    }

    private val graphics by lazy { Native.load("CoreGraphics", Graphics::class.java) }

    @Suppress("FunctionName")
    private interface Graphics : Library {
        fun CGEventGetIntegerValueField(event: Pointer, field: Int): Long
    }

    /** `kCGEventSourceUnixProcessID`. */
    private const val SOURCE_PROCESS = 41
    private const val RECENT_NANOS = 2_000_000_000L
}
