package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ChatRowItem
import com.nadi2.client.ui.components.LocalAvatarClock
import com.nadi2.client.ui.components.WorkingSpinner
import com.nadi2.client.ui.components.WorkingWord
import com.nadi2.client.ui.theme.DesktopLightColors
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher

/** Looks at what is drawn, frame by frame, on a clock the test sets. */
@OptIn(ExperimentalCoroutinesApi::class)
class AvatarMotionUiTest {
    private var now by mutableStateOf(10_000L)
    private var frame = 0L
    private var scene: ImageComposeScene? = null

    /** Delays in the scene pass with its frames, not with real time. */
    private val scheduler = TestCoroutineScheduler()

    private fun scene(content: @Composable () -> Unit) =
        ImageComposeScene(WIDTH, HEIGHT, Density(1f), coroutineContext = UnconfinedTestDispatcher(scheduler), content = content).also { scene = it }

    private fun nextRefresh() {
        frame += REFRESH_MS * 1_000_000
        scheduler.advanceTimeBy(REFRESH_MS)
        scheduler.runCurrent()
    }

    /** The frames a 60 Hz window draws in [millis]: at each refresh, one if something asked for it. */
    private fun framesDrawn(millis: Long): Int {
        var drawn = 0
        repeat((millis / REFRESH_MS).toInt()) {
            now += REFRESH_MS
            nextRefresh()
            if (scene!!.hasInvalidations()) {
                scene!!.render(frame)
                drawn++
            }
        }
        return drawn
    }

    @AfterTest
    fun close() {
        scene?.close()
    }

    private fun show(reduceMotion: Boolean = false, form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, content: @Composable () -> Unit) {
        scene {
            CompositionLocalProvider(LocalAvatarClock provides { now }) {
                Nadi2Theme(darkTheme = false, formFactor = form, reduceMotion = reduceMotion) {
                    Column(Modifier.fillMaxSize().background(Color.White)) { content() }
                }
            }
        }
        picture()
    }

    /** Runs [millis] of frames, then returns the pixels. */
    private fun picture(millis: Int = 300): List<Int> {
        var image = scene!!.render(frame)
        repeat(millis / 16 + 1) {
            nextRefresh()
            image = scene!!.render(frame)
        }
        val pixels = image.toComposeImageBitmap().toPixelMap()
        return (0 until HEIGHT).flatMap { y -> (0 until WIDTH).map { x -> pixels[x, y].hashCode() } }
    }

    /** The eye's dark pixels in the avatar of the row at [rows], once it has turned to where it looks: their middle. */
    private fun eyes(rows: IntRange, wait: Long = TURNS_MS): Offset {
        framesDrawn(wait)
        picture()
        val pixels = scene!!.render(frame).toComposeImageBitmap().toPixelMap()
        val dark = rows.flatMap { y -> (0 until AVATAR_COLUMNS).filter { x -> pixels[x, y].run { red + green + blue < 0.5f } }.map { x -> Offset(x.toFloat(), y.toFloat()) } }
        assertTrue(dark.isNotEmpty(), "no eyes in $rows")
        return dark.reduce(Offset::plus) / dark.size.toFloat()
    }

    private fun pointAt(x: Float, y: Float, type: PointerType = PointerType.Mouse) =
        scene!!.sendPointerEvent(PointerEventType.Move, Offset(x, y), type = type)

    @Composable
    private fun Row(id: String, working: Boolean = false) =
        ChatRowItem("", "", "", unread = false, working = working) { BotAvatar("#FFFFFF", id, 36.dp, working = working) }

    @Test
    fun aWorkingBotMovesAndARestingOneHoldsStill() {
        var working by mutableStateOf(true)
        show { BotAvatar("#FF781C", NADI, 36.dp, working = working) }
        val first = picture()
        now += 900
        assertNotEquals(first, picture())

        working = false
        assertTrue(framesDrawn(TURNS_MS) > 0, "it comes to rest and does not jump there")
        val resting = picture()
        assertEquals(0, framesDrawn(900), "a resting bot asks for no frames")
        assertEquals(resting, picture())
    }

    @Test
    fun withReduceMotionAWorkingBotHoldsStillAndHasTheDot() {
        var working by mutableStateOf(false)
        show(reduceMotion = true) { BotAvatar("#FF781C", NADI, 36.dp, working = working) }
        val resting = picture()
        working = true
        val atWork = picture()
        assertNotEquals(resting, atWork, "it has the dot and the face of a bot at work")
        now += 900
        assertEquals(atWork, picture())
        assertEquals(0, framesDrawn(500))
    }

    @Test
    fun botsAtWorkShareThirtyFramesASecond() {
        show {
            Row(NADI, working = true)
            Row(WRITER, working = true)
            BotAvatar("#A97DFF", "bot-travel-7", 30.dp, working = true)
        }
        val drawn = framesDrawn(millis = 2_000)
        assertTrue(drawn in 55..62, "$drawn frames in two seconds")
    }

    @Test
    fun aStepThatIsRunningAndTheWordWorkingShareTheBotsFrames() {
        show {
            Row(NADI, working = true)
            WorkingSpinner(14.dp, Color.Blue, strokeWidth = 1.5.dp)
            WorkingWord("Thinking")
        }
        val before = picture()
        val drawn = framesDrawn(millis = 2_000)
        assertTrue(drawn in 55..62, "$drawn frames in two seconds")
        now += 300
        assertNotEquals(before.drop(WIDTH * ROW), picture().drop(WIDTH * ROW), "its spinner turns")
    }

    @Test
    fun turningReduceMotionOnStopsABotAtWork() {
        var reduce by mutableStateOf(false)
        scene {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP, reduceMotion = reduce) { BotAvatar("#FF781C", NADI, 36.dp, working = true) }
        }
        picture()
        assertTrue(framesDrawn(500) > 0)
        reduce = true
        picture()
        assertEquals(0, framesDrawn(500))
    }

    @Test
    fun aHiddenWindowStopsTheMotion() {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this)
        }
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        show { CompositionLocalProvider(LocalLifecycleOwner provides owner) { BotAvatar("#FF781C", NADI, 36.dp, working = true) } }
        assertTrue(framesDrawn(500) > 0)
        owner.lifecycle.currentState = Lifecycle.State.CREATED
        picture()
        assertEquals(0, framesDrawn(500))
    }

    @Test
    fun aMovingAvatarDoesNotComposeItsRowAgain() {
        var composed = 0
        show {
            ChatRowItem("Nadi", "", "", unread = false, working = true) {
                SideEffect { composed++ }
                BotAvatar("#FF781C", NADI, 36.dp, working = true)
            }
        }
        val before = composed
        now += 900
        picture(millis = 1000)
        assertEquals(before, composed)
    }

    @Test
    fun theEyesOfTheHoveredRowFollowThePointerUntilItLeaves() {
        show {
            Row(NADI)
            Row(WRITER)
        }
        val first = 0 until ROW
        val second = ROW until ROW * 2
        val front = eyes(first)
        val other = eyes(second)

        pointAt(120f, ROW / 2f)
        val right = eyes(first)
        assertTrue(right.x > front.x + 2, "eyes at $right, $front before")
        assertFalse(scene!!.hasInvalidations(), "a pointer at rest asks for no frames")
        assertEquals(other, eyes(second), "only the hovered row's bot turns")

        pointAt(9f, ROW / 2f)
        val left = eyes(first)
        assertTrue(left.x < front.x - 0.4f, "eyes at $left, $front before")

        pointAt(120f, ROW * 1.5f)
        assertEquals(front, eyes(first))
        assertTrue(eyes(second).x > other.x + 2)

        pointAt(120f, HEIGHT - 5f)
        assertEquals(front, eyes(first))
        assertEquals(other, eyes(second))
    }

    @Test
    fun aPointerThatKeepsMovingIsFollowedOnTheWay() {
        show { Row(NADI) }
        val front = eyes(0 until ROW)
        for (x in 60..120 step 3) {
            pointAt(x.toFloat(), ROW / 2f)
            now += REFRESH_MS
            nextRefresh()
            scene!!.render(frame)
        }
        val pixels = scene!!.render(frame).toComposeImageBitmap().toPixelMap()
        val dark = (0 until ROW).flatMap { y -> (0 until AVATAR_COLUMNS).filter { x -> pixels[x, y].run { red + green + blue < 0.5f } } }
        assertTrue(dark.average() > front.x + 1, "eyes at ${dark.average()}, $front before")
    }

    @Test
    fun noTurnWithReduceMotionOrTouchOrAtWork() {
        show(reduceMotion = true) { Row(NADI) }
        val front = eyes(0 until ROW)
        pointAt(120f, ROW / 2f)
        assertEquals(front, eyes(0 until ROW))
        scene!!.close()

        show { Row(NADI) }
        scene!!.sendPointerEvent(PointerEventType.Press, Offset(120f, ROW / 2f), type = PointerType.Touch)
        assertEquals(front, eyes(0 until ROW))
        scene!!.close()

        show { Row(NADI, working = true) }
        val atWork = eyes(0 until ROW, wait = 0)
        pointAt(120f, ROW / 2f)
        assertEquals(atWork, eyes(0 until ROW, wait = 0))
    }

    @Test
    fun aRestingBotThatComesIntoViewAsksForNoFrames() {
        var shown by mutableStateOf(false)
        show { if (shown) Row(NADI) }
        shown = true
        Snapshot.sendApplyNotifications()
        // One to show it, and one at most to settle.
        val drawn = framesDrawn(500)
        assertTrue(drawn in 1..2, "$drawn frames")
    }

    @Test
    fun aPhoneHasNoHover() {
        show(form = Nadi2FormFactor.TOUCH) { Row(NADI) }
        val front = eyes(0 until ROW)
        pointAt(120f, ROW / 2f)
        assertEquals(front, eyes(0 until ROW))
    }

    @Test
    fun aPinnedBotTurnsTooAndHasNoPinBadge() {
        fun row(working: Boolean) = ChatRow(NADI, ChatRow.Kind.BOT, "", "", null, "#FF781C", emptyList(), pinned = true, unread = false, working = working)
        var working by mutableStateOf(false)
        show { PinnedChats(listOf(row(working)), selected = null, onOpenChat = {}) }
        val green = { picture().count { it == DesktopLightColors.workingDot.hashCode() } }
        assertEquals(0, green())
        val resting = picture()
        pointAt(WIDTH / 2f + 20, 20f)
        framesDrawn(TURNS_MS)
        assertNotEquals(resting, picture())
        pointAt(5f, HEIGHT - 5f)
        framesDrawn(TURNS_MS)
        assertEquals(resting, picture())

        working = true
        assertTrue(green() > 12, "a pinned bot at work has the green dot")
    }

    private companion object {
        const val NADI = "bot-nadi-225"
        const val WRITER = "bot-writer-13"
        const val WIDTH = 300
        const val HEIGHT = 200
        const val REFRESH_MS = 16L

        /** More than a bot takes to turn, or to come to rest. */
        const val TURNS_MS = 3_000L

        /** Left of the row's text. */
        const val AVATAR_COLUMNS = 60
        const val ROW = 52
    }
}
