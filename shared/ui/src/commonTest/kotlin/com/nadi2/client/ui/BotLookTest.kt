package com.nadi2.client.ui

import com.nadi2.client.ui.components.BotBody
import com.nadi2.client.ui.components.EyeInk
import com.nadi2.client.ui.components.SHIPPED_SHAPES
import com.nadi2.client.ui.components.botEyeInk
import com.nadi2.client.ui.components.botLook
import com.nadi2.client.ui.components.logoEyeInk
import com.nadi2.client.ui.components.lookWithColor
import com.nadi2.client.ui.components.shapePath
import com.nadi2.client.ui.theme.LightColors
import com.nadi2.client.ui.theme.tokenColor
import com.nadi2.client.ui.theme.userBubbleColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The expected values were computed by the web app's own avatar code. */
class BotLookTest {
    private fun color(value: String) = tokenColor(value)

    @Test
    fun aStoredShapeIsTheBody() {
        val look = botLook("#FF781C::shape_3", "b1")
        assertEquals(BotBody.Shape(3), look.body)
        assertEquals(color("#FF781C"), look.color)
        assertEquals(BotBody.Shape(3), botLook("#FF781C::shape_11", "b1").body, "past the eighth shape it starts again")
        assertEquals(BotBody.Shape(0), botLook("#123::shape_x", "b1").body, "an unreadable number is the first shape")
        assertEquals(BotBody.Shape(0), botLook("#123::shape_99999999999999999999", "b1").body)
        assertEquals(color("#A97EFE"), botLook("::shape_2", "b1").color)
    }

    @Test
    fun aColourAloneKeepsTheBodyOfTheId() {
        assertEquals(BotBody.Organic, botLook("#FF781C", "b1").body)
        assertEquals(BotBody.Logo, botLook("#FF781C", "b1", logo = true).body)
        assertEquals(BotBody.Shape(3), botLook("#FF781C::shape_3", "b1", logo = true).body, "a chosen shape wins over the set")
    }

    @Test
    fun earlierPaletteColoursShowAsTodays() {
        assertEquals(color("#A97EFE"), botLook("#8b5cf6", "b1").color)
        assertEquals(color("#FF781C"), botLook("#f97316::shape_3", "b1").color)
        assertEquals(color("#123456"), botLook("#123456", "b1").color)
        assertEquals(color("#00C972"), botLook("Emerald", "b1").color)
    }

    @Test
    fun aBotWithNoUsableColourGetsTheWebsColourForItsId() {
        assertEquals(color("#A97EFE"), botLook("nonsense", "clx9k2").color)
        assertEquals(color("#00C972"), botLook("nonsense", "bot-nadi-225").color)
        assertEquals(color("#FF3E51"), botLook("nonsense", "bot-writer-13").color)
        assertEquals(color("#94A3B8"), botLook("nonsense", "émoji 🙂").color)
        assertEquals(color("#A97EFE"), botLook(null, "bot-nadi-225").color, "no value at all is the default violet")
        assertEquals(color("#FF781C"), botLook(null, "bot-nadi-225", logo = true).color, "the logo picks its own")
    }

    @Test
    fun eyesAreCutOutsUnlessTheBodyIsPale() {
        assertEquals(EyeInk.PAGE, botEyeInk(color("#A97EFE")))
        assertEquals(EyeInk.PAGE, botEyeInk(color("#FF781C")))
        for (pale in listOf("#FFFFFF", "#00C972", "#1CC3B0", "#FFAF38")) assertEquals(EyeInk.DARK, botEyeInk(color(pale)), pale)
        assertEquals(EyeInk.LIGHT, botEyeInk(color("#101014")))
        assertEquals(color("#FFFFFF"), logoEyeInk(color("#FF781C")))
        assertEquals(color("#0B0B0F"), logoEyeInk(color("#00C972")))
    }

    @Test
    fun everyShapeHasAnOutlineInsideTheAvatar() {
        assertEquals(8, SHIPPED_SHAPES.size)
        for (index in SHIPPED_SHAPES.indices) {
            val bounds = assertNotNull(shapePath(index)).getBounds()
            // The bounds take in the curves' control points, which lie a little outside a rounded corner.
            assertTrue(bounds.left >= -66f && bounds.right <= 66f && bounds.top >= -66f && bounds.bottom <= 66f, "$index: $bounds")
            assertTrue(bounds.width > 70f, "$index: $bounds")
        }
    }

    @Test
    fun aNewColourKeepsTheShape() {
        assertEquals("#2A92FE::shape_3", lookWithColor("#FF781C::shape_3", "#2A92FE"))
        assertEquals("#2A92FE", lookWithColor("#FF781C", "#2A92FE"))
    }

    @Test
    fun yourBubblesTakeTheColourOfABotWithAShape() {
        val bubble = userBubbleColors(LightColors, "#f97316::shape_3", group = false)
        assertEquals(color("#F16B00"), bubble.background)
        assertEquals(LightColors.chatUser, userBubbleColors(LightColors, "data:image/png;base64,AA", group = false).background)
    }
}
