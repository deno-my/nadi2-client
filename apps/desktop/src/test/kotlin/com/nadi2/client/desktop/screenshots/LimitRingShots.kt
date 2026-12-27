package com.nadi2.client.desktop.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.billing.PlanLimits
import com.nadi2.client.data.billing.PlanWindow
import com.nadi2.client.desktop.fake.FakeAccount
import com.nadi2.client.desktop.fake.FakeCredit
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.ui.LimitRing
import com.nadi2.client.ui.theme.Nadi2Theme
import java.time.Instant

private fun window(period: String, used: Int, inHours: Double) = """{"period":"$period","usedPercent":$used,"resetsAt":"${Instant.now().plusSeconds((inHours * 3600).toLong())}"}"""

private fun plan(id: String, name: String, label: String, vararg windows: String) = """{"credentialId":"$id","name":"$name","label":"$label","windows":[${windows.joinToString(",")}]}"""

private val claude get() = plan("c1", "Claude", "Claude subscription", window("session", 42, 1.5), window("week", 83, 70.0))
private val chatGpt get() = plan("c2", "ChatGPT", "aina@example.com", window("session", 18, 1.0), window("week", 56, 100.0))
private val weekOnly get() = plan("c2", "ChatGPT", "studio@example.com", window("week", 92, 100.0))

/** Reads the limits as the app does now, when the account menu opens, and closes the menu unless it is to [stay]. */
private fun ImageComposeScene.readLimits(stay: Boolean = false) {
    pressNamed("Aina")
    settle(millis = 600)
    if (!stay) {
        click(Offset(900f, 900f))
        settle(millis = 700)
    }
}

private fun ImageComposeScene.restOn(name: String) {
    val at = nodes().last { n -> n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { name in it } }.boundsInRoot.center
    sendPointerEvent(PointerEventType.Move, at)
    settle(millis = 900)
}

/** The rings of linked AI subscriptions in a Mac's icon bar, the card at them, and the same numbers in the account menu and on the Usage page. */
internal fun limitRingShots(server: FakeNadi2Server, shot: (screen: String, usagePage: Boolean, window: Pair<Int, Int>?, setup: () -> Unit, interact: (ImageComposeScene) -> Unit) -> Unit) {
    fun one(name: String, vararg plans: String, usagePage: Boolean = false, window: Pair<Int, Int>? = null, then: (ImageComposeScene) -> Unit = { it.readLimits() }) =
        shot(name, usagePage, window, { server.account = FakeAccount(planWithCredit = FakeCredit.plan(), limits = plans.joinToString(",", "[", "]")) }, then)
    one("ring-rail", claude, chatGpt)
    one("ring-hover-two", claude, weekOnly) { it.readLimits(); it.restOn("Claude, ") }
    one("ring-hover-one", claude, weekOnly) { it.readLimits(); it.restOn("ChatGPT, ") }
    one("ring-menu", claude, weekOnly) { it.readLimits(stay = true) }
    one("ring-usage", claude, weekOnly, usagePage = true) { it.settle(millis = 1_000) }
    one("ring-hover-used-up", plan("c1", "Claude", "Claude subscription", window("session", 100, 1.5), window("week", 83, 70.0)), weekOnly) { it.readLimits(); it.restOn("Claude, ") }
    one("ring-short", claude, chatGpt, weekOnly.replace("c2", "c3"), window = 800 to 480)
}

/** The rings in an iPhone's chat list, and the sheet they open. [size] is the screen, and [text] how large its text is. */
internal fun phoneLimitRingShots(server: FakeNadi2Server, shot: (screen: String, size: Pair<Int, Int>?, text: Float, setup: () -> Unit, interact: (ImageComposeScene) -> Unit) -> Unit) {
    val third = plan("c3", "ChatGPT", "team@example.com", window("session", 5, 1.0), window("week", 12, 100.0))
    fun one(name: String, vararg plans: String, size: Pair<Int, Int>? = null, text: Float = 1f, sheet: Boolean = false) =
        shot(name, size, text, { server.account = FakeAccount(planWithCredit = FakeCredit.plan(), limits = plans.joinToString(",", "[", "]")) }) { scene ->
            // Settings reads the limits now.
            scene.pressNamed("Aina")
            scene.settle(millis = 900)
            scene.pressNamed("Close")
            scene.settle(millis = 900)
            if (sheet) scene.pressNamed("% left")
            scene.settle(millis = 900)
        }
    val small = 320 to 568
    one("ring-one", claude)
    one("ring-two", claude, weekOnly)
    one("ring-three", claude, weekOnly, third)
    one("ring-none")
    one("ring-small-two", claude, weekOnly, size = small)
    one("ring-small-three", claude, weekOnly, third, size = small)
    one("ring-small-large-text", claude, weekOnly, third, size = small, text = 2f)
    one("ring-sheet", claude, weekOnly, sheet = true)
    one("ring-sheet-three", claude, weekOnly, third, sheet = true)
    one("ring-sheet-large-text", claude, weekOnly, size = small, text = 2f, sheet = true)
}

/** Every state of the rings, four times as large and at its real size. */
@Composable
internal fun LimitRingStates() {
    fun of(name: String, vararg windows: Pair<String, Double>) = PlanLimits(name, name, "", windows.map { (period, used) -> PlanWindow(period, used) })
    // The names say what is left of the session and of the week.
    val states = listOf(
        "Nothing used\nSession 100%\nWeek 100%" to of("Claude", "session" to 0.0, "week" to 0.0),
        "Both green\nSession 58%\nWeek 44%" to of("ChatGPT", "session" to 42.0, "week" to 56.0),
        "Edge of green\nSession 30%\nWeek 29%" to of("Claude", "session" to 70.0, "week" to 71.0),
        "Session 80 used\nSession 20%\nWeek 44%" to of("ChatGPT", "session" to 80.0, "week" to 56.0),
        "Edge of amber\nSession 10%\nWeek 9%" to of("Claude", "session" to 90.0, "week" to 91.0),
        "Session used up\nSession 0%\nWeek 38%" to of("ChatGPT", "session" to 100.0, "week" to 62.0),
        "Week used up\nSession 70%\nWeek 0%" to of("Claude", "session" to 30.0, "week" to 100.0),
        "One limit\nWeek 66%\n" to of("ChatGPT", "week" to 34.0),
        "One, used up\nWeek 0%\n" to of("Claude", "week" to 100.0),
    )
    val colors = Nadi2Theme.colors
    Row(Modifier.fillMaxSize().background(colors.rail).padding(20.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        for ((name, plan) in states) Column(Modifier.width(134.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density * 4)) { LimitRing(plan) }
            LimitRing(plan)
            Text(name, color = colors.foreground, style = Nadi2Theme.type.secondary, textAlign = TextAlign.Center)
        }
    }
}
