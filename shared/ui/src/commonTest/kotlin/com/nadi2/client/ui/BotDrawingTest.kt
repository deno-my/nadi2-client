package com.nadi2.client.ui

import androidx.compose.ui.graphics.Color
import com.nadi2.client.ui.bots.BOT_CANVAS
import com.nadi2.client.ui.bots.BOT_MARGIN
import com.nadi2.client.ui.bots.Attention
import com.nadi2.client.ui.bots.BotColor
import com.nadi2.client.ui.bots.BotEyes
import com.nadi2.client.ui.bots.BotFrame
import com.nadi2.client.ui.bots.BotPuppet
import com.nadi2.client.ui.bots.BotShape
import com.nadi2.client.ui.bots.BotState
import com.nadi2.client.ui.bots.BotTones
import com.nadi2.client.ui.bots.botTraits
import com.nadi2.client.ui.bots.moldOf
import com.nadi2.client.ui.bots.tonesOf
import com.nadi2.client.ui.theme.tokenColor
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The numbers under the drawn bots. What is expected was worked out by upstream's own code. */
class BotDrawingTest {
    private class Known(val id: String, val shape: BotShape, val eyes: BotEyes, val gap: Double, val side: Double, val phase: Double)

    private val known = listOf(
        Known("", BotShape.PILL, BotEyes.TALL, 1.1243, -0.5865, 0.6355),
        Known("bot-1", BotShape.STAR, BotEyes.PILL, 0.9739, -0.4281, 0.1563),
        Known("clx9k2", BotShape.PEBBLE, BotEyes.TALL, 1.0127, 0.7016, 0.6523),
        Known("bot-nadi-225", BotShape.CLOUD, BotEyes.BIG, 1.1569, -0.4437, 0.4835),
        Known("bot-writer-13", BotShape.SQUIRCLE, BotEyes.BLOCK, 0.9783, -0.8289, 0.0747),
        Known("c0m3x9abcdefghijklmnopqrs", BotShape.DIAMOND, BotEyes.TALL, 1.1241, -0.7131, 0.1544),
    )

    private fun near(expected: Double, actual: Double, what: String) = assertTrue(abs(expected - actual) < 0.0002, "$what: $actual, not $expected")

    @Test
    fun anIdPicksTheSameLookOnEveryDevice() {
        for (each in known) {
            val traits = botTraits(each.id)
            assertEquals(each.shape, traits.shape, each.id)
            assertEquals(each.eyes, traits.eyes, each.id)
            near(each.gap, traits.gap, each.id)
            near(each.side, traits.side, each.id)
            near(each.phase, traits.phase, each.id)
        }
    }

    @Test
    fun everyShapeAndAllEyesComeOutOfSomeId() {
        val picked = (0 until 2_000).map { botTraits("bot-$it") }
        assertEquals(BotShape.entries.toSet(), picked.map { it.shape }.toSet())
        assertEquals(BotEyes.entries.toSet(), picked.map { it.eyes }.toSet())
    }

    @Test
    fun theEightOldNumbersAndTheTenNewOnesAreShapes() {
        val old = listOf(BotShape.HEXAGON, BotShape.TRIANGLE, BotShape.SQUIRCLE, BotShape.PILL, BotShape.PEBBLE, BotShape.CIRCLE, BotShape.DROP, BotShape.CLOUD)
        old.forEachIndexed { number, shape -> assertEquals(shape, BotShape.of(number.toLong())) }
        val new = mapOf(
            808L to BotShape.DIAMOND, 810L to BotShape.CAT, 811L to BotShape.GHOST, 813L to BotShape.EGG, 814L to BotShape.HEART,
            815L to BotShape.FLOWER, 816L to BotShape.STAR, 819L to BotShape.BUNNY, 821L to BotShape.BEAR, 823L to BotShape.CLOVER,
        )
        for ((number, shape) in new) {
            assertEquals(shape, BotShape.of(number))
            assertEquals(number.toInt(), shape.code)
        }
        // Any other number is what the other apps draw, also those between the new ones and the ones first proposed.
        for (number in (8L..2_000L).filter { it !in new } + listOf(1_608L, 80_810L, 9_007_199_254_740_991L)) {
            assertEquals(old[(number % 8).toInt()], BotShape.of(number), "$number")
        }
        assertEquals(BotShape.entries.size, BotShape.entries.map { it.code }.toSet().size)
    }

    @Test
    fun everyShapeIsMeasuredAsUpstreamMeasuresIt() {
        val expected = mapOf(
            BotShape.CIRCLE to listOf(40.0, 0.0, 0.0, 40.0, 0.0, 0.0, 39.9619, 40.0, 40.0, 40.0),
            BotShape.SQUIRCLE to listOf(40.0, 0.0, 0.0, 36.5211, 0.0, 0.0, 36.521, 36.5211, 36.5211, 38.6572),
            BotShape.PEBBLE to listOf(40.0, -0.82, -1.2571, 39.411, 3.0, 2.0, 37.2333, 42.8512, 39.411, 37.1662),
            BotShape.PILL to listOf(38.5259, 0.0, 0.0, 29.3646, 0.0, 0.0, 29.3617, 46.0, 29.3617, 44.44),
            BotShape.EGG to listOf(40.0, 0.0, 0.0, 43.7731, 0.0, 6.25, 37.4747, 36.9951, 43.7731, 34.9951),
            BotShape.DROP to listOf(38.5749, 0.0, -2.3182, 48.3182, 0.0, 11.0, 36.4837, 34.9262, 48.3182, 31.6991),
            BotShape.TRIANGLE to listOf(39.8128, 0.0, 9.9029, 32.316, 0.0, 0.0, 32.316, 37.1013, 32.316, 32.8025),
            BotShape.DIAMOND to listOf(40.0, 0.0, 0.0, 45.8453, 0.0, 0.0, 36.0831, 45.8453, 45.8453, 39.6724),
            BotShape.HEXAGON to listOf(40.0, 0.0, 0.0, 41.6726, 0.0, 0.0, 38.6546, 38.6549, 41.6726, 40.6091),
            BotShape.STAR to listOf(38.9699, 0.0, 3.7398, 40.4394, 0.0, 0.0, 31.7675, 36.6173, 31.7675, 47.7891),
            BotShape.FLOWER to listOf(40.0, 0.0, 0.0, 42.6599, 0.0, 0.0, 36.421, 42.6599, 42.6599, 36.4557),
            BotShape.CLOVER to listOf(40.0, 0.0, 0.0, 37.8554, 0.0, 0.0, 31.483, 31.483, 31.483, 39.8427),
            BotShape.HEART to listOf(40.0, 0.0, -0.5788, 40.7398, 0.0, -2.5, 31.9244, 41.4163, 40.7398, 47.9741),
            BotShape.CLOUD to listOf(37.8363, 0.0193, 2.2215, 30.0431, -7.25, 0.0, 29.2688, 39.9429, 29.2842, 37.7458),
            BotShape.GHOST to listOf(40.0, 0.0, -1.3677, 44.3058, 0.0, 0.0, 33.2564, 33.2564, 44.3058, 35.1698),
            BotShape.CAT to listOf(40.0, 0.0, -1.2354, 41.8531, 0.0, 5.0, 36.7424, 38.493, 41.8531, 40.8353),
            BotShape.BEAR to listOf(40.0, 0.0, -1.8207, 41.8377, 0.0, 5.25, 36.5431, 36.2703, 41.8377, 36.844),
            BotShape.BUNNY to listOf(38.4577, 0.0, 0.0006, 45.9994, 0.0, 12.5, 33.109, 30.8033, 45.9994, 28.8711),
        )
        assertEquals(BotShape.entries.toSet(), expected.keys)
        for ((shape, numbers) in expected) moldOf(shape).run {
            listOf(size, shiftX, shiftY, floor, faceX, faceY, room, radii[0], radii[18], radii[40]).forEachIndexed { i, value -> near(numbers[i], value, "$shape $i") }
        }
    }

    /** What upstream's code makes of each colour once it is given this app's palest and darkest edge. */
    @Test
    fun everyColourHasItsLightAndShade() {
        val expected = mapOf(
            BotColor.TANGERINE to "#fdb37e #ff7f32 #e24e22 #ffcca4 #c81c20 #270c0e",
            BotColor.HONEY to "#fedf7e #ffc02e #e4950e #f1d679 #cb760d #250f02",
            BotColor.LIME to "#d6ed58 #a5dc3a #56c027 #d4e272 #08a540 #021c0d",
            BotColor.LEAF to "#8be37b #3ecb6b #1ba370 #acec98 #0f8468 #001b16",
            BotColor.MINT to "#9ff8c9 #6fe3bd #0fc1ab #a7e9c2 #15a09a #001b1c",
            BotColor.TEAL to "#65d6c2 #14b8b0 #039198 #97ebd7 #127280 #001a21",
            BotColor.SKY to "#86d4fd #45b6ff #388ce6 #a6e1fe #366bd0 #0e142a",
            BotColor.COBALT to "#60a2fc #3b6cff #4834e0 #9dc7fc #4500b5 #141229",
            BotColor.GRAPE to "#b38afc #8457ff #5e29e6 #d1b8fc #4810b8 #141229",
            BotColor.LILAC to "#dbc2fe #b9a2ff #8a83e5 #e3ccfd #7066cb #141229",
            BotColor.BUBBLEGUM to "#feb4cb #ff7cc0 #d357b5 #ffc5d5 #af39ac #1f0e22",
            BotColor.ROSE to "#fca0a4 #ff5c86 #d72a7f #fdc8c7 #ad1378 #230d1d",
            BotColor.CHERRY to "#fc8a75 #f43f4b #c6104e #febdad #970f4c #250c17",
            BotColor.PEACH to "#fdceb8 #ffa78c #df7f76 #fdcbb1 #c46067 #270c12",
            BotColor.MILK to "#f2efe5 #f4eee4 #d2c9c0 #dad7d0 #b7ada4 #260f02",
            BotColor.INK to "#595e6a #2b2e3a #2d2d3a #888e97 #343442 #ffffff",
        )
        assertEquals(BotColor.entries.toSet(), expected.keys)
        for ((color, tones) in expected) assertEquals(tones, tonesOf(tokenColor(color.hex)).text(), color.name)
    }

    @Test
    fun onADarkPageOnlyInkLooksDifferent() {
        for (color in BotColor.entries - BotColor.INK) assertEquals(tonesOf(tokenColor(color.hex)), tonesOf(tokenColor(color.hex), onDark = true), color.name)
        assertEquals("#595e6a #2b2e3a #2d2d3a #888e97 #616171 #ffffff", tonesOf(tokenColor(BotColor.INK.hex), onDark = true).text())
    }

    @Test
    fun coloursThatAreNearlyTheSameStayNearlyTheSameOnADarkPage() {
        val greys = (0x10..0x90).map { tonesOf(Color(it, it, it), onDark = true).dark.red }
        for ((darker, lighter) in greys.zipWithNext()) assertTrue(abs(darker - lighter) < 0.03, "$darker beside $lighter")
    }

    private fun BotTones.text() = listOf(lit, base, deep, rim, dark, ink).joinToString(" ", transform = ::hex)

    private fun hex(color: Color) = "#" + listOf(color.red, color.green, color.blue).joinToString("") { (it * 255 + 0.5f).toInt().toString(16).padStart(2, '0') }

    private fun puppet(state: BotState, id: String = "bot-1", shape: BotShape = BotShape.CIRCLE) = BotPuppet(botTraits(id), moldOf(shape), state)

    /** Runs a bot for [seconds] at 30 frames a second. False once it asks for no more frames. */
    private fun BotPuppet.run(seconds: Double, each: () -> Unit = {}): Boolean {
        var moving = true
        repeat((seconds * 30).toInt()) {
            moving = advance(1.0 / 30)
            each()
        }
        return moving
    }

    @Test
    fun aRestingBotNeedsNoFrames() {
        for (shape in BotShape.entries) assertFalse(puppet(BotState.REST, shape = shape).advance(1.0 / 30), "$shape")
    }

    @Test
    fun aBotComesToRestAfterEveryState() {
        for (state in BotState.entries) for (shape in listOf(BotShape.CIRCLE, BotShape.SQUIRCLE)) {
            val bot = puppet(state, shape = shape)
            bot.run(3.3)
            bot.direct(BotState.REST)
            assertFalse(bot.run(6.0), "$state $shape")
        }
    }

    @Test
    fun whatCanLastForHoursStopsMovingButKeepsItsFace() {
        for (state in listOf(BotState.WAITING, BotState.SLEEPING)) {
            val bot = puppet(BotState.WORKING)
            bot.direct(state)
            assertTrue(bot.run(2.0), "$state moves at first")
            assertFalse(bot.run(25.0), "$state holds still later")
            assertEquals(state, bot.state)
        }
        assertTrue(puppet(BotState.WORKING).run(200.0), "a bot at work goes on")
    }

    @Test
    fun aWaitingBotHopsOnce() {
        val bot = puppet(BotState.WORKING)
        bot.run(2.0)
        val hops = jumps(bot) { bot.direct(BotState.WAITING) }
        assertEquals(1, hops)
        // One that is first seen waiting has begun to wait before.
        assertEquals(0, jumps(puppet(BotState.WAITING)) {})
    }

    /** How many times the bot leaves the ground by more than a landing's bounce in the next 20 seconds. */
    private fun jumps(bot: BotPuppet, before: () -> Unit): Int {
        before()
        var count = 0
        var up = false
        val frame = BotFrame()
        bot.run(20.0) {
            bot.draw(frame, small = true)
            if (frame.y < -5 && !up) count++
            up = frame.y < -5
        }
        return count
    }

    @Test
    fun aBotOnALongJobTakesABreakNowAndThenAndNotInStepWithOthers() {
        val breaks = (1..12).map { index ->
            val bot = puppet(BotState.THINKING, id = "bot-$index")
            var second = 0.0
            val at = mutableListOf<Double>()
            var resting = 0.0
            bot.run(600.0) {
                second += 1.0 / 30
                if (bot.isOnBreak && second > resting) {
                    at += second
                    resting = second + 5
                }
            }
            at
        }
        for (own in breaks) {
            assertTrue(own.size in 6..15, "$own")
            assertTrue(own.first() >= BotPuppet.SHORTEST_WAIT, "$own")
            assertTrue(own.zipWithNext { a, b -> b - a }.all { it >= BotPuppet.SHORTEST_WAIT - 1 }, "$own")
        }
        val first = breaks.map { it.first().toInt() }
        assertTrue(first.toSet().size >= 9, "$first")
    }

    @Test
    fun aStepOfTheSameJobDoesNotStartItsClockAgain() {
        val bot = puppet(BotState.THINKING)
        var breaks = 0
        repeat(60) { round ->
            bot.direct(if (round % 2 == 0) BotState.READING else BotState.WRITING)
            var seen = false
            bot.run(5.0) { seen = seen || bot.isOnBreak }
            if (seen) breaks++
        }
        assertTrue(breaks >= 3, "$breaks breaks in five minutes")
    }

    @Test
    fun nothingEverLeavesTheRoomABotIsGiven() {
        val frame = BotFrame()
        for (state in BotState.entries) for (shape in BotShape.entries) {
            val bot = puppet(BotState.REST, shape = shape)
            bot.direct(state)
            bot.run(6.0) {
                bot.draw(frame, small = false)
                val xs = frame.skin.filterIndexed { i, _ -> i % 2 == 0 }.map { it + frame.x }
                val ys = frame.skin.filterIndexed { i, _ -> i % 2 == 1 }.map { it + frame.y }
                assertTrue(xs.min() > -BOT_MARGIN && xs.max() < BOT_CANVAS + BOT_MARGIN && ys.min() > -BOT_MARGIN && ys.max() < BOT_CANVAS + BOT_MARGIN, "$shape $state")
                assertTrue(frame.eyes.all { eye -> eye.all { it.isFinite() } }, "$shape $state eyes")
            }
        }
    }

    @Test
    fun aBotAtRestStaysInItsOwnBoxAsPicturesOutsideTheAppAreCutThere() {
        val frame = BotFrame()
        for (shape in BotShape.entries) {
            BotPuppet.drawStill(frame, botTraits("b1"), moldOf(shape), BotState.REST, small = true)
            assertTrue(frame.skin.all { it in 0.0..BOT_CANVAS.toDouble() }, "$shape ${frame.skin.min()} ${frame.skin.max()}")
        }
    }

    @Test
    fun aBotTurnsToThePointerAndBack() {
        val bot = puppet(BotState.REST)
        val frame = BotFrame()
        fun middle(): Double {
            bot.draw(frame, small = true)
            return (frame.eyes[0].filterIndexed { i, _ -> i % 2 == 0 } + frame.eyes[1].filterIndexed { i, _ -> i % 2 == 0 }).average() + frame.x
        }
        val front = middle()
        bot.attention = Attention.toward(44.0, across = 200.0, down = 0.0)
        assertFalse(bot.run(4.0), "it holds still while the pointer does")
        assertTrue(middle() > front + 5, "it looks right")
        bot.attention = null
        assertFalse(bot.run(4.0))
        assertTrue(abs(middle() - front) < 0.2)
    }
}
