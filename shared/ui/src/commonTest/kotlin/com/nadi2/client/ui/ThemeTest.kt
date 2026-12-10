package com.nadi2.client.ui

import androidx.compose.ui.graphics.Color
import com.nadi2.client.ui.theme.DarkColors
import com.nadi2.client.ui.theme.DesktopDarkColors
import com.nadi2.client.ui.theme.DesktopLightColors
import com.nadi2.client.ui.theme.LightColors
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.contrastRatio
import com.nadi2.client.ui.theme.nadi2Colors
import com.nadi2.client.ui.theme.Nadi2Brand
import com.nadi2.client.ui.theme.botColor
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
    fun themesUseTheTokenValues() {
        // The merged iPhone and Mac set: see docs/design-system.md.
        assertEquals(tokenColor("#FFFFFF"), LightColors.background)
        assertEquals(tokenColor("#111214"), LightColors.foreground)
        assertEquals(tokenColor("#141414"), DarkColors.background)
        assertEquals(tokenColor("#F2F3F5"), DarkColors.foreground)
        assertEquals(tokenColor("#7676801F"), LightColors.secondary)
        assertEquals(tokenColor("#EBEDF1"), LightColors.chatUser)
        assertEquals(tokenColor("#5C5C5C"), DarkColors.chatUser)
        assertEquals(tokenColor("#006CEB"), LightColors.unread)
        assertEquals(LightColors.unread, DarkColors.unread)
        assertEquals(tokenColor("#3DDC97"), Nadi2Brand.accent)
    }

    @Test
    fun theComputerHasASoftGreyLightPalette() {
        // Measured from the reference settings screen.
        assertEquals(tokenColor("#E8E8EB"), DesktopLightColors.rail)
        assertEquals(tokenColor("#F5F5F6"), DesktopLightColors.background)
        assertEquals(tokenColor("#E5E5E6"), DesktopLightColors.paneDivider)
        assertEquals(tokenColor("#E9E9EA"), DesktopLightColors.cardOutline)
        assertEquals(tokenColor("#EEEEF0"), DesktopLightColors.sidebarAccent)
        // Dialogs, menus and the composer stay white on the grey page.
        assertEquals(tokenColor("#FFFFFF"), DesktopLightColors.dialog)
        assertEquals(tokenColor("#FFFFFF"), DesktopLightColors.popover)
        assertEquals(tokenColor("#FFFFFF"), DesktopLightColors.glassFill)
    }

    @Test
    fun eachFormFactorGetsItsOwnPalette() {
        assertEquals(DesktopLightColors, nadi2Colors(dark = false, Nadi2FormFactor.DESKTOP))
        assertEquals(DesktopDarkColors, nadi2Colors(dark = true, Nadi2FormFactor.DESKTOP))
        // The phone is unchanged: white page, the old fills.
        assertEquals(LightColors, nadi2Colors(dark = false, Nadi2FormFactor.TOUCH))
        assertEquals(DarkColors, nadi2Colors(dark = true, Nadi2FormFactor.TOUCH))
        assertEquals(tokenColor("#FFFFFF"), LightColors.background)
    }

    @Test
    fun fillsStillShowOnTheGreyPage() {
        val page = DesktopLightColors.background
        // The bot's bubble, your bubble in a group and a selected row are each darker than the page,
        // and the hover is lighter than the selected row.
        listOf(DesktopLightColors.muted, DesktopLightColors.chatUser, DesktopLightColors.sidebarAccent, DesktopLightColors.cardOutline).forEach {
            assertTrue(contrastRatio(it, page) > 1.04, "$it is lost on the page")
        }
        assertTrue(contrastRatio(DesktopLightColors.sidebarHover, page) < contrastRatio(DesktopLightColors.sidebarAccent, page))
        // Text keeps its contrast: body over 15:1, secondary over 5:1, faint over 3.5:1.
        assertTrue(contrastRatio(DesktopLightColors.foreground, page) > 15)
        assertTrue(contrastRatio(DesktopLightColors.mutedForeground, page) > 5)
        assertTrue(contrastRatio(DesktopLightColors.faintForeground, page) > 3.5)
        assertTrue(contrastRatio(DesktopLightColors.foreground, DesktopLightColors.muted) > 14)
    }

    @Test
    fun darkOutlinesAreAsVisibleAsLightOnes() {
        val light = contrastRatio(DesktopLightColors.cardOutline, DesktopLightColors.background)
        val dark = contrastRatio(DesktopDarkColors.cardOutline, DesktopDarkColors.background)
        assertTrue(dark >= light, "dark outline $dark under light $light")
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

    @Test
    fun botColourFallsBackToABrandColour() {
        assertEquals(tokenColor("#3EC5A8"), botColor("#3EC5A8", "b1"))
        assertTrue(botColor("not a colour", "b1") in Nadi2Brand.botColors)
        assertEquals(botColor(null, "b1"), botColor(null, "b1"))
    }
}
