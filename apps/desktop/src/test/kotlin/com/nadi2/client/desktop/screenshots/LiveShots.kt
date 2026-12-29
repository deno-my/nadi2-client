package com.nadi2.client.desktop.screenshots

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.live.LiveLook
import com.nadi2.client.data.live.LiveRefusal
import com.nadi2.client.data.live.LiveTarget
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.ui.pointask.LiveAsking
import com.nadi2.client.ui.pointask.LiveLayer
import com.nadi2.client.ui.pointask.LiveNotStarted
import com.nadi2.client.ui.pointask.LiveView

private val WINDOW = LiveTarget(11, 1, 5, "Numbers", "Shop costs, December", ScreenBox(110, 64, 1060, 676))
private val LARGE = 1280 to 800
private val SMALL = 1024 to 640

/** Choosing a window for Live Assist and the permission for it, over a made-up desktop. */
internal fun liveShots(shot: (screen: String, malay: Boolean, size: Pair<Int, Int>, content: @Composable () -> Unit) -> Unit) {
    fun layer(name: String, size: Pair<Int, Int> = LARGE, text: Float = 1f, set: LiveView.() -> Unit) {
        for (malay in listOf(false, true)) shot("live-$name${if (malay) "-malay" else ""}", malay, size) {
            Desktop()
            val view = remember { LiveView(PointBot("shop", "Shop helper", "s", "#A97EFE"), "Google Gemini", { null }, { false }, {}, {}, {}).apply(set) }
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, text)) {
                LiveLayer(view, ScreenBox(0, 0, size.first, size.second), { DpOffset(640.dp, 400.dp) }, here = true) { NUMBERS_ICON }
            }
        }
    }
    fun permission(name: String, target: LiveTarget = WINDOW, size: Pair<Int, Int> = LARGE, text: Float = 1f, set: LiveAsking.() -> Unit = {}) = layer("permission$name", size, text) {
        askedAt = ScreenPlace(640.0, 400.0)
        asking = LiveAsking(target).apply { settled = true }.apply(set)
    }
    layer("point") { hover = LiveLook.Seen(WINDOW) }
    for (why in listOf(LiveRefusal.OwnWindow, LiveRefusal.Private, LiveRefusal.Unclear)) layer("point-refused-${why.name.lowercase()}") { hover = LiveLook.Refused(why) }
    permission("")
    permission("-switching") { switching = true }
    permission("-settling") { settled = false }
    permission("-closed") { why = LiveRefusal.Closed }
    permission("-private") { why = LiveRefusal.Private }
    permission("-hidden", WINDOW.copy(hidden = true))
    permission("-small", size = SMALL)
    permission("-small-large-text", size = SMALL, text = 2f) { switching = true }
    for (malay in listOf(false, true)) shot("live-not-started${if (malay) "-malay" else ""}", malay, LARGE) {
        Desktop()
        Box(Modifier.fillMaxSize().padding(64.dp), Alignment.TopCenter) { LiveNotStarted(LiveRefusal.Closed) }
    }
}
