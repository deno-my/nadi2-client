package com.nadi2.client.ui.pages

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.WebElementView
import kotlinx.browser.document
import org.w3c.dom.HTMLIFrameElement

actual val pageWebAvailable: Boolean = true

/** A frame with an origin of its own, so the page cannot reach the app around it, nor the app print it. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
actual fun PageWeb(html: String, modifier: Modifier, locked: Boolean, onPaper: (PagePaper?) -> Unit) {
    WebElementView(
        factory = {
            (document.createElement("iframe") as HTMLIFrameElement).apply {
                setAttribute("sandbox", if (locked) "allow-scripts" else "allow-scripts allow-popups allow-popups-to-escape-sandbox")
                style.border = "0"
            }
        },
        modifier = modifier,
        update = { if (it.getAttribute("srcdoc") != html) it.setAttribute("srcdoc", html) },
    )
}
