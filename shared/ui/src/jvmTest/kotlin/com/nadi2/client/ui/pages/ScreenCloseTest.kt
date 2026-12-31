package com.nadi2.client.ui.pages

import androidx.compose.ui.geometry.Rect
import com.nadi2.client.ui.computers.screenBootScript
import com.nadi2.client.ui.pages.TestMac.assumeWebKit
import com.nadi2.client.ui.pages.TestMac.hiddenWindow
import com.nadi2.client.ui.pages.TestMac.main
import com.nadi2.client.ui.pages.TestMac.objc
import com.nadi2.client.ui.pages.TestMac.send
import com.sun.jna.Memory
import com.sun.jna.Pointer
import java.io.DataInputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import kotlin.random.Random
import kotlin.system.exitProcess
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.rules.TestRule

/**
 * Closing a live screen, in the Mac's own WebKit and a window that is never shown. The page and its
 * connection end at once, while the view itself goes later. Skipped on other systems.
 */
class ScreenCloseTest {
    @get:Rule
    val ownProcess: TestRule = OwnProcess()

    private fun hidden(test: Hidden.() -> Unit) {
        assumeWebKit()
        Hidden().use(test)
    }

    @Test
    fun aClosedScreenLeavesTheWindowAtOnceAndGoesLater() = hidden {
        val web = open(heldMs = 2_000)
        val view = Weak(shown())
        val closed = System.nanoTime()
        web.close()
        assertEquals(0, views())
        assertTrue(view.lives(), "it was let go of at once")
        assertTrue(comes { !view.lives() }, "it was never let go of")
        val held = (System.nanoTime() - closed) / 1_000_000
        assertTrue(held >= 2_000, "it was let go of after $held ms")
    }

    @Test
    fun itsPageAndConnectionEndLongBeforeTheViewGoes() = hidden {
        val web = open(heldMs = LONG)
        assertEquals(1, server.connected.get())
        web.close()
        assertTrue(comes { server.connected.get() == 0 }, "the page is still connected")
        said.clear()
        val heard = server.heard.get()
        assertNull(said.poll(700, TimeUnit.MILLISECONDS), "the page still talks to the app")
        assertEquals(heard, server.heard.get(), "the page still talks to its server")
    }

    /** The page tries to leave all the time. That is refused while it is open, and has to be after. */
    @Test
    fun aPageCannotLeaveForAnotherAsItCloses() = hidden {
        val web = open(heldMs = LONG, script = "setInterval(() => { location.href = '/another' }, 1);")
        web.close()
        assertTrue(comes { server.connected.get() == 0 }, "the page is still connected")
        Thread.sleep(500)
        assertEquals(1, server.loads.get(), "another page came")
    }

    @Test
    fun closingTwiceLetsGoOnce() = hidden {
        val web = open(heldMs = 500)
        val view = shown()
        val weak = Weak(view)
        main { send(view, "retain") }
        web.close()
        web.close()
        assertTrue(comes { main { Pointer.nativeValue(send(view, "retainCount")) } == 1L }, "it was not let go of")
        Thread.sleep(1_000)
        assertTrue(weak.lives(), "it was let go of twice")
        main { send(view, "release") }
        assertTrue(comes { !weak.lives() }, "something else still holds it")
    }

    @Test
    fun aScreenOpensWhileTheLastOneIsStillHeld() = hidden {
        val first = open(heldMs = LONG)
        val old = Weak(shown())
        first.close()
        val second = open(heldMs = LONG)
        assertEquals(1, views())
        assertTrue(comes { server.connected.get() == 1 }, "the last page is still connected")
        assertTrue(old.lives())
        val heard = server.heard.get()
        assertTrue(comes { server.heard.get() > heard }, "the new page is not at work")
        second.close()
        assertTrue(comes { server.connected.get() == 0 })
    }

    @Test
    fun screensOpenAndCloseQuicklyManyTimes() = hidden {
        val random = Random(1)
        val all = List(30) { round ->
            // Some close before their page is there, some just as it comes, some when it is at work.
            val web = open(heldMs = 1_000, wait = round % 3 == 2)
            val view = Weak(shown())
            if (round % 3 == 1) Thread.sleep(random.nextLong(120))
            web.close()
            view
        }
        assertEquals(0, views())
        assertTrue(comes { all.none { it.lives() } }, "${all.count { it.lives() }} were never let go of")
        assertTrue(comes { server.connected.get() == 0 }, "${server.connected.get()} are still connected")
    }

    @Test
    fun aPageOfTheAppsOwnGoesAtOnce() = hidden {
        val web = MacWebView(locked = true, holder = { content }, screenHeldMs = LONG)
        web.place(Rect(0f, 0f, 400f, 300f))
        web.load("<!DOCTYPE html><p>A page</p>")
        val view = Weak(shown())
        web.close()
        assertTrue(comes { !view.lives() }, "it is held")
    }

    /** In a process of its own, as this one is to go on. */
    @Test
    fun theAppQuitsWhileAClosedScreenIsHeld() {
        assumeWebKit()
        hiddenWindow().let { window -> main { send(window, "release") } }
        val java = File(System.getProperty("java.home"), "bin/java").path
        val process = ProcessBuilder(java, "-Djava.awt.headless=true", "-cp", System.getProperty("java.class.path"), QuitsWhileHeld::class.java.name).redirectErrorStream(true).start()
        val said = process.inputStream.bufferedReader().readText()
        assertTrue(process.waitFor(20, TimeUnit.SECONDS), "it did not quit")
        assertEquals(0, process.exitValue(), said)
        assertTrue(QUITS in said, said)
    }

    internal object QuitsWhileHeld {
        @JvmStatic
        fun main(arguments: Array<String>) {
            val hidden = Hidden()
            val web = hidden.open(heldMs = LONG)
            val view = Weak(hidden.shown())
            web.close()
            check(hidden.views() == 0 && view.lives())
            println(QUITS)
            exitProcess(0)
        }
    }

    private class Hidden : AutoCloseable {
        val said = LinkedBlockingQueue<String>()
        val server = ScreenServer()
        private val window = hiddenWindow()
        val content: Pointer? = main { send(window, "contentView") }

        /** Opens the server's page as a live screen, and with [wait] waits until it is connected. */
        fun open(heldMs: Long, wait: Boolean = true, script: String = ""): MacWebView {
            server.script = script
            val screen = MacWebView.Screen({ "another" !in it }, screenBootScript(ownKeys = false), controlled = { true }, onMessage = { said += it }, onFailed = { said += "failed" })
            val web = MacWebView(screen = screen, holder = { content }, screenHeldMs = heldMs)
            web.place(Rect(0f, 0f, 400f, 300f))
            web.open("http://127.0.0.1:${server.port}/")
            if (wait) while (assertNotNull(said.poll(20, TimeUnit.SECONDS), "the page never connected") != "connected") Unit
            return web
        }

        fun shown(): Pointer = assertNotNull(main { send(send(content, "subviews"), "lastObject") })

        fun views(): Int = main { Pointer.nativeValue(send(send(content, "subviews"), "count")).toInt() }

        override fun close() {
            server.close()
            main { send(window, "release") }
        }
    }

    /** Knows whether an object is still there, without holding it. */
    private class Weak(view: Pointer) {
        private val slot = Memory(8).apply { clear() }

        init {
            main { objc("objc_initWeak", slot, view) }
        }

        fun lives(): Boolean = main { objc("objc_loadWeakRetained", slot)?.also { send(it, "release") } != null }
    }

    /** Stands in for the server of a live screen: a page that keeps talking over a WebSocket. */
    private class ScreenServer : AutoCloseable {
        private val listening = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        val port: Int = listening.localPort
        val loads = AtomicInteger()
        val connected = AtomicInteger()

        /** How many times the pages spoke. */
        val heard = AtomicLong()

        @Volatile
        var script = ""

        init {
            thread(isDaemon = true) {
                while (true) {
                    val socket = runCatching { listening.accept() }.getOrNull() ?: break
                    thread(isDaemon = true) { runCatching { socket.use(::serve) } }
                }
            }
        }

        private fun serve(socket: Socket) {
            val input = DataInputStream(socket.getInputStream().buffered())
            val head = buildList {
                while (true) {
                    @Suppress("DEPRECATION") val line = input.readLine() ?: return
                    if (line.isEmpty()) break
                    add(line)
                }
            }
            val key = head.firstOrNull { it.startsWith("Sec-WebSocket-Key:", ignoreCase = true) }?.substringAfter(':')?.trim()
            if (key != null) return talk(socket, input, key)
            loads.incrementAndGet()
            val page = """<!DOCTYPE html><canvas></canvas><script>$script
                const socket = new WebSocket("ws://" + location.host + "/socket");
                socket.onopen = () => { setInterval(() => socket.send("here"), 50); window.ReactNativeWebView.postMessage("connected") };
            </script>""".encodeToByteArray()
            socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${page.size}\r\nConnection: close\r\n\r\n".encodeToByteArray() + page)
        }

        private fun talk(socket: Socket, input: DataInputStream, key: String) {
            val accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest("${key}258EAFA5-E914-47DA-95CA-C5AB0DC85B11".encodeToByteArray()))
            socket.getOutputStream().write("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: $accept\r\n\r\n".encodeToByteArray())
            connected.incrementAndGet()
            try {
                while (true) {
                    val kind = input.readUnsignedByte() and 0xf
                    // Short messages from a browser: a length, four bytes of mask, and the text.
                    input.skipNBytes(4L + (input.readUnsignedByte() and 0x7f))
                    if (kind == CLOSE) break
                    heard.incrementAndGet()
                }
            } finally {
                connected.decrementAndGet()
            }
        }

        override fun close() = listening.close()
    }

    private companion object {
        /** Longer than any test here, so that what ends does not end because the view went. */
        const val LONG = 120_000L
        const val QUITS = "quits while it is held"

        /** The WebSocket message that ends the connection. */
        const val CLOSE = 8

        fun comes(what: () -> Boolean): Boolean {
            val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (!what()) {
                if (System.nanoTime() > end) return false
                Thread.sleep(20)
            }
            return true
        }
    }
}
