package com.nadi2.client.desktop.screenshots

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.live.LiveAsk
import com.nadi2.client.data.live.LiveDoing
import com.nadi2.client.data.live.LiveLook
import com.nadi2.client.data.live.LiveNote
import com.nadi2.client.data.live.LiveNow
import com.nadi2.client.data.live.LiveQuestion
import com.nadi2.client.data.live.LiveRefusal
import com.nadi2.client.data.live.LiveStep
import com.nadi2.client.data.live.LiveTarget
import com.nadi2.client.data.live.LiveYes
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.ui.pointask.LiveAsking
import com.nadi2.client.ui.pointask.LiveBar
import com.nadi2.client.ui.pointask.LiveBarView
import com.nadi2.client.ui.pointask.LiveHandLayer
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
    fun notice(name: String, why: LiveRefusal, size: Pair<Int, Int> = LARGE, text: Float = 1f) {
        for (malay in listOf(false, true)) shot("live-$name${if (malay) "-malay" else ""}", malay, size) {
            Desktop()
            // As large as its window.
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, text)) {
                Box(Modifier.fillMaxSize().padding(top = 40.dp), Alignment.TopCenter) { Box(Modifier.size(480.dp, 320.dp).padding(24.dp), Alignment.TopCenter) { LiveNotStarted(why) } }
            }
        }
    }
    notice("not-started", LiveRefusal.Closed)
    notice("ended-silent", LiveRefusal.Silent)
    notice("ended-silent-small-large-text", LiveRefusal.Silent, SMALL, 2f)
    sessionShots(shot)
}

private val SHOP_PAGE = LiveTarget(21, 2, 5, "Safari", "New order", ScreenBox(110, 64, 1060, 676))
private val SHOP_ORDER = LiveQuestion(1, LiveAsk.Buys, "Coffee beans, 1 kg (6), Milk, 1 litre (12), Paper cups, box of 50 (2)", "RM 476.00", "bekal.example", LiveStep.Click("Place order"), "Safari", ScreenBox(919, 644, 101, 34))

/** The bar of a running session in each state, the question before buying, and the bot's pointer. */
private fun sessionShots(shot: (screen: String, malay: Boolean, size: Pair<Int, Int>, content: @Composable () -> Unit) -> Unit) {
    fun bar(name: String, now: LiveNow, size: Pair<Int, Int> = LARGE, text: Float = 1f, set: LiveBarView.() -> Unit = {}) {
        for (malay in listOf(false, true)) shot("live-$name${if (malay) "-malay" else ""}", malay, size) {
            Desktop()
            val view = remember { LiveBarView(PointBot("shop", "Shop helper", "s", "#A97EFE"), { null }, now, { false }, {}, {}, {}, {}, onType = {}, onMicrophone = {}).apply { note = now.note }.apply { settled = true }.apply(set) }
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, text)) {
                LiveHandLayer(view, ScreenBox(0, 0, size.first, size.second))
                Box(Modifier.fillMaxSize().padding(top = 40.dp, start = 20.dp, end = 20.dp), Alignment.TopCenter) {
                    LiveBar(view, DpOffset((size.first - 40).dp, (size.second - 80).dp)) { NUMBERS_ICON }
                }
            }
        }
    }
    fun now(doing: LiveDoing, note: LiveNote? = null, place: LiveTarget? = SHOP_PAGE, question: LiveQuestion? = null, switching: Boolean = false, endsSoon: Boolean = false) = LiveNow(LiveYes(SHOP_PAGE, "shop", "s", switching), place, doing, note, question, endsSoon)
    val changed = LiveNote.Changed("Milk, 1 litre", "4", "12")
    fun LiveBarView.pointAt(x: Double, y: Double) = ScreenPlace(x, y).also { hand.place = it }
    bar("bar-working", now(LiveDoing.Working, changed)) {
        pointAt(1_000.0, 392.0)
        hand.field = ScreenBox(960, 372, 100, 34)
    }
    bar("bar-switched", now(LiveDoing.Working, LiveNote.Switched("Numbers"), WINDOW, switching = true)) { pointAt(300.0, 380.0) }
    bar("bar-clicked", now(LiveDoing.Working, LiveNote.Clicked("Send", "Mail"), WINDOW.copy(app = "Mail", title = "Re: Stock"), switching = true)) {
        hand.ring = pointAt(700.0, 500.0)
        hand.ringGrowth = 0.4f
    }
    bar("bar-listening", now(LiveDoing.Listening))
    bar("bar-closed", now(LiveDoing.Listening, place = null, switching = true))
    bar("cannot-switch", now(LiveDoing.Listening, LiveNote.CannotSwitch("Numbers")))
    bar("password", now(LiveDoing.NeedsYou, LiveNote.Password, SHOP_PAGE.copy(title = "Sign in")))
    bar("paused", now(LiveDoing.Paused, LiveNote.TookOver(byMouse = true)))
    val asking = now(LiveDoing.NeedsYou, place = SHOP_PAGE.copy(title = "Check out"), question = SHOP_ORDER)
    bar("buying", asking) { pointAt(970.0, 661.0) }
    bar("buying-settling", asking) { settled = false }
    bar("buying-unsure", now(LiveDoing.NeedsYou, place = SHOP_PAGE.copy(title = "Paper cups"), question = SHOP_ORDER.copy(ask = LiveAsk.MayBuy, item = "Paper cups, box of 50", total = null, seller = "cups.example", step = LiveStep.Click(null), box = ScreenBox(544, 520, 44, 34)))) { pointAt(566.0, 537.0) }
    bar("buying-card", now(LiveDoing.NeedsYou, place = SHOP_PAGE.copy(title = "Payment"), question = SHOP_ORDER.copy(ask = LiveAsk.CardDetails, step = LiveStep.Fill("Card number"), box = ScreenBox(300, 560, 300, 34)))) { pointAt(450.0, 577.0) }
    bar("paused-small-large-text", now(LiveDoing.Paused, LiveNote.TookOver(byMouse = true)), SMALL, 2f)
    bar("cannot-switch-small-large-text", now(LiveDoing.Listening, LiveNote.CannotSwitch("Numbers")), SMALL, 2f)
    bar("buying-small-large-text", asking, SMALL, 2f)
    bar("ends-soon", now(LiveDoing.Listening, endsSoon = true))
    bar("ends-soon-paused", now(LiveDoing.Paused, LiveNote.TookOver(byMouse = true), endsSoon = true))
    bar("ends-soon-password", now(LiveDoing.NeedsYou, LiveNote.Password, SHOP_PAGE.copy(title = "Sign in"), endsSoon = true))
    bar("ends-soon-buying", asking.copy(endsSoon = true)) { pointAt(970.0, 661.0) }
    bar("ends-soon-small-large-text", now(LiveDoing.Listening, endsSoon = true), SMALL, 2f)
    bar("ends-soon-paused-small-large-text", now(LiveDoing.Paused, LiveNote.TookOver(byMouse = true), endsSoon = true), SMALL, 2f)
}
