package com.nadi2.client.ui

import androidx.compose.ui.graphics.Color
import com.nadi2.client.data.thread.ChatMember
import com.nadi2.client.ui.components.BotBody
import com.nadi2.client.ui.components.EyeInk
import com.nadi2.client.ui.components.botEyeInk
import com.nadi2.client.ui.components.botLook
import com.nadi2.client.ui.components.logoEyeInk
import com.nadi2.client.ui.components.lookWithColor
import com.nadi2.client.ui.theme.DarkColors
import com.nadi2.client.ui.theme.DesktopDarkColors
import com.nadi2.client.ui.theme.DesktopLightColors
import com.nadi2.client.ui.theme.LightColors
import com.nadi2.client.ui.theme.Nadi2Brand
import com.nadi2.client.ui.theme.contrastRatio
import com.nadi2.client.ui.theme.softBotColor
import com.nadi2.client.ui.theme.tokenColor
import com.nadi2.client.ui.theme.userBubbleColors
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The expected values were computed by the web app's own avatar code. */
class BotLookTest {
    private fun color(value: String) = tokenColor(value)

    /** How this app draws a stored colour: a calmer shade of it. */
    private fun drawn(value: String) = softBotColor(tokenColor(value))

    @Test
    fun aStoredShapeIsTheBody() {
        val look = botLook("#FF781C::shape_3", "b1")
        assertEquals(BotBody.Shape(3), look.body)
        assertEquals(drawn("#FF781C"), look.color)
        assertEquals(BotBody.Shape(3), botLook("#FF781C::shape_11", "b1").body, "past the eighth shape it starts again")
        assertEquals(BotBody.Shape(0), botLook("#123::shape_x", "b1").body, "an unreadable number is the first shape")
        assertEquals(BotBody.Shape(0), botLook("#123::shape_99999999999999999999", "b1").body)
        assertEquals(drawn("#A97EFE"), botLook("::shape_2", "b1").color)
    }

    @Test
    fun aColourAloneKeepsTheBodyOfTheId() {
        assertEquals(BotBody.Organic, botLook("#FF781C", "b1").body)
        assertEquals(BotBody.Logo, botLook("#FF781C", "b1", logo = true).body)
        assertEquals(BotBody.Shape(3), botLook("#FF781C::shape_3", "b1", logo = true).body, "a chosen shape wins over the set")
    }

    @Test
    fun earlierPaletteColoursShowAsTodays() {
        assertEquals(drawn("#A97EFE"), botLook("#8b5cf6", "b1").color)
        assertEquals(drawn("#FF781C"), botLook("#f97316::shape_3", "b1").color)
        assertEquals(drawn("#123456"), botLook("#123456", "b1").color)
        assertEquals(drawn("#00C972"), botLook("Emerald", "b1").color)
    }

    @Test
    fun aBotWithNoUsableColourGetsTheWebsColourForItsId() {
        assertEquals(drawn("#A97EFE"), botLook("nonsense", "clx9k2").color)
        assertEquals(drawn("#00C972"), botLook("nonsense", "bot-nadi-225").color)
        assertEquals(drawn("#FF3E51"), botLook("nonsense", "bot-writer-13").color)
        assertEquals(drawn("#94A3B8"), botLook("nonsense", "émoji 🙂").color)
        assertEquals(drawn("#A97EFE"), botLook(null, "bot-nadi-225").color, "no value at all is the default violet")
        assertEquals(drawn("#FF781C"), botLook(null, "bot-nadi-225", logo = true).color, "the logo picks its own")
    }

    @Test
    fun everyColourIsCalmedLikeYourVioletBubble() {
        val violet = softBotColor(color("#A97EFE"))
        val mockup = color("#8F6FD6")
        assertTrue(abs(violet.red - mockup.red) < 0.01f && abs(violet.green - mockup.green) < 0.01f && abs(violet.blue - mockup.blue) < 0.01f, "$violet")
        for (hex in Nadi2Brand.botColorValues - "#FFFFFF") {
            val (from, to) = color(hex) to softBotColor(color(hex))
            fun strength(c: Color) = maxOf(c.red, c.green, c.blue) - minOf(c.red, c.green, c.blue)
            assertTrue(strength(to) < strength(from), "$hex is calmer")
        }
        assertEquals(Color.White, softBotColor(Color.White), "a white bot stays white")
    }

    @Test
    fun theFormOffersTheWebsElevenColours() {
        assertEquals(
            listOf("#FFFFFF", "#A97EFE", "#00C972", "#FF781C", "#1CC3B0", "#2A92FE", "#FFAF38", "#A27952", "#FF3E51", "#FF5EB1", "#94A3B8"),
            Nadi2Brand.botColorValues,
        )
        assertTrue(Nadi2Brand.DEFAULT_BOT_COLOR in Nadi2Brand.botColorValues)
    }

    @Test
    fun eyesAreCutOutsUnlessTheBodyWouldFadeIntoThePage() {
        // Every colour on offer but white has eyes in the page's colour, in light and dark.
        for (hex in Nadi2Brand.botColorValues - "#FFFFFF") assertEquals(EyeInk.PAGE, botEyeInk(drawn(hex)), hex)
        assertEquals(EyeInk.DARK, botEyeInk(color("#FFFFFF")))
        assertEquals(EyeInk.LIGHT, botEyeInk(color("#101014")))
        assertEquals(color("#FFFFFF"), logoEyeInk(drawn("#FF781C")))
        assertEquals(color("#0B0B0F"), logoEyeInk(drawn("#FFAF38")))
    }

    @Test
    fun aNewColourKeepsTheShape() {
        assertEquals("#2A92FE::shape_3", lookWithColor("#FF781C::shape_3", "#2A92FE"))
        assertEquals("#2A92FE", lookWithColor("#FF781C", "#2A92FE"))
    }

    @Test
    fun yourBubblesTakeTheColourOfABotWithAShape() {
        val bubble = userBubbleColors(LightColors, "#f97316::shape_3", group = false)
        assertEquals(drawn("#FF781C"), bubble.background)
        assertEquals(LightColors.chatUser, userBubbleColors(LightColors, "data:image/png;base64,AA", group = false).background)
    }

    @Test
    fun aBotsNameKeepsItsColourAndReadsOnAGreyBubbleInEveryTheme() {
        for (colors in listOf(LightColors, DarkColors, DesktopLightColors, DesktopDarkColors)) for (hex in Nadi2Brand.botColorValues + "") {
            val name = peerNameColor(ChatMember("b1", "Otto", hex), colors)
            assertTrue(contrastRatio(name, colors.muted) >= 4.5, "$hex on ${colors.muted}")
            // One that reads as it is stays as the avatar has it.
            if (contrastRatio(drawn(hex.ifEmpty { "#A97EFE" }), colors.muted) >= 4.5) assertEquals(drawn(hex.ifEmpty { "#A97EFE" }), name, hex)
        }
    }
}
