package com.nadi2.client.ui

import androidx.compose.ui.graphics.Color
import com.nadi2.client.ui.theme.DarkColors
import com.nadi2.client.ui.theme.LightColors
import com.nadi2.client.ui.theme.contrastRatio
import com.nadi2.client.ui.theme.deepenForWhiteText
import com.nadi2.client.ui.theme.softBotColor
import com.nadi2.client.ui.theme.tokenColor
import com.nadi2.client.ui.theme.userBubbleColors
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BubbleColorsTest {
    private fun assertNear(expected: String, actual: Color) {
        val e = tokenColor(expected)
        fun c(v: Float) = (v * 255).roundToInt()
        val off = listOf(c(e.red) - c(actual.red), c(e.green) - c(actual.green), c(e.blue) - c(actual.blue)).maxOf { abs(it) }
        assertTrue(off <= 2, "expected about $expected, got $actual")
    }

    @Test
    fun lightBotColoursAreDeepenedUntilWhiteTextReads() {
        // The bubble colours measured in the design mockups.
        assertNear("#F16B00", deepenForWhiteText(tokenColor("#FF781C")))
        assertNear("#A67BFB", deepenForWhiteText(tokenColor("#A97EFE")))
        for (hex in listOf("#FF781C", "#A97EFE", "#3EC5A8", "#F5A13D")) {
            assertTrue(contrastRatio(deepenForWhiteText(tokenColor(hex)), Color.White) >= 3.0, hex)
        }
    }

    @Test
    fun darkEnoughBotColoursAreKept() {
        assertEquals(tokenColor("#2A92FE"), deepenForWhiteText(tokenColor("#2A92FE")))
        assertEquals(tokenColor("#A27952"), deepenForWhiteText(tokenColor("#A27952")))
    }

    @Test
    fun yourBubbleIsTheBotsColourInItsChatAndGreyInGroups() {
        val mine = userBubbleColors(LightColors, "#2A92FE", group = false)
        assertEquals(softBotColor(tokenColor("#2A92FE")), mine.background)
        assertEquals(Color.White, mine.foreground)
        val group = userBubbleColors(LightColors, "#2A92FE", group = true)
        assertEquals(LightColors.chatUser, group.background)
        assertEquals(LightColors.chatUserForeground, group.foreground)
        assertEquals(DarkColors.chatUser, userBubbleColors(DarkColors, null, group = false).background)
    }
}
