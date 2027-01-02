package com.nadi2.client.desktop.memory

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.window.application
import com.nadi2.client.core.AppInfo
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.notify.AppNotifications
import com.nadi2.client.data.notify.SystemNotifier
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.desktop.MainWindow
import com.nadi2.client.desktop.TrayNotifier
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.desktop.menuBarIcon
import com.nadi2.client.ui.AppCommand
import com.nadi2.client.ui.AppCommands
import com.nadi2.client.ui.AppShell
import com.nadi2.client.ui.Nadi2App
import com.nadi2.client.ui.menu.AppMenuBar
import com.nadi2.client.ui.menu.MacMenuBarIcon
import com.nadi2.client.ui.video.videoPlayer
import com.sun.jna.Pointer
import java.awt.Component
import java.awt.EventQueue
import java.awt.Window
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import java.io.File
import java.net.URI
import kotlin.concurrent.thread
import kotlin.system.exitProcess
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Image
import org.jetbrains.skiko.SkiaLayer

/**
 * The real window of the app on [MemoryServer], worked by the lines on its standard input: `open ID`, `hide`,
 * `show`, `fullscreen`, `wheel N`, `click X Y`, `key CODE`, `play FILE MILLIS`, `size W H`, `shot FILE`, `windows`, `menus` and `quit`. MEM_BLANK=window opens the window with
 * nothing in it, and MEM_MENU=false leaves the menus out.
 */
fun main() {
    val server = System.getenv("MEM_SERVER") ?: "http://127.0.0.1:3299"
    val config = Nadi2Config.fromUserInput(server)
    check(URI(config.baseUrl).host == "127.0.0.1") { "Only a server on this computer" }
    val tokens = SessionTokenStore(InMemorySecureStore())
    val session = SessionManager(tokens, browser = { null }, defaultConfig = config)
    val blank = System.getenv("MEM_BLANK") != null
    runBlocking {
        tokens.saveToken(config, FakeNadi2Server.TOKEN)
        session.restore()
    }
    val preferences = InMemoryLocalPreferences()
    preferences.setBoolean("onboarding.done", true)
    val commands = AppCommands()
    val window = MainWindow(preferences, commands)
    val unread = MutableStateFlow(0)
    val tray = TrayNotifier { }
    val notifier = object : SystemNotifier by tray {
        override fun badge(unread0: Int) {
            unread.value = unread0
        }
    }
    val shell = AppShell()
    window.onQuit = { exitProcess(0) }
    window.listen()
    thread(isDaemon = true, name = "memory steps") {
        while (true) {
            val line = readlnOrNull() ?: exitProcess(0)
            runCatching { step(line.split(' ').filter { it.isNotEmpty() }, window, commands) }.onFailure { println("FAILED $line: $it") }
            println("OK $line")
        }
    }
    application {
        window.Content("${AppInfo.NAME} (memory run)") {
            if (!blank) Nadi2App(session, browserSignInAvailable = false, preferences = preferences, notifications = AppNotifications(window.active, notifier), commands = commands, shell = shell, menu = {
                if (System.getenv("MEM_MENU") != "false") {
                    AppMenuBar(commands, window, null)
                    val count by unread.collectAsState()
                    MacMenuBarIcon(remember { menuBarIcon() }, shell, count, commands, window)
                }
            })
        }
    }
}

private fun step(words: List<String>, window: MainWindow, commands: AppCommands) {
    fun frame() = Window.getWindows().first { it is androidx.compose.ui.awt.ComposeWindow }
    when (words.firstOrNull()) {
        "open" -> commands.send(AppCommand.OpenChat(words[1], null, "personal"))
        "hide" -> EventQueue.invokeAndWait { window.close() }
        "show" -> window.show()
        "size" -> EventQueue.invokeAndWait { frame().setSize(words[1].toInt(), words[2].toInt()) }
        "fullscreen" -> EventQueue.invokeAndWait { window.toggleFullScreen() }
        "menus" -> println(systemMenus())
        "windows" -> Window.getWindows().forEach { println("WINDOW ${it.javaClass.simpleName} ${it.bounds} showing=${it.isShowing}") }
        "shot" -> EventQueue.invokeAndWait {
            all(frame()).filterIsInstance<SkiaLayer>().first().screenshot()?.use { shown -> Image.makeFromBitmap(shown).use { File(words[1]).writeBytes(checkNotNull(it.encodeToData()).bytes) } }
        }
        "wheel" -> EventQueue.invokeAndWait {
            val target = canvas(frame())
            target.dispatchEvent(MouseWheelEvent(target, MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(), 0, target.width * 2 / 3, target.height / 2, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 1, words[1].toInt()))
        }
        "click" -> EventQueue.invokeAndWait {
            val target = canvas(frame())
            for (kind in listOf(MouseEvent.MOUSE_MOVED, MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED)) {
                val pressed = kind != MouseEvent.MOUSE_MOVED
                target.dispatchEvent(MouseEvent(target, kind, System.currentTimeMillis(), if (kind == MouseEvent.MOUSE_PRESSED) MouseEvent.BUTTON1_DOWN_MASK else 0, words[1].toInt(), words[2].toInt(), if (pressed) 1 else 0, false, if (pressed) MouseEvent.BUTTON1 else 0))
            }
        }
        "key" -> EventQueue.invokeAndWait {
            val target = canvas(frame())
            for (kind in listOf(KeyEvent.KEY_PRESSED, KeyEvent.KEY_RELEASED)) {
                val event = KeyEvent(target, kind, System.currentTimeMillis(), 0, words[1].toInt(), KeyEvent.CHAR_UNDEFINED)
                for (l in target.keyListeners) if (kind == KeyEvent.KEY_PRESSED) l.keyPressed(event) else l.keyReleased(event)
            }
        }
        // `play FILE MILLIS`: the app's own player without the viewer around it.
        "play" -> videoPlayer(words[1], "clip.mp4").run {
            setMuted(true)
            play()
            Thread.sleep(words[2].toLong() / 3)
            pause()
            seek(500)
            play()
            Thread.sleep(words[2].toLong() * 2 / 3)
            close()
        }
        "command" -> commands.send(
            when (words[1]) {
                "settings" -> AppCommand.Settings
                "back" -> AppCommand.Back
                else -> AppCommand.ChatDetails
            },
        )
        "quit" -> exitProcess(0)
    }
}

private fun canvas(window: Window): Component = all(window).last { it.keyListeners.isNotEmpty() && it.mouseListeners.isNotEmpty() }

private fun all(c: Component): List<Component> = listOf(c) + ((c as? java.awt.Container)?.components?.flatMap(::all) ?: emptyList())

/** The menus macOS has in its menu bar for the app, each with its lines and their keys. */
private fun systemMenus(): String {
    val send = com.sun.jna.NativeLibrary.getInstance("objc").getFunction("objc_msgSend")
    val library = com.sun.jna.NativeLibrary.getInstance("objc")
    fun sel(name: String) = library.getFunction("sel_registerName").invokePointer(arrayOf(name))
    fun ask(of: Pointer?, name: String, vararg with: Any): Pointer? = of?.let { send.invokePointer(arrayOf(it, sel(name), *with)) }
    fun count(of: Pointer?) = of?.let { send.invokeLong(arrayOf(it, sel("numberOfItems"))) } ?: 0
    fun text(of: Pointer?) = of?.let { ask(it, "UTF8String")?.getString(0, "UTF-8") }.orEmpty()
    val app = ask(library.getFunction("objc_getClass").invokePointer(arrayOf("NSApplication")), "sharedApplication")
    val bar = ask(app, "mainMenu")
    return (0 until count(bar)).joinToString("\n") { n ->
        val menu = ask(ask(bar, "itemAtIndex:", n), "submenu")
        "MENU " + text(ask(menu, "title")) + ": " + (0 until count(menu)).joinToString(" | ") { ask(menu, "itemAtIndex:", it).let { line -> text(ask(line, "title")) + " " + text(ask(line, "keyEquivalent")) } }
    }
}
