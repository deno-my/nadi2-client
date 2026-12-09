package com.nadi2.client.ui

import androidx.compose.ui.graphics.Color
import com.nadi2.client.ui.theme.DarkColors
import com.nadi2.client.ui.theme.LightColors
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
        assertEquals(tokenColor("#FCFCFC"), LightColors.background)
        assertEquals(Color.Black, LightColors.foreground)
        assertEquals(tokenColor("#141414"), DarkColors.background)
        assertEquals(Color.White, DarkColors.foreground)
        assertEquals(tokenColor("#006CEB"), LightColors.unread)
        assertEquals(LightColors.unread, DarkColors.unread)
        assertEquals(tokenColor("#3DDC97"), Nadi2Brand.accent)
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
