package com.nadi2.client.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.nadi2.client.ui.bots.BotColor
import com.nadi2.client.ui.theme.DarkColors
import com.nadi2.client.ui.theme.DarkInk
import com.nadi2.client.ui.theme.DesktopLightColors
import com.nadi2.client.ui.theme.LightColors
import com.nadi2.client.ui.theme.contrastRatio
import com.nadi2.client.ui.theme.deepenForWhiteText
import com.nadi2.client.ui.theme.inkOn
import com.nadi2.client.ui.theme.softBotColor
import com.nadi2.client.ui.theme.tokenColor
import com.nadi2.client.ui.theme.userBubbleColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BubbleColorsTest {
    @Test
    fun lightBotColoursAreDeepenedUntilWhiteTextReads() {
        for (hex in listOf("#FF781C", "#A97EFE", "#3EC5A8", "#F5A13D")) {
            assertTrue(contrastRatio(deepenForWhiteText(tokenColor(hex)), Color.White) >= 4.5, hex)
        }
    }

    @Test
    fun darkEnoughBotColoursAreKept() {
        assertEquals(tokenColor("#8D6E63"), deepenForWhiteText(tokenColor("#8D6E63")))
        assertEquals(tokenColor("#0C64C1"), deepenForWhiteText(tokenColor("#0C64C1")))
    }

    @Test
    fun yourBubbleIsTheBotsColourInItsChatAndGreyInGroups() {
        val mine = userBubbleColors(LightColors, "#2A92FE", group = false)
        assertEquals(deepenForWhiteText(softBotColor(tokenColor("#2A92FE"))), mine.background)
        assertEquals(Color.White, mine.foreground)
        val group = userBubbleColors(LightColors, "#2A92FE", group = true)
        assertEquals(LightColors.chatUser, group.background)
        assertEquals(LightColors.chatUserForeground, group.foreground)
        assertEquals(DarkColors.chatUser, userBubbleColors(DarkColors, null, group = false).background)
    }

    /** Today's and the earlier value of each palette colour, whether its words are near-black, and whether its fill is the avatar's own. */
    private class Expected(val name: String, val hex: String, val previous: String, val dark: Boolean, val kept: Boolean = true)

    private val palette = listOf(
        Expected("violet", "#A97EFE", "#8B5CF6", dark = false, kept = false),
        Expected("green", "#00C972", "#10B981", dark = true),
        Expected("orange", "#FF781C", "#F97316", dark = true),
        Expected("cyan", "#1CC3B0", "#06B6D4", dark = true),
        Expected("blue", "#2A92FE", "#3B82F6", dark = false, kept = false),
        Expected("yellow", "#FFAF38", "#EAB308", dark = true),
        Expected("brown", "#A27952", "#8D6E63", dark = false),
        Expected("red", "#FF3E51", "#EF4444", dark = false),
        Expected("magenta", "#FF5EB1", "#EC4899", dark = false, kept = false),
        Expected("gray", "#94A3B8", "#64748B", dark = true),
    )

    @Test
    fun yourWordsReadOnEveryBotColour() {
        for (colors in palettes) for (each in palette) for (stored in listOf(each.hex, each.previous, each.name, each.hex + "::shape_3")) {
            val bubble = userBubbleColors(colors, stored, group = false)
            assertEquals(if (each.dark) DarkInk else Color.White, bubble.foreground, "$stored text")
            assertTrue(contrastRatio(bubble.background, bubble.foreground) >= 4.5, "$stored: ${contrastRatio(bubble.background, bubble.foreground)}")
            assertEquals(each.kept, bubble.background == softBotColor(tokenColor(each.hex)), "$stored fill")
            // Selected and found words read at least as well.
            val lit = bubble.highlight!!.compositeOver(bubble.background)
            assertTrue(contrastRatio(lit, bubble.foreground) >= contrastRatio(bubble.background, bubble.foreground), "$stored selected")
        }
    }

    @Test
    fun yourWordsReadOnEveryColourOnOffer() {
        for (colors in palettes) for (color in BotColor.entries) {
            val bubble = userBubbleColors(colors, color.hex, group = false)
            assertTrue(contrastRatio(bubble.background, bubble.foreground) >= 4.5, "$color: ${contrastRatio(bubble.background, bubble.foreground)}")
            val lit = bubble.highlight?.compositeOver(bubble.background) ?: continue
            assertTrue(contrastRatio(lit, bubble.foreground) >= contrastRatio(bubble.background, bubble.foreground), "$color selected")
        }
    }

    @Test
    fun yourWordsReadOnAnyOtherColourToo() {
        val steps = listOf("00", "33", "66", "99", "CC", "FF")
        for (r in steps) for (g in steps) for (b in steps) {
            val bubble = userBubbleColors(LightColors, "#$r$g$b", group = false)
            assertTrue(contrastRatio(bubble.background, bubble.foreground) >= 4.5, "#$r$g$b")
        }
    }

    @Test
    fun theNeutralBubbleReadsInEveryPalette() {
        for (colors in palettes) for (bubble in listOf(userBubbleColors(colors, "#FFFFFF", group = false), userBubbleColors(colors, "#FF781C", group = true), userBubbleColors(colors, "data:image/png;base64,AA", group = false))) {
            assertEquals(colors.chatUser, bubble.background)
            assertTrue(contrastRatio(bubble.background, bubble.foreground) >= 4.5)
        }
    }

    @Test
    fun wordsOnOtherFillsRead() {
        for (colors in palettes) {
            assertTrue(contrastRatio(colors.destructiveFill, colors.destructiveForeground) >= 4.5)
            assertTrue(contrastRatio(colors.unread, Color.White) >= 4.5)
            assertTrue(contrastRatio(colors.menuHighlight, Color.White) >= 4.5)
            assertTrue(contrastRatio(colors.primary, colors.primaryForeground) >= 4.5)
            assertTrue(contrastRatio(colors.link, colors.background) >= 4.5)
            // A tick, not words.
            assertTrue(contrastRatio(colors.successFill, Color.White) >= 3)
            // What a chat's row shows when it is swiped.
            for (fill in listOf(colors.successFill, colors.unread, colors.destructive, colors.mutedForeground) + listOf("#F5A03C", "#6A6BF5", "#7C818A").map(::tokenColor)) assertTrue(contrastRatio(fill, inkOn(fill)) >= 4.5, "$fill")
        }
    }

    private companion object {
        val palettes = listOf(LightColors, DarkColors, DesktopLightColors)
    }
}
