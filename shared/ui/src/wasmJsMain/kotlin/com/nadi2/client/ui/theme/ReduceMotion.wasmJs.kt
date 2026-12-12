@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.nadi2.client.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** The browser's `prefers-reduced-motion`. */
@Composable
actual fun systemReducesMotion(): Boolean {
    val query = remember { reducedMotionQuery() }
    var reduced by remember { mutableStateOf(matches(query)) }
    DisposableEffect(query) {
        val stop = onChange(query) { reduced = matches(query) }
        onDispose { run(stop) }
    }
    return reduced
}

private fun reducedMotionQuery(): JsAny = js("window.matchMedia('(prefers-reduced-motion: reduce)')")

private fun matches(query: JsAny): Boolean = js("query.matches")

/** Returns a function that stops listening. */
private fun onChange(query: JsAny, changed: () -> Unit): JsAny =
    js("{ const listener = () => changed(); query.addEventListener('change', listener); return () => query.removeEventListener('change', listener); }")

private fun run(stop: JsAny): Unit = js("stop()")
