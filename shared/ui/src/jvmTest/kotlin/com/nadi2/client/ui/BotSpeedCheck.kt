package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.bots.BotColor
import com.nadi2.client.ui.bots.BotFrame
import com.nadi2.client.ui.bots.BotPainter
import com.nadi2.client.ui.bots.BotPuppet
import com.nadi2.client.ui.bots.BotShape
import com.nadi2.client.ui.bots.BotState
import com.nadi2.client.ui.bots.botTraits
import com.nadi2.client.ui.bots.moldOf
import com.nadi2.client.ui.bots.tonesOf
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ChatRowItem
import com.nadi2.client.ui.components.LocalAvatarClock
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.tokenColor
import java.io.File
import java.lang.management.ManagementFactory
import java.util.concurrent.Executor
import javax.swing.SwingUtilities
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.withContext

/*
 * Measures what bots cost in a chat list of 100, 10 of them at work. Not a test: run it by hand,
 * with nothing else busy. `window` as its first argument measures in a real window, with the graphics
 * card; else it draws in memory. It counts processor time, so other programs change it little.
 */

private const val BOTS = 100

private enum class Drawing { NONE, BOTS }

@Composable
private fun Bot(drawing: Drawing, index: Int, phone: Boolean, working: Boolean) {
    val id = "speed-$index"
    val size = if (phone) 52.dp else 36.dp
    val color = BotColor.entries[index % BotColor.entries.size].hex
    if (drawing == Drawing.BOTS) BotAvatar(color, id, size, working = working)
}

/** 100 chats. [together] puts the ones at work at the top, where all of them show; else every tenth is. */
@Composable
private fun Chats(drawing: Drawing, list: LazyListState, phone: Boolean, working: Int, together: Boolean) {
    Nadi2Theme(darkTheme = false, formFactor = if (phone) Nadi2FormFactor.TOUCH else Nadi2FormFactor.DESKTOP) {
        LazyColumn(Modifier.fillMaxSize().background(Nadi2Theme.colors.background), list) {
            items(BOTS) { index ->
                val atWork = if (together) index < working else working > 0 && index % (BOTS / working) == 3
                ChatRowItem("Bot $index", "The last message of this chat", "09:41", unread = false, working = atWork) { Bot(drawing, index, phone, atWork) }
            }
        }
    }
}

private val threads = ManagementFactory.getThreadMXBean()
private val process = ManagementFactory.getOperatingSystemMXBean() as com.sun.management.OperatingSystemMXBean

private fun List<Double>.told(): String = sorted().let { "mean %.2f ms, middle %.2f, 95th %.2f, most %.2f".format(average(), it[size / 2], it[size * 95 / 100], it.last()) }

@OptIn(ExperimentalCoroutinesApi::class)
private fun inMemory(drawing: Drawing, phone: Boolean) {
    val scheduler = TestCoroutineScheduler()
    var now = 1_000_000L
    val list = LazyListState()
    val density = Density(if (phone) 3f else 2f)
    var drawn = 0
    fun run(working: Int, together: Boolean, use: (step: () -> Unit) -> Unit) {
        val scene = ImageComposeScene(if (phone) 1179 else 640, if (phone) 2400 else 1600, density, coroutineContext = UnconfinedTestDispatcher(scheduler)) {
            CompositionLocalProvider(LocalAvatarClock provides { now }) { Chats(drawing, list, phone, working, together) }
        }
        var frame = 0L
        use {
            now += 16
            frame += 16_000_000
            scheduler.advanceTimeBy(16)
            scheduler.runCurrent()
            if (scene.hasInvalidations()) {
                scene.render(frame)
                drawn++
            }
        }
        scene.close()
    }
    fun cost(step: () -> Unit): Double {
        val before = threads.currentThreadCpuTime
        step()
        return (threads.currentThreadCpuTime - before) / 1e6
    }
    val name = "$drawing ${if (phone) "phone" else "mac"}"
    run(working = 10, together = false) { step ->
        repeat(30) { step() }
        fun scroll(by: Float) = List(220) { cost { runBlocking { list.scrollToPosition(by) }; step() } }
        println("$name scroll, first time: ${scroll(45f).told()}")
        scroll(-45f)
        println("$name scroll, again: ${scroll(45f).told()}")
    }
    runBlocking { list.scrollToItem(0) }
    run(working = 10, together = true) { step ->
        repeat(120) { step() }
        drawn = 0
        val costs = List(360) { cost(step) }
        println("$name 10 at work in view: ${"%.2f".format(costs.sum() / 5.76)} ms each second, $drawn of 360 refreshes")
    }
    run(working = 0, together = true) { step ->
        repeat(60) { step() }
        drawn = 0
        repeat(360) { step() }
        println("$name all at rest: $drawn of 360 refreshes")
    }
}

/** Only the painting of [BOTS] bots that all move, each in another shape, colour and moment of its work. */
private fun crowd(size: Int, small: Boolean) {
    val side = size * 2
    val columns = 10
    val picture = ImageBitmap(columns * side, BOTS / columns * side)
    val canvas = Canvas(picture)
    val bots = List(BOTS) { index ->
        val shape = BotShape.entries[index % BotShape.entries.size]
        val traits = botTraits("speed-$index")
        val puppet = BotPuppet(traits, moldOf(shape), BotState.WORKING)
        repeat(index) { puppet.advance(0.1) }
        puppet to BotPainter(tonesOf(tokenColor(BotColor.entries[index % BotColor.entries.size].hex)), small)
    }
    val frame = BotFrame()
    fun step() {
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, canvas, Size(picture.width.toFloat(), picture.height.toFloat())) {
            drawRect(Color.White)
            bots.forEachIndexed { index, (puppet, painter) ->
                puppet.advance(1 / 30.0)
                puppet.draw(frame, small)
                translate(index % columns * side.toFloat(), index / columns * side.toFloat()) { with(painter) { paint(frame, side.toFloat()) } }
            }
        }
    }
    repeat(40) { step() }
    val costs = List(60) {
        val before = threads.currentThreadCpuTime
        step()
        (threads.currentThreadCpuTime - before) / 1e6
    }
    println("$BOTS moving bots of $size points, a frame: ${costs.told()}")
}

private suspend fun LazyListState.scrollToPosition(by: Float) {
    dispatchRawDelta(by)
}

private suspend fun inWindow(out: (String) -> Unit) = withContext(Executor { SwingUtilities.invokeLater(it) }.asCoroutineDispatcher()) {
    // The first rounds warm everything up and are not told.
    for (round in 0..2) for (drawing in Drawing.entries) for (kind in listOf("scroll", "10 at work in view", "all at rest")) {
        val list = LazyListState()
        val window = ComposeWindow()
        window.setSize(420, 900)
        window.isAlwaysOnTop = true
        window.setContent {
            Chats(drawing, list, phone = false, working = if (kind == "all at rest") 0 else 10, together = kind != "scroll")
        }
        window.isVisible = true
        delay(700)
        val processor = process.processCpuTime
        val began = System.nanoTime()
        var frames = 0
        val gaps = mutableListOf<Double>()
        if (kind == "scroll") {
            var last = 0L
            withContext(window.frames()) {
                repeat(240) { index ->
                    withFrameNanos { at ->
                        if (last != 0L) gaps += (at - last) / 1e6
                        last = at
                        list.dispatchRawDelta(if (index < 120) 40f else -40f)
                        frames++
                    }
                }
            }
        } else {
            delay(2_000)
        }
        val seconds = (System.nanoTime() - began) / 1e9
        val used = (process.processCpuTime - processor) / 1e6
        if (round > 0) {
            out("window $drawing $kind: ${"%.1f".format(used / seconds)} ms of processor each second" +
                if (frames > 0) ", ${"%.2f".format(used / frames)} ms a frame, ${"%.0f".format(frames / seconds)} frames a second, gaps ${gaps.told()}" else "")
        }
        window.dispose()
    }
}

private fun ComposeWindow.frames() = androidx.compose.runtime.BroadcastFrameClock().also { clock ->
    val timer = javax.swing.Timer(16) { clock.sendFrame(System.nanoTime()) }
    timer.start()
    addWindowListener(object : java.awt.event.WindowAdapter() {
        override fun windowClosed(e: java.awt.event.WindowEvent?) = timer.stop()
    })
}

fun main(args: Array<String>) {
    // A scene brings the graphics with it, which pictures drawn without one need too.
    ImageComposeScene(1, 1) {}.close()
    if (args.firstOrNull() == "crowd") {
        // The first round warms everything up.
        for (round in 0..2) {
            println("round $round")
            crowd(size = 44, small = true)
            crowd(size = 92, small = false)
        }
        return
    }
    if (args.firstOrNull() == "window") {
        val file = File(args[1])
        file.writeText("")
        runBlocking { inWindow { file.appendText(it + "\n") } }
        file.appendText("DONE\n")
        System.exit(0)
    }
    // Once unmeasured, so that all of them run compiled code.
    val out = System.out
    System.setOut(java.io.PrintStream(java.io.OutputStream.nullOutputStream()))
    for (drawing in Drawing.entries) inMemory(drawing, phone = false)
    System.setOut(out)
    crowd(size = 44, small = true)
    crowd(size = 92, small = false)
    for (phone in listOf(false, true)) for (drawing in Drawing.entries) inMemory(drawing, phone)
}
