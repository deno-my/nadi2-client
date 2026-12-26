package com.nadi2.client.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.nadi2.client.ui.theme.DarkColors
import com.nadi2.client.ui.theme.DesktopDarkColors
import com.nadi2.client.ui.theme.DesktopLightColors
import com.nadi2.client.ui.theme.LightColors
import com.nadi2.client.ui.theme.Nadi2Brand
import com.nadi2.client.ui.theme.Nadi2Colors
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2TextStyle
import com.nadi2.client.ui.theme.Nadi2Type
import com.nadi2.client.ui.theme.contrastRatio
import com.nadi2.client.ui.theme.nadi2Colors
import com.nadi2.client.ui.theme.toColorScheme
import com.nadi2.client.ui.theme.tokenColor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ThemeTest {
    @Test
    fun parsesTokenColourForms() {
        assertEquals(Color(0xFF141414), tokenColor("#141414"))
        // #RRGGBBAA puts alpha last, as CSS does.
        assertEquals(Color(0x99EBEBF5), tokenColor("#EBEBF599"))
        assertEquals(Color(0xFFFFFFFF), tokenColor("#fff"))
        assertEquals(Color(0, 0, 0, 71), tokenColor("rgba(0, 0, 0, 0.28)"))
        assertFailsWith<IllegalArgumentException> { tokenColor("blue") }
    }

    @Test
    fun thePagesAndTextAreSoft() {
        // Approved in round 1, mockup 08-09: the same on a phone and a computer.
        for (light in listOf(LightColors, DesktopLightColors)) {
            assertEquals(tokenColor("#FAFAFB"), light.background)
            assertEquals(tokenColor("#F1F1F3"), light.muted)
            assertEquals(tokenColor("#26282C"), light.foreground)
            // Dialogs, menus and the composer stay white on the soft page.
            assertEquals(tokenColor("#FFFFFF"), light.dialog)
            assertEquals(tokenColor("#FFFFFF"), light.glassFill)
        }
        for (dark in listOf(DarkColors, DesktopDarkColors)) {
            assertEquals(tokenColor("#17181A"), dark.background)
            assertEquals(tokenColor("#222326"), dark.muted)
            assertEquals(tokenColor("#E3E5E8"), dark.foreground)
        }
        assertEquals(LightColors.unread, DarkColors.unread)
        assertEquals(tokenColor("#6366F1"), Nadi2Brand.accent)
    }

    @Test
    fun messagesAreSetInRegularWeightWithNoTracking() {
        assertEquals(Nadi2TextStyle(14f, 22f, 400, 0f), Nadi2Type.Desktop.body)
        assertEquals(Nadi2TextStyle(17f, 22f, 400, 0f), Nadi2Type.Touch.body)
    }

    @Test
    fun eachFormFactorGetsItsOwnPalette() {
        assertEquals(DesktopLightColors, nadi2Colors(dark = false, Nadi2FormFactor.DESKTOP))
        assertEquals(DesktopDarkColors, nadi2Colors(dark = true, Nadi2FormFactor.DESKTOP))
        assertEquals(LightColors, nadi2Colors(dark = false, Nadi2FormFactor.TOUCH))
        assertEquals(DarkColors, nadi2Colors(dark = true, Nadi2FormFactor.TOUCH))
    }

    @Test
    fun fillsStillShowOnTheGreyPage() {
        val page = DesktopLightColors.background
        // The bot's bubble, your bubble in a group and a selected row are each darker than the page,
        // and the hover is lighter than the selected row.
        listOf(DesktopLightColors.muted, DesktopLightColors.chatUser, DesktopLightColors.sidebarAccent, DesktopLightColors.cardOutline).forEach {
            assertTrue(contrastRatio(it, page) > 1.03, "$it is lost on the page")
        }
        assertTrue(contrastRatio(DesktopLightColors.sidebarHover, page) < contrastRatio(DesktopLightColors.sidebarAccent, page))
        // Text keeps its contrast: body over 13:1, secondary over 5:1, faint over 3.5:1.
        assertTrue(contrastRatio(DesktopLightColors.foreground, page) > 13)
        assertTrue(contrastRatio(DesktopLightColors.mutedForeground, page) > 5)
        assertTrue(contrastRatio(DesktopLightColors.faintForeground, page) > 3.5)
        assertTrue(contrastRatio(DesktopLightColors.foreground, DesktopLightColors.muted) > 12)
    }

    @Test
    fun darkOutlinesAreAsVisibleAsLightOnes() {
        val light = contrastRatio(DesktopLightColors.cardOutline, DesktopLightColors.background)
        val dark = contrastRatio(DesktopDarkColors.cardOutline, DesktopDarkColors.background)
        assertTrue(dark >= light, "dark outline $dark under light $light")
    }

    /** The bot's bubble, then the composer's fill and outline. */
    private fun Nadi2Colors.bubbleAndComposer() = listOf(botBubble, composerFill, composerStroke)

    @Test
    fun theBotsBubbleAndTheComposerAreDarkerOnlyOnADarkComputer() {
        fun colors(vararg values: String) = values.map(::tokenColor)
        fun palette(dark: Boolean, form: Nadi2FormFactor) = nadi2Colors(dark, form).bubbleAndComposer()
        assertEquals(colors("#1D1E21", "#202124", "#FCFCFC1F"), palette(dark = true, Nadi2FormFactor.DESKTOP))
        assertEquals(colors("#F1F1F3", "#FFFFFF", "#14141416"), palette(dark = false, Nadi2FormFactor.DESKTOP))
        assertEquals(colors("#222326", "#2C2C2E", "#FCFCFC26"), palette(dark = true, Nadi2FormFactor.TOUCH))
        assertEquals(colors("#F1F1F3", "#FFFFFF", "#14141416"), palette(dark = false, Nadi2FormFactor.TOUCH))
    }

    @Test
    fun theDarkComputerKeepsTheOtherFills() {
        // Cards, menus, dialogs, round buttons and your bubble in a group do not follow the bot's bubble or the composer.
        fun Nadi2Colors.others() = listOf(card, popover, dialog, muted, glassFill, glassStroke, chatUser)
        assertEquals(DarkColors.others(), DesktopDarkColors.others())
        assertEquals(tokenColor("#2C2C2E"), DesktopDarkColors.cardOutline)
    }

    @Test
    fun whatIsInADarkBubbleStaysReadable() {
        val colors = DesktopDarkColors
        val bubble = colors.botBubble
        val code = colors.secondary.compositeOver(bubble)
        val oldCode = colors.secondary.compositeOver(colors.muted)
        for (ink in listOf(colors.foreground, colors.mutedForeground, colors.faintForeground, colors.link, colors.success)) {
            assertTrue(contrastRatio(ink, bubble) > contrastRatio(ink, colors.muted), "$ink on the bubble")
            assertTrue(contrastRatio(ink, code) > contrastRatio(ink, oldCode), "$ink on code")
        }
        // Code blocks and table headers stand out from the bubble as much as they did, give or take the rounding of colours.
        assertEquals(contrastRatio(oldCode, colors.muted), contrastRatio(code, bubble), 0.02)
    }

    @Test
    fun materialRolesFollowThePalette() {
        val light = LightColors.toColorScheme()
        assertEquals(LightColors.background, light.background)
        assertEquals(LightColors.foreground, light.onBackground)
        assertEquals(LightColors.primary, light.primary)
        val dark = DarkColors.toColorScheme()
        assertEquals(DarkColors.background, dark.surface)
        assertEquals(DarkColors.destructive, dark.error)
    }
}
