@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.nadi2.client.data.notify

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext

/** On a made-up window and document that send real events. */
class PageInFrontTest {
    private val window = target()
    private val document = target()

    private fun page(visible: Boolean = true, focused: Boolean = true): PageInFront {
        set(document, visible, focused)
        return PageInFront(window, document)
    }

    private fun PageInFront.after(visible: Boolean, focused: Boolean, on: JsAny? = null, event: String = ""): Boolean {
        set(document, visible, focused)
        if (on != null) send(on, event)
        return active.value
    }

    /** The page's own timer runs on the real clock. */
    private suspend fun aLookLater() = withContext(Dispatchers.Default) { delay(1_300.milliseconds) }

    @Test
    fun itStartsAsThePageIs() {
        for (visible in listOf(true, false)) for (focused in listOf(true, false)) {
            val page = page(visible, focused)
            assertEquals(visible && focused, page.active.value)
            page.stop()
        }
    }

    @Test
    fun itFollowsTheWindowAndTheTab() {
        val page = page()
        assertEquals(false, page.after(visible = true, focused = false, window, "blur"))
        assertEquals(true, page.after(visible = true, focused = true, window, "focus"))
        assertEquals(false, page.after(visible = false, focused = true, document, "visibilitychange"))
        assertEquals(true, page.after(visible = true, focused = true, document, "visibilitychange"))
        page.stop()
    }

    @Test
    fun withTheFocusInAFrameItNoticesThePersonLeaving() = runTest {
        val page = page()
        assertEquals(true, page.after(visible = true, focused = true, window, "blur"), "the frame is in the page")
        // Nothing tells the window of these.
        page.after(visible = true, focused = false)
        aLookLater()
        assertEquals(false, page.active.value)
        page.after(visible = true, focused = true)
        aLookLater()
        assertEquals(true, page.active.value)
        page.stop()
    }

    @Test
    fun onceStoppedItHearsNothing() = runTest {
        val page = page()
        page.after(visible = true, focused = true, window, "blur")
        page.stop()
        assertEquals(true, page.after(visible = false, focused = false, window, "blur"))
        assertEquals(true, page.after(visible = false, focused = false, window, "focus"))
        assertEquals(true, page.after(visible = false, focused = false, document, "visibilitychange"))
        aLookLater()
        assertEquals(true, page.active.value)
    }
}

private fun target(): JsAny = js("new EventTarget()")

private fun set(document: JsAny, visible: Boolean, focused: Boolean): Unit =
    js("{ document.visibilityState = visible ? 'visible' : 'hidden'; document.hasFocus = () => focused; }")

private fun send(target: JsAny, event: String): Unit = js("target.dispatchEvent(new Event(event))")
