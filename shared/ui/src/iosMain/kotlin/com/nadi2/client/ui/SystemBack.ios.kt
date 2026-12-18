package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.PredictiveBackHandler

@Composable
actual fun SystemBack(enabled: Boolean, onBack: () -> Unit) = Unit

@OptIn(ExperimentalComposeUiApi::class)
@Composable
actual fun SheetBackSwipe(enabled: Boolean, onMove: (Float) -> Unit, onEnd: (Boolean) -> Unit) = PredictiveBackHandler(enabled) { events ->
    var done = false
    try {
        events.collect { onMove(it.progress) }
        done = true
    } finally {
        onEnd(done)
    }
}
