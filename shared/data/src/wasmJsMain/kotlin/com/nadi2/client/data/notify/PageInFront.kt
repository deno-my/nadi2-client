@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.nadi2.client.data.notify

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether the person has the web app in front of them: its tab is visible and its window has the focus. Until [stop]. */
class PageInFront internal constructor(window: JsAny, document: JsAny) {
    constructor() : this(browserWindow(), browserDocument())

    private val mutableActive = MutableStateFlow(inFront(document))
    val active: StateFlow<Boolean> = mutableActive.asStateFlow()

    private val stopping = follow(window, document) { mutableActive.value = inFront(document) }

    fun stop() = run(stopping)
}

private fun browserWindow(): JsAny = js("window")

private fun browserDocument(): JsAny = js("document")

private fun inFront(document: JsAny): Boolean = js("document.visibilityState === 'visible' && document.hasFocus()")

/**
 * Calls [look] when the page may have come in front or left it, and returns a function that ends that.
 * With the focus in a frame, such as an open page of a bot's, the window is not told when the person
 * leaves or comes back. So from its blur to its next focus it is looked at every second.
 */
private fun follow(window: JsAny, document: JsAny, look: () -> Unit): JsAny = js(
    """{
        let timer = null;
        const rest = () => { clearInterval(timer); timer = null; };
        const watch = () => { if (timer === null) timer = setInterval(() => look(), 1000); };
        const focus = () => { rest(); look(); };
        const blur = () => { watch(); look(); };
        const visibility = () => look();
        window.addEventListener('focus', focus);
        window.addEventListener('blur', blur);
        document.addEventListener('visibilitychange', visibility);
        if (!document.hasFocus()) watch();
        return () => {
            rest();
            window.removeEventListener('focus', focus);
            window.removeEventListener('blur', blur);
            document.removeEventListener('visibilitychange', visibility);
        };
    }""",
)

private fun run(stop: JsAny): Unit = js("stop()")
