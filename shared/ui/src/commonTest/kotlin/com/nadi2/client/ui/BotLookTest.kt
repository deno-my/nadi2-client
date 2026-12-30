package com.nadi2.client.ui

import androidx.compose.ui.graphics.Color
import com.nadi2.client.data.thread.ChatMember
import com.nadi2.client.ui.bots.BotColor
import com.nadi2.client.ui.bots.BotShape
import com.nadi2.client.ui.bots.botTraits
import com.nadi2.client.ui.components.botLook
import com.nadi2.client.ui.components.logoEyeInk
import com.nadi2.client.ui.components.lookWithColor
import com.nadi2.client.ui.components.lookWithShape
import com.nadi2.client.ui.components.savedShape
import com.nadi2.client.ui.theme.DarkColors
import com.nadi2.client.ui.theme.DesktopLightColors
import com.nadi2.client.ui.theme.LightColors
import com.nadi2.client.ui.theme.contrastRatio
import com.nadi2.client.ui.theme.softBotColor
import com.nadi2.client.ui.theme.tokenColor
import com.nadi2.client.ui.theme.userBubbleColors
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The expected colours were computed by the web app's own avatar code. */
class BotLookTest {
    private val offered = BotColor.entries.map { it.hex }

    /** The colours offered before, which bots still have. */
    private val earlier = listOf("#FFFFFF", "#A97EFE", "#00C972", "#FF781C", "#1CC3B0", "#2A92FE", "#FFAF38", "#A27952", "#FF3E51", "#FF5EB1", "#94A3B8")

    private fun color(value: String) = tokenColor(value)

    /** How this app draws a stored colour: a calmer shade of it. */
    private fun drawn(value: String) = softBotColor(tokenColor(value))

    @Test
    fun aStoredShapeIsTheBody() {
        val look = botLook("#FF781C::shape_3", "b1")
        assertEquals(BotShape.PILL, look.shape)
        assertEquals(tokenColor("#FF781C"), look.body, "the body has the colour as it is saved")
        assertEquals(drawn("#FF781C"), look.color, "and what goes with it a calmer one")
        assertEquals(BotShape.CAT, botLook("#FF781C::shape_810", "b1").shape)
        assertEquals(BotShape.PILL, botLook("#FF781C::shape_11", "b1").shape, "any other number past the eighth starts again")
        assertEquals(BotShape.HEXAGON, botLook("#123::shape_x", "b1").shape, "an unreadable number is the first shape")
        assertEquals(BotShape.HEXAGON, botLook("#123::shape_99999999999999999999", "b1").shape)
        assertEquals(drawn("#A97EFE"), botLook("::shape_2", "b1").color)
    }

    @Test
    fun aColourAloneHasTheShapeOfTheId() {
        for (id in listOf("b1", "bot-nadi-225", "clx9k2")) assertEquals(botTraits(id).shape, botLook("#FF781C", id).shape)
        assertNull(botLook("#FF781C", "b1", logo = true).shape, "the logo's tile")
        assertEquals(BotShape.PILL, botLook("#FF781C::shape_3", "b1", logo = true).shape, "a chosen shape wins over the set")
    }

    @Test
    fun aBotTheWebAppDressedKeepsItsColour() {
        assertEquals(tokenColor("#FF781C"), botLook("#FF781C::wear_mail.none.pilot", "b1").body)
        assertEquals(botTraits("b1").shape, botLook("#FF781C::wear_mail.none.pilot", "b1").shape)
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
        for (hex in offered - BotColor.MILK.hex - BotColor.INK.hex) {
            val (from, to) = color(hex) to softBotColor(color(hex))
            fun strength(c: Color) = maxOf(c.red, c.green, c.blue) - minOf(c.red, c.green, c.blue)
            assertTrue(strength(to) < strength(from), "$hex is calmer")
        }
        assertEquals(Color.White, softBotColor(Color.White), "a white bot stays white")
    }

    @Test
    fun theLogosEyesReadOnItsTile() {
        assertEquals(color("#FFFFFF"), logoEyeInk(drawn("#FF781C")))
        assertEquals(color("#0B0B0F"), logoEyeInk(drawn("#FFAF38")))
    }

    @Test
    fun aNewColourKeepsTheShapeNumberToTheDigit() {
        for (number in listOf("3", "11", "810", "007", "4294967296", "99999999999999999999")) {
            assertEquals("#2A92FE::shape_$number", lookWithColor("#FF781C::shape_$number", "#2A92FE"))
        }
        assertEquals("#2A92FE", lookWithColor("#FF781C", "#2A92FE"))
        assertEquals("#2A92FE::wear_mail.none.pilot", lookWithColor("#FF781C::wear_mail.none.pilot", "#2A92FE"))
    }

    @Test
    fun aNewShapeKeepsTheColour() {
        assertEquals("#FF781C::shape_810", lookWithShape("#FF781C", BotShape.CAT))
        assertEquals("#FF781C::shape_5", lookWithShape("#FF781C::shape_810", BotShape.CIRCLE))
        assertEquals("#00C972::shape_810", lookWithShape("Emerald", BotShape.CAT), "the server takes no name with a shape")
        for (shape in BotShape.entries) assertEquals(shape, savedShape(lookWithShape("#FF781C", shape)))
        assertEquals("#FF781C::shape_11", lookWithShape("#FF781C::shape_11", BotShape.PILL), "it has that shape already")
    }

    @Test
    fun yourBubblesTakeTheColourOfABotWithAShape() {
        val bubble = userBubbleColors(LightColors, "#f97316::shape_3", group = false)
        assertEquals(drawn("#FF781C"), bubble.background)
        assertEquals(LightColors.chatUser, userBubbleColors(LightColors, "data:image/png;base64,AA", group = false).background)
    }

    @Test
    fun aBotsNameKeepsItsColourAndReadsOnAGreyBubbleInEveryTheme() {
        for (colors in listOf(LightColors, DarkColors, DesktopLightColors)) for (hex in offered + earlier + "") {
            val name = peerNameColor(ChatMember("b1", "Otto", hex), colors)
            assertTrue(contrastRatio(name, colors.muted) >= 4.5, "$hex on ${colors.muted}")
            // One that reads as it is stays as the avatar has it.
            if (contrastRatio(drawn(hex.ifEmpty { "#A97EFE" }), colors.muted) >= 4.5) assertEquals(drawn(hex.ifEmpty { "#A97EFE" }), name, hex)
        }
    }
}
