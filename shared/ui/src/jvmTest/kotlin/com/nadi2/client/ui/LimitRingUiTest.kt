package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nadi2.client.data.billing.PlanLimits
import com.nadi2.client.data.billing.PlanWindow
import com.nadi2.client.ui.theme.DesktopLightColors
import com.nadi2.client.ui.theme.LightColors
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** The rings of the linked subscriptions in the computer's icon bar. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class LimitRingUiTest {
    private val colors = DesktopLightColors
    private var opened = 0

    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun plan(id: String, name: String, label: String, vararg windows: Pair<String, Double>) = PlanLimits(id, name, label, windows.map { (period, used) -> PlanWindow(period, used) })

    private fun ComposeUiTest.rail(vararg plans: PlanLimits, height: Dp = 700.dp) = setContent {
        Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
            Box(Modifier.requiredSize(600.dp, height)) {
                AppRail(Destination.CHATS, Account("Aina", "aina@example.com", "example.test"), {}, usage = UsageUiState(limits = plans.toList()), menu = AccountMenuActions(onUsage = { opened++ }))
            }
        }
    }

    private fun ComposeUiTest.ring(name: String) = onNode(hasContentDescription(name, substring = true))

    private fun SemanticsNodeInteraction.draws(ink: Color): Boolean {
        val pixels = captureToImage().toPixelMap()
        return (0 until pixels.width).any { x -> (0 until pixels.height).any { y -> pixels[x, y] == ink } }
    }

    @Test
    fun theColourFollowsTheWrittenNumber() {
        val edges = listOf(100 to colors.ringGreen, 30 to colors.ringGreen, 29 to colors.ringAmber, 10 to colors.ringAmber, 9 to colors.ringRed, 0 to colors.ringRed)
        for ((left, ink) in edges) {
            val window = PlanWindow("week", 100.0 - left)
            assertEquals(left, window.leftPercent)
            assertEquals(ink, window.ink(colors), "$left% left")
            // The ring draws it, but for nothing left, which is only a track.
            if (left > 0) assertEquals(ink, ringAt(PlanLimits("a", "Claude", windows = listOf(window)), true to 2f).single(), "$left% left")
        }
        // 70.4% used is written as 30% left.
        assertEquals(30 to colors.ringGreen, PlanWindow("week", 70.4).let { it.leftPercent to it.ink(colors) })
        assertEquals(29 to colors.ringAmber, PlanWindow("week", 70.6).let { it.leftPercent to it.ink(colors) })
    }

    @Test
    fun eachRingHasItsOwnColour() = runComposeUiTest {
        rail(plan("a", "Claude", "", "week" to 95.0, "session" to 40.0), plan("b", "ChatGPT", "", "month" to 85.0), plan("c", "Gemini", "", "week" to 0.0))
        fun inks(name: String) = listOf(colors.ringGreen, colors.ringAmber, colors.ringRed).map { ring(name).draws(it) }
        assertEquals(listOf(true, false, true), inks("Claude"))
        assertEquals(listOf(false, true, false), inks("ChatGPT"))
        assertEquals(listOf(true, false, false), inks("Gemini"), "nothing used")
    }

    /** What is drawn at [angle] degrees clockwise from 12 o'clock, on the outer or the inner ring. */
    private fun ringAt(plan: PlanLimits, vararg places: Pair<Boolean, Float>): List<Color> {
        lateinit var found: List<Color>
        runComposeUiTest {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(8f)) {
                    Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { Box(Modifier.background(Color.White).testTag("ring")) { LimitRing(plan) } }
                }
            }
            val pixels = onNodeWithTag("ring").captureToImage().toPixelMap()
            found = places.map { (outer, angle) ->
                val radius = (if (outer) 14.75 else 10.75) * 8
                val turn = angle * PI / 180
                pixels[(pixels.width / 2 + radius * sin(turn)).toInt(), (pixels.height / 2 - radius * cos(turn)).toInt()]
            }
        }
        return found
    }

    @Test
    fun theOuterRingIsTheWeekAndEachShowsWhatIsLeftClockwiseFromTheTop() {
        // A quarter of the week is left and three quarters of the session.
        val two = plan("a", "Claude", "", "session" to 25.0, "week" to 75.0)
        val (weekEarly, weekLate, sessionEarly, sessionLate) = ringAt(two, true to 45f, true to 200f, false to 200f, false to 315f)
        assertEquals(colors.ringAmber, weekEarly)
        assertEquals(colors.ringGreen, sessionEarly)
        assertTrue(weekLate != colors.ringAmber && sessionLate != colors.ringGreen)
        // One alone is outside, whichever it is, and full while nothing is used.
        for (period in listOf("session", "week", "month")) {
            val places = ringAt(plan("a", "Claude", "", period to 0.0), true to 10f, true to 350f, false to 45f)
            assertEquals(listOf(colors.ringGreen, colors.ringGreen, Color.White), places, period)
        }
        // Not full, so it is open just before the top.
        assertTrue(ringAt(plan("a", "Claude", "", "week" to 1.0), true to 354f).single() != colors.ringGreen)
    }

    @Test
    fun aRingWithNothingLeftIsOnlyItsTrackWithARedBadge() {
        val (early, late) = ringAt(plan("a", "Claude", "", "week" to 100.0), true to 10f, true to 350f)
        assertEquals(early, late)
        assertEquals(colors.ringTrack.compositeOver(Color.White).red, early.red, 0.01f)
        runComposeUiTest {
            rail(plan("a", "Claude", "", "week" to 100.0), plan("b", "ChatGPT", "", "week" to 90.0))
            assertTrue(ring("Claude, Weekly, 0% left").draws(colors.ringRed), "the badge")
            assertFalse(ring("ChatGPT").draws(colors.ringRed), "10% left")
        }
    }

    @Test
    fun aRingSaysItsNumbersAndOpensUsage() = runComposeUiTest {
        rail(plan("a", "Claude", "aina@example.com", "week" to 95.0, "session" to 40.0))
        onNodeWithContentDescription("Claude, aina@example.com, Session, 60% left, Weekly, 5% left").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun theCardUnderThePointerTellsTwoAccountsApart() = runComposeUiTest {
        rail(plan("a", "ChatGPT", "aina@example.com", "session" to 40.0, "week" to 95.0), plan("b", "ChatGPT", "work@example.com", "week" to 12.0))
        ring("work@").performMouseInput { moveTo(center) }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("work@example.com").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("88% left").assertIsDisplayed()
        assertFalse(shows("aina@example.com"))
        // It waits for as long as it is read.
        mainClock.advanceTimeBy(20_000)
        onNodeWithText("88% left").assertIsDisplayed()
        assertFalse(onAllNodesWithText("Session").fetchSemanticsNodes().isNotEmpty())
        ring("work@").performMouseInput { moveTo(center.copy(x = center.x + 400f)) }
        waitGone("work@example.com")
    }

    @Test
    fun nothingShowsForASubscriptionWithoutNumbers() = runComposeUiTest {
        rail(plan("a", "Claude", "aina@example.com"))
        ring("Claude").assertDoesNotExist()
    }

    /** The smallest window is 480 high, and its rail 436. The rings and Settings stay, and the places above them scroll. */
    @Test
    fun threeSubscriptionsLeaveEveryPlaceInReachInTheSmallestWindow() = runComposeUiTest {
        rail(plan("a", "Claude", "", "week" to 1.0), plan("b", "ChatGPT", "b@", "week" to 1.0), plan("c", "ChatGPT", "c@", "week" to 1.0), height = 436.dp)
        for (name in listOf("Claude", "b@", "c@")) ring(name).assertIsDisplayed()
        for (place in listOf("Space settings", "Usage", "Bots")) onNodeWithContentDescription(place).performScrollTo().assertIsDisplayed()
        val last = onNodeWithContentDescription("Space settings").performScrollTo().getUnclippedBoundsInRoot()
        assertTrue(last.bottom <= ring("Claude").getUnclippedBoundsInRoot().top, "$last")
        assertTrue(ring("c@").getUnclippedBoundsInRoot().bottom <= onNodeWithContentDescription("Settings").getUnclippedBoundsInRoot().top)
    }

    private val threePlans = """{"credentialId":"a","name":"Claude","label":"a@example.com","windows":[{"period":"session","usedPercent":12,"resetsAt":null}]},{"credentialId":"b","name":"ChatGPT","label":"b@example.com","windows":[{"period":"week","usedPercent":91,"resetsAt":null}]},{"credentialId":"c","name":"ChatGPT","label":"c@example.com","windows":[{"period":"week","usedPercent":85,"resetsAt":null}]}"""

    /** A phone's chat list with the first [count] of three subscriptions, [width] wide and with text [scale] times as large. The numbers come by themselves. */
    private fun phone(count: Int, width: Dp = 390.dp, scale: Float = 1f, test: ComposeUiTest.() -> Unit) {
        val home = FakeHome()
        val plans = kotlinx.serialization.json.Json.parseToJsonElement("[$threePlans]") as kotlinx.serialization.json.JsonArray
        home.answer("/usage/limits", plans.take(count).toString())
        home.open(Nadi2FormFactor.TOUCH, chat = null, around = { content ->
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) { Box(Modifier.requiredSize(width, 568.dp)) { content() } }
        }) {
            waitUntil(timeoutMillis = 10_000) { "/usage/limits" in home.asked }
            if (count > 0) waitUntil(timeoutMillis = 10_000) { onAllNodes(hasContentDescription("% left", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            waitForIdle()
            test()
        }
    }

    @Test
    fun aPhonesRingsKeepClearOfTheOtherButtonsOnTheNarrowestPhoneWithLargeText() {
        for (count in 1..3) for (scale in listOf(1f, 3f)) phone(count, 320.dp, scale) {
            val rings = ring("% left").getUnclippedBoundsInRoot()
            val plus = onNodeWithContentDescription("New", substring = true).getUnclippedBoundsInRoot()
            val settings = onNodeWithContentDescription("Your account", substring = true).getUnclippedBoundsInRoot()
            assertTrue(rings.right - rings.left >= 44.dp && rings.bottom - rings.top >= 44.dp, "$count at $scale: $rings")
            assertTrue(rings.left - settings.right >= 8.dp && plus.left - rings.right >= 8.dp, "$count at $scale: $settings $rings $plus")
            assertEquals(plus.top, rings.top)
            assertEquals(44.dp, plus.right - plus.left)
        }
    }

    @Test
    fun aPhoneWithThreeShowsTheOneClosestToItsLimitAndListsAllInASheet() = phone(3) {
        val button = ring("a@example.com, Session, 88% left; ChatGPT, b@example.com, Weekly, 9% left; ChatGPT, c@")
        assertTrue(button.draws(LightColors.ringRed))
        assertFalse(button.draws(LightColors.ringGreen) || button.draws(LightColors.ringAmber))
        button.performClick()
        waitFor("Open Usage")
        for (text in listOf("a@example.com", "b@example.com", "c@example.com", "88% left", "9% left", "15% left")) onNodeWithText(text).assertExists()
        onNodeWithText("Open Usage").performScrollTo().performClick()
        waitGone("Open Usage")
        waitFor("Usage")
    }

    @Test
    fun aPhoneWithoutLinkedSubscriptionsHasNoRings() = phone(0) { ring("% left").assertDoesNotExist() }

    private class Window(state: Lifecycle.State) : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = state }
    }

    @Test
    fun theLimitsAreReadWhileTheWindowIsInFront() {
        val home = FakeHome()
        home.answer("/usage/limits", "[$threePlans]")
        val window = Window(Lifecycle.State.STARTED)
        home.open(Nadi2FormFactor.DESKTOP, around = { content -> CompositionLocalProvider(LocalLifecycleOwner provides window) { content() } }) {
            waitForIdle()
            assertFalse("/usage/limits" in home.asked)
            runOnIdle { window.lifecycle.currentState = Lifecycle.State.RESUMED }
            waitUntil(timeoutMillis = 10_000) { onAllNodes(hasContentDescription("Claude, a@example.com, Session, 88% left")).fetchSemanticsNodes().isNotEmpty() }
            // Away and back within a minute.
            runOnIdle { window.lifecycle.currentState = Lifecycle.State.STARTED }
            runOnIdle { window.lifecycle.currentState = Lifecycle.State.RESUMED }
            waitForIdle()
            assertEquals(1, home.asked.count { it == "/usage/limits" })
        }
    }

    @Test
    fun theAccountMenuAndTheUsagePageSayWhatIsLeftToo() = runComposeUiTest {
        val lefts = listOf(30 to colors.ringGreen, 29 to colors.ringAmber, 10 to colors.ringAmber, 9 to colors.ringRed, 0 to null)
        val usage = UsageUiState(limits = lefts.map { (left, _) -> plan("$left", "Plan $left", "", "week" to 100.0 - left) })
        val model = UsageViewModel(FakeBilling(), { null }, { null }, CoroutineScope(Dispatchers.Unconfined))
        var page by mutableStateOf(false)
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                Box(Modifier.requiredSize(700.dp)) { if (page) UsageScreen(model, usage) else LimitRows(usage, {}, {}) }
            }
        }
        for (place in listOf("menu", "page")) {
            page = place == "page"
            waitForIdle()
            for ((left, ink) in lefts) {
                val row = onNode(hasText("$left% left") and if (page) hasText("Weekly") else hasText("Plan $left, weekly"))
                for (color in listOf(colors.ringGreen, colors.ringAmber, colors.ringRed)) assertEquals(color == ink, row.draws(color), "$left% left on the $place")
            }
            assertTrue(onAllNodesWithText("used", substring = true).fetchSemanticsNodes().isEmpty(), place)
        }
    }

    @Test
    fun ofTwoAsCloseTheFirstShows() {
        val plans = listOf(plan("a", "A", "", "week" to 80.0), plan("b", "B", "", "session" to 80.0), plan("c", "C", ""))
        assertEquals("a", plans.closestToLimit()?.credentialId)
    }
}
