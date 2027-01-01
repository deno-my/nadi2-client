package com.nadi2.client.ui.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.WebElementView
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLIFrameElement
import org.w3c.dom.MessageEvent
import org.w3c.dom.events.Event

actual val pageWebAvailable: Boolean = true

/** A frame with an origin of its own, so the page cannot reach the app around it, nor the app print it. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
actual fun PageWeb(html: String, modifier: Modifier, locked: Boolean, bridge: WebTalk?, inChat: Boolean, onPaper: (PagePaper?) -> Unit) {
    val ears = remember(bridge) { bridge?.let(::PageEars) }
    DisposableEffect(ears) { onDispose { ears?.close() } }
    WebElementView(
        factory = {
            (document.createElement("iframe") as HTMLIFrameElement).apply {
                setAttribute("sandbox", if (inChat) "allow-scripts allow-forms" else if (locked || bridge != null) "allow-scripts" else "allow-scripts allow-popups allow-popups-to-escape-sandbox")
                style.border = "0"
                ears?.listen(this)
            }
        },
        modifier = modifier,
        update = { if (it.getAttribute("srcdoc") != html) it.setAttribute("srcdoc", html) },
    )
}

/** Hears what the page's frame says to the app's window, and only that frame. */
private class PageEars(private val bridge: WebTalk) {
    private var frame: HTMLIFrameElement? = null
    private var showing: WebTalk.Showing? = null
    private val onMessage: (Event) -> Unit = { event ->
        val message = event as MessageEvent
        if (frame != null && sameWindow(message, frame!!)) messageText(message)?.let { showing?.hear(it) }
    }

    fun listen(frame: HTMLIFrameElement) {
        this.frame = frame
        showing = bridge.showing { saying -> tell(frame, saying.envelope) }
        frame.addEventListener("load", { showing?.loaded() })
        window.addEventListener("message", onMessage)
    }

    fun close() {
        window.removeEventListener("message", onMessage)
        showing?.gone()
        frame = null
    }
}

private fun sameWindow(message: MessageEvent, frame: HTMLIFrameElement): Boolean = js("message.source === frame.contentWindow")

private fun messageText(message: MessageEvent): String? = js("typeof message.data === 'string' ? message.data : null")

private fun tell(frame: HTMLIFrameElement, envelope: String): Unit = js("{ if (frame.contentWindow) frame.contentWindow.postMessage(JSON.parse(envelope), '*'); }")
