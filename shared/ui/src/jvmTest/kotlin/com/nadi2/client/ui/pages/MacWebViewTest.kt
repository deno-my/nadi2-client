package com.nadi2.client.ui.pages

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import com.nadi2.client.data.appcards.AppCardDomains
import com.nadi2.client.data.appcards.HeardFromCard
import com.nadi2.client.data.pages.HeardFromPage
import com.nadi2.client.data.pages.PageMessage
import com.nadi2.client.ui.appcards.AppCardGround
import com.nadi2.client.ui.appcards.AppCardShell
import com.sun.jna.Function
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

/** The Mac app's own page view, in a native view that no window shows. Does nothing on other systems. */
class MacWebViewTest {
    private val heard = LinkedBlockingQueue<HeardFromPage>()
    private val loaded = LinkedBlockingQueue<Unit>()
    private val raw = LinkedBlockingQueue<String>()

    private fun shows(script: String, test: (PageBridge, PageBridge.Showing) -> Unit) {
        if (!MacWebView.available) return
        val web = MacWebView(locked = true, talks = true, holder = ::emptyView)
        val bridge = PageBridge.open { heard += it }
        val showing = bridge.showing { web.run(it.script) }
        web.onHeard = { raw += it; showing.hear(it) }
        web.onLoaded = { loaded += Unit; showing.loaded() }
        val document = """<!DOCTYPE html><html><head></head><body><h2>Saturday</h2><script>$script</script></body></html>"""
        try {
            web.place(Rect(0f, 0f, 600f, 500f))
            web.load(bridge.wrap(document, PageOffers(reply = true))!!)
            assertNotNull(loaded.poll(20, TimeUnit.SECONDS), "WebKit never said the page was there")
            test(bridge, showing)
        } finally {
            showing.gone()
            web.close()
        }
    }

    @Test
    fun theAppAndItsPageHearEachOther() = shows("") { bridge, _ ->
        bridge.askSections()
        val sections = assertIs<PageMessage.Sections>(assertNotNull(heard.poll(10, TimeUnit.SECONDS)).message)
        assertEquals(listOf("Saturday"), sections.sections.map { it.name })
    }

    @Test
    fun whatTheFrameSaysIsHeard() = shows("parent.postMessage({ type: 'nadi2-page:reply', text: 'here' }, '*')") { _, _ ->
        assertEquals("here", assertIs<PageMessage.Reply>(assertNotNull(heard.poll(10, TimeUnit.SECONDS)).message).text)
    }

    @Test
    fun aPageCannotCallTheAppPastTheFrameAroundIt() = shows("""webkit.messageHandlers.nadi2Page.postMessage('direct from the page')""") { bridge, _ ->
        bridge.askSections()
        assertNotNull(heard.poll(10, TimeUnit.SECONDS))
        assertEquals(emptyList(), raw.filter { "direct" in it })
    }

    /** What it would go to says so if it ever loads. The page may lose itself by trying, and then shows nothing. */
    @Test
    fun aPageCannotLeaveItsFrame() = shows(
        "location.href = 'https://example.com/'; location.href = 'data:text/html,' + encodeURIComponent('<script>parent.postMessage({ type: \\'nadi2-page:reply\\', text: \\'left\\' }, \\'*\\')<' + '/script>')",
    ) { _, _ -> assertNull(heard.poll(3, TimeUnit.SECONDS)) }

    @Test
    fun aClosedPageIsNoLongerHeard() = shows("") { bridge, showing ->
        showing.gone()
        bridge.askSections()
        assertNull(heard.poll(1, TimeUnit.SECONDS))
    }

    /** A connected app's card, in the view that lies in the chat's list. */
    @Test
    fun aCardInTheListAndTheAppHearEachOther() {
        if (!MacWebView.available) return
        val said = LinkedBlockingQueue<HeardFromCard>()
        val web = MacWebView(locked = true, talks = true, inList = true, holder = ::emptyView)
        val shell = AppCardShell(onHeard = { said += it }, onEnded = {}, onGoing = {})
        val showing = shell.showing { web.run(it.script) }
        web.onHeard = { showing.hear(it) }
        val card = """<script>addEventListener("message", (e) => parent.postMessage({ jsonrpc: "2.0", method: "heard " + e.data.method }, "*")); parent.postMessage({ jsonrpc: "2.0", method: "here" }, "*")</script>"""
        try {
            // Half of it is under the message box.
            web.place(Rect(0f, 0f, 500f, 200f), seen = Rect(0f, 0f, 500f, 100f))
            web.load(shell.document(card, AppCardDomains.of(null, emptyList()), "Card", AppCardGround(Color.White, Color.Gray, dark = false)))
            fun next() = assertNotNull(said.poll(20, TimeUnit.SECONDS), "the card was not heard").message["method"]?.jsonPrimitive?.content
            assertEquals("here", next())
            shell.tell(JsonObject(mapOf("method" to JsonPrimitive("hello"))))
            assertEquals("heard hello", next())
            // Scrolled away, it keeps running.
            web.place(Rect(0f, -300f, 500f, -100f), seen = Rect(0f, 0f, 500f, 0f))
            shell.tell(JsonObject(mapOf("method" to JsonPrimitive("again"))))
            assertEquals("heard again", next())
        } finally {
            showing.gone()
            web.close()
        }
    }

    /** An `NSView` in no window. */
    private fun emptyView(): Pointer? {
        NativeLibrary.getInstance("AppKit")
        val objc = NativeLibrary.getInstance("objc")
        val send: Function = objc.getFunction("objc_msgSend")
        fun selector(name: String) = objc.getFunction("sel_registerName").invokePointer(arrayOf(name))
        val type = objc.getFunction("objc_getClass").invokePointer(arrayOf("NSView"))
        return send.invokePointer(arrayOf(send.invokePointer(arrayOf(type, selector("alloc"))), selector("init")))
    }
}
