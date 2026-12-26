package com.nadi2.client.ui.pages

import androidx.compose.ui.geometry.Rect
import com.nadi2.client.data.pages.HeardFromPage
import com.nadi2.client.data.pages.PageMessage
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
