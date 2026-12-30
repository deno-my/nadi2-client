package com.nadi2.client.ui.pages

import androidx.compose.ui.geometry.Rect
import com.nadi2.client.ui.computers.screenBootScript
import com.nadi2.client.ui.files.MacPasteboard
import com.nadi2.client.ui.files.MacSharePicker
import com.nadi2.client.ui.files.NSRect
import com.sun.jna.Callback
import com.sun.jna.Function
import com.sun.jna.Memory
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.CompletableFuture
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.rules.TestRule

/**
 * Paste on a live screen, in the Mac's own WebKit and a window that is never shown. The page stands
 * in for the server's: it takes a paste only on its canvas. A clipboard of the test's own is in
 * place of the person's. Does nothing on other systems.
 */
class ScreenPasteTest {
    @get:Rule
    val ownProcess: TestRule = OwnProcess()

    private val said = LinkedBlockingQueue<String>()

    @Volatile
    private var control = true

    private fun shows(test: Shown.() -> Unit) {
        if (!MacWebView.available) return
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { call ->
            call.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            val page = PAGE.encodeToByteArray()
            call.sendResponseHeaders(200, page.size.toLong())
            call.responseBody.use { it.write(page) }
        }
        server.start()
        val web = MacWebView(screen = MacWebView.Screen({ true }, screenBootScript(ownKeys = false), controlled = { control }, onMessage = { said += it }, onFailed = { said += "failed" }), holder = { content })
        try {
            OwnClipboard().use { clipboard ->
                val window = main {
                    send(send(cls("NSWindow"), "alloc"), "initWithContentRect:styleMask:backing:defer:", NSRect.ByValue(0.0, 0.0, 400.0, 300.0), 0L, BUFFERED, 0)
                        .also { content = send(it, "contentView") }
                }
                assertTrue(main { Pointer.nativeValue(send(window, "windowNumber")) } > 0, "this process gets no real window")
                web.place(Rect(0f, 0f, 400f, 300f))
                web.open("http://127.0.0.1:${server.address.port}/")
                assertEquals("ready", said.poll(20, TimeUnit.SECONDS))
                val view = main { send(send(content, "subviews"), "lastObject").also { send(window, "makeFirstResponder:", it) } }
                Shown(clipboard, window, view).test()
                web.close()
                main { send(window, "release") }
            }
        } finally {
            server.stop(0)
        }
    }

    private var content: Pointer? = null

    private inner class Shown(val clipboard: OwnClipboard, val window: Pointer?, val view: Pointer?) {
        /** Presses a key as macOS hands it to the app. */
        fun press(letter: String = "v", modifiers: Long = COMMAND, repeat: Boolean = false, code: Int = 9) = main {
            val event = send(
                cls("NSEvent"), "keyEventWithType:location:modifierFlags:timestamp:windowNumber:context:characters:charactersIgnoringModifiers:isARepeat:keyCode:",
                KEY_DOWN, 0.0, 0.0, modifiers, 0.0, Pointer.nativeValue(send(window, "windowNumber")), null, string(letter), string(letter),
                // Past the eighth argument they are packed: a BOOL, and the key code two bytes on.
                (if (repeat) 1 else 0) or (code shl 16),
            )
            send(send(cls("NSApplication"), "sharedApplication"), "sendEvent:", event)
        }

        fun choose(action: String) = main { send(view, action, null) }

        /** Never shows what came instead, in case it is the person's. */
        fun assertPasted(text: String) = assertTrue(assertNotNull(said.poll(10, TimeUnit.SECONDS), "nothing was pasted") == "pasted $text", "something else was pasted")

        fun assertNothingPasted() = assertNull(said.poll(700, TimeUnit.MILLISECONDS)?.let { "something" })
    }

    @Test
    fun commandVPastesOncePerPress() = shows {
        clipboard.holds("hello")
        press()
        assertPasted("hello")
        press(repeat = true)
        assertNothingPasted()
        press()
        assertPasted("hello")
        assertNothingPasted()
    }

    @Test
    fun theTextArrivesAsItIs() = shows {
        for (text in listOf("'\"`\\ \${1} </script>\n\ttwo\n", "a\u2028b\u2029c", "😀 👩‍👩‍👧 Selamat pagi, 你好", "0123456789".repeat(30_000))) {
            clipboard.holds(text)
            press()
            assertPasted(text)
        }
    }

    @Test
    fun theMenusPasteWorksToo() = shows {
        clipboard.holds("menu")
        choose("paste:")
        assertPasted("menu")
    }

    @Test
    fun withoutControlNothingIsPasted() = shows {
        clipboard.holds("secret")
        control = false
        press()
        choose("paste:")
        choose("pasteAsPlainText:")
        assertNothingPasted()
        control = true
        press()
        assertPasted("secret")
    }

    @Test
    fun anEmptyClipboardAndAPictureDoNothing() = shows {
        press()
        clipboard.holds(MacPasteboard.PNG, byteArrayOf(1, 2, 3))
        press()
        assertNothingPasted()
    }

    @Test
    fun commandCReachesThePageOnlyWithControl() = shows {
        press("c", code = 8)
        assertEquals("asked to copy", said.poll(10, TimeUnit.SECONDS))
        control = false
        press("c", code = 8)
        assertNothingPasted()
    }

    @Test
    fun otherKeysDoNotPaste() = shows {
        clipboard.holds("hello")
        press("b", code = 11)
        press(modifiers = COMMAND or SHIFT)
        assertNothingPasted()
    }

    /** Stands in for the Mac's clipboard in this process, which WebKit asks for it by name. */
    private class OwnClipboard : AutoCloseable {
        private val name = "nadi2-test-${System.nanoTime()}"
        private val general = main { text(send(send(cls("NSPasteboard"), "generalPasteboard"), "name")) }
        private val method = objc("class_getClassMethod", cls("NSPasteboard"), selector("pasteboardWithName:"))
        private val real = objc("method_getImplementation", method)!!
        private val named = object : Named {
            override fun invoke(self: Pointer?, selector: Pointer?, asked: Pointer?): Pointer? =
                Function.getFunction(real).invokePointer(arrayOf(self, selector, if (text(asked) == general) string(name) else asked))
        }

        init {
            objc("method_setImplementation", method, named)
        }

        fun holds(text: String) = holds("public.utf8-plain-text", text.encodeToByteArray())

        fun holds(type: String, bytes: ByteArray) = assertTrue(main { MacPasteboard.write(mapOf(type to bytes), name) })

        override fun close() {
            objc("method_setImplementation", method, real)
            main { send(send(cls("NSPasteboard"), "pasteboardWithName:", string(name)), "releaseGlobally") }
        }
    }

    private interface Named : Callback {
        fun invoke(self: Pointer?, selector: Pointer?, asked: Pointer?): Pointer?
    }

    private companion object {
        const val PAGE = """<!DOCTYPE html><body><canvas id="screen" tabindex="-1"></canvas><script>
            const say = (what) => window.ReactNativeWebView.postMessage(what);
            addEventListener("paste", (e) => { if (e.target instanceof HTMLCanvasElement && e.clipboardData.getData("text/plain")) say("pasted " + e.clipboardData.getData("text/plain")); }, true);
            addEventListener("keydown", (e) => { if (e.metaKey && e.code === "KeyC") say("asked to copy"); }, true);
            document.getElementById("screen").focus();
            say("ready");
        </script></body>"""
        const val KEY_DOWN = 10L
        const val BUFFERED = 2L
        const val SHIFT = 1L shl 17
        const val COMMAND = 1L shl 20

        fun <T> main(work: () -> T): T {
            val answer = CompletableFuture<T>()
            MacSharePicker.runOnMain { runCatching(work).onSuccess { answer.complete(it) }.onFailure { answer.completeExceptionally(it) } }
            return answer.get(20, TimeUnit.SECONDS)
        }

        fun objc(name: String, vararg arguments: Any?): Pointer? = NativeLibrary.getInstance("objc").getFunction(name).invokePointer(arrayOf(*arguments))

        fun selector(name: String) = objc("sel_registerName", name)

        fun cls(name: String) = objc("objc_getClass", name)

        fun send(receiver: Pointer?, selector: String, vararg arguments: Any?) = objc("objc_msgSend", receiver, selector(selector), *arguments)

        fun text(string: Pointer?): String? = send(string, "UTF8String")?.getString(0, "UTF-8")

        fun string(value: String): Pointer? = value.encodeToByteArray().let { send(cls("NSString"), "stringWithUTF8String:", Memory(it.size + 1L).apply { write(0, it, 0, it.size); setByte(it.size.toLong(), 0) }) }
    }
}
