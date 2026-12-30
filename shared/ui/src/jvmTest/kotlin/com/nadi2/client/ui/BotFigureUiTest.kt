package com.nadi2.client.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nadi2.client.ui.bots.BotDrawing
import com.nadi2.client.ui.bots.BotFigure
import com.nadi2.client.ui.bots.BotShape
import com.nadi2.client.ui.bots.BotState
import com.nadi2.client.ui.bots.BotStates
import com.nadi2.client.ui.bots.LocalBotStates
import com.nadi2.client.ui.bots.botTraits
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.LocalAvatarClock
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher

/** When a bot asks for frames, and what they show, on a clock the test sets. */
@OptIn(ExperimentalCoroutinesApi::class)
class BotFigureUiTest {
    private var now = 10_000L
    private var frame = 0L
    private val scheduler = TestCoroutineScheduler()
    private var scene: ImageComposeScene? = null

    private val window = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
    }

    @AfterTest
    fun close() {
        scene?.close()
    }

    private fun show(reduceMotion: Boolean = false, content: @Composable () -> Unit) {
        scene = ImageComposeScene(200, 200, Density(1f), coroutineContext = UnconfinedTestDispatcher(scheduler)) {
            CompositionLocalProvider(LocalAvatarClock provides { now }, LocalLifecycleOwner provides window) {
                Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP, reduceMotion = reduceMotion) {
                    Box(Modifier.fillMaxSize().background(Color.White)) { content() }
                }
            }
        }
        scene!!.render(frame)
        run(100)
    }

    /** Lets [millis] pass on a 60 Hz screen. How many frames were drawn: one at each refresh that something asked for. */
    private fun run(millis: Int): Int {
        var drawn = 0
        repeat(millis / 16) {
            now += 16
            frame += 16_000_000
            // As the app's own loop does, which a scene has not.
            Snapshot.sendApplyNotifications()
            scheduler.advanceTimeBy(16)
            scheduler.runCurrent()
            if (scene!!.hasInvalidations()) {
                scene!!.render(frame)
                drawn++
            }
        }
        return drawn
    }

    private fun pixels(x: IntRange = 0 until 200, y: IntRange = 0 until 200): List<Int> {
        val map = scene!!.render(frame).toComposeImageBitmap().toPixelMap()
        return y.flatMap { row -> x.map { map[it, row].hashCode() } }
    }

    @Composable
    private fun Bot(state: BotState, id: String = "b1", shape: BotShape = BotShape.CAT) =
        BotFigure(BotDrawing(botTraits(id), shape, Color(0xFF14B8B0)), id, 40.dp, state)

    @Test
    fun aListOfBotsAtRestAsksForNoFrames() {
        show { LazyColumn { items(100) { Bot(BotState.REST, "b$it") } } }
        assertEquals(0, run(2_000))
    }

    @Test
    fun aBotAtWorkIsDrawnThirtyTimesASecond() {
        show { Bot(BotState.THINKING) }
        assertTrue(run(2_000) in 55..64)
    }

    @Test
    fun aBotScrolledAwayAsksForNoFrames() {
        val scroll = ScrollState(0)
        show {
            Column(Modifier.verticalScroll(scroll)) {
                Bot(BotState.WORKING)
                Box(Modifier.height(600.dp))
            }
        }
        assertTrue(run(500) > 0)
        runBlocking { scroll.dispatchRawDelta(300f) }
        run(100)
        assertEquals(0, run(1_000), "out of sight")
        runBlocking { scroll.dispatchRawDelta(-300f) }
        run(100)
        assertTrue(run(500) > 0, "back in sight")
    }

    @Test
    fun aHiddenWindowAsksForNoFrames() {
        show { Bot(BotState.WORKING) }
        window.lifecycle.currentState = Lifecycle.State.CREATED
        run(100)
        assertEquals(0, run(1_000))
        window.lifecycle.currentState = Lifecycle.State.RESUMED
        assertTrue(run(500) > 0)
    }

    @Test
    fun allCopiesOfABotMoveAsOne() {
        var late by mutableStateOf(false)
        show {
            Row {
                Box(Modifier.padding(30.dp)) { Bot(BotState.THINKING) }
                if (late) Box(Modifier.padding(30.dp)) { Bot(BotState.THINKING) }
            }
        }
        run(1_700)
        late = true
        var before = pixels()
        repeat(6) {
            run(350)
            val all = pixels()
            val apart = all.indices.count { at -> at % 200 < 100 && all[at] != all[at + 100] }
            // A few round the other way at another place on the screen.
            assertTrue(apart < 10, "$apart pixels apart at step $it")
            assertTrue(all.indices.count { at -> all[at] != before[at] } > 100, "they moved")
            before = all
        }
    }

    @Test
    fun aFinishedBotCheersAndRests() {
        var state by mutableStateOf(BotState.WORKING)
        show { Box(Modifier.padding(40.dp)) { Bot(state) } }
        run(1_000)
        state = BotState.SUCCESS
        assertTrue(run(1_000) > 0)
        state = BotState.REST
        run(4_000)
        assertEquals(0, run(1_000), "it has come to rest")
        val after = pixels()
        scene!!.close()
        show { Box(Modifier.padding(40.dp)) { Bot(BotState.REST) } }
        assertEquals(pixels(), after, "and looks as it did before")
    }

    @Test
    fun aBotThatWaitsForLongHoldsStill() {
        show { Bot(BotState.WAITING) }
        assertTrue(run(1_000) > 0)
        run(12_000)
        assertEquals(0, run(1_000))
    }

    @Test
    fun withReduceMotionTheFaceFollowsTheStateAndNothingMoves() {
        var state by mutableStateOf(BotState.REST)
        show(reduceMotion = true) { Box(Modifier.padding(40.dp)) { Bot(state) } }
        val faces = BotState.entries.map {
            state = it
            run(100)
            assertEquals(0, run(1_000), "$it")
            pixels()
        }
        assertEquals(BotState.entries.size, faces.toSet().size, "each state has a face of its own")
        assertNotEquals(faces[0], faces[1])
    }

    /** How far up the bot in the half of the screen from [left] reaches while [millis] pass. */
    private fun highest(left: Int, millis: Int): Int {
        var top = 200
        repeat(millis / 32) {
            run(32)
            val map = scene!!.render(frame).toComposeImageBitmap().toPixelMap()
            for (y in 0 until top) if ((left until left + 100).any { map[it, y].red < 0.8f }) {
                top = y
                break
            }
        }
        return top
    }

    @Test
    fun onlyABotSeenComingToAQuestionHops() {
        fun top(news: Boolean): Int {
            var state by mutableStateOf(BotState.THINKING)
            scene?.close()
            show { Box(Modifier.padding(40.dp)) { BotFigure(BotDrawing(botTraits("b1"), BotShape.CAT, Color(0xFF14B8B0)), "b1", 40.dp, state, news = news) } }
            run(500)
            state = BotState.WAITING
            return highest(0, 1_200)
        }
        assertTrue(top(news = true) < top(news = false) - 1, "it hops")
    }

    @Test
    fun everyCopyOfABotShowsWhatItDoes() {
        lateinit var states: BotStates
        show {
            val scope = rememberCoroutineScope()
            states = remember { BotStates(scope) }
            CompositionLocalProvider(LocalBotStates provides states) {
                Row {
                    // As in the chat list, and as at the top of its chat.
                    Box(Modifier.padding(30.dp)) { BotAvatar("#14B8B0::shape_810", "b1", 40.dp, working = true, dot = false) }
                    Box(Modifier.padding(30.dp)) { BotAvatar("#14B8B0::shape_810", "b1", 40.dp) }
                }
            }
        }
        fun assertSame(what: String) {
            val all = pixels()
            assertTrue(all.indices.count { it % 200 < 100 && all[it] != all[it + 100] } < 10, what)
        }
        for (state in listOf(BotState.SEARCHING, BotState.READING, BotState.SLEEPING, BotState.WAITING)) {
            states.heard("chat", mapOf("b1" to state), news = true)
            run(400)
            assertSame("$state")
        }
        states.ended("b1", failed = false)
        run(400)
        assertSame("the cheer")
        states.heard("chat", emptyMap(), news = true)
    }
}
