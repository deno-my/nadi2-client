package com.nadi2.client.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.chat.MarkRed
import com.nadi2.client.ui.components.GLASS_PRESSED_ALPHA
import com.nadi2.client.ui.theme.DarkColors
import com.nadi2.client.ui.theme.DesktopLightColors
import com.nadi2.client.ui.theme.LightColors
import com.nadi2.client.ui.theme.Nadi2Brand
import com.nadi2.client.ui.theme.Nadi2Colors
import com.nadi2.client.ui.theme.Nadi2DimensSets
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
        assertEquals(tokenColor("#FAFAFB"), LightColors.background)
        assertEquals(tokenColor("#F1F1F3"), LightColors.muted)
        assertEquals(tokenColor("#F3F3F5"), DesktopLightColors.background)
        for (light in listOf(LightColors, DesktopLightColors)) {
            assertEquals(tokenColor("#26282C"), light.foreground)
            // Dialogs, menus and the composer stay white on the soft page.
            assertEquals(tokenColor("#FFFFFF"), light.dialog)
            assertEquals(tokenColor("#FFFFFF"), light.glassFill)
        }
        assertEquals(tokenColor("#17181A"), DarkColors.background)
        assertEquals(tokenColor("#222326"), DarkColors.muted)
        assertEquals(tokenColor("#E3E5E8"), DarkColors.foreground)
        assertEquals(LightColors.unread, DarkColors.unread)
        assertEquals(tokenColor("#6366F1"), Nadi2Brand.accent)
    }

    @Test
    fun messagesAreSetInRegularWeightWithNoTracking() {
        assertEquals(Nadi2TextStyle(14f, 22f, 400, 0f), Nadi2Type.Desktop.body)
        assertEquals(Nadi2TextStyle(17f, 22f, 400, 0f), Nadi2Type.Touch.body)
    }

    @Test
    fun darkIsOnePaletteAndLightIsOneForEachFormFactor() {
        assertEquals(DesktopLightColors, nadi2Colors(dark = false, Nadi2FormFactor.DESKTOP))
        assertEquals(LightColors, nadi2Colors(dark = false, Nadi2FormFactor.TOUCH))
        for (formFactor in Nadi2FormFactor.entries) assertEquals(DarkColors, nadi2Colors(dark = true, formFactor))
    }

    @Test
    fun fillsStillShowOnTheGreyPage() {
        val page = DesktopLightColors.background
        // Cards and tiles, your bubble in a group and a selected row are each darker than the page,
        // and the hover is lighter than the selected row.
        listOf(DesktopLightColors.muted, DesktopLightColors.card, DesktopLightColors.chatUser, DesktopLightColors.sidebarAccent, DesktopLightColors.cardOutline).forEach {
            assertTrue(contrastRatio(it, page) > 1.03, "$it is lost on the page")
        }
        assertTrue(contrastRatio(DesktopLightColors.sidebarHover, page) < contrastRatio(DesktopLightColors.sidebarAccent, page))
        // Text keeps its contrast: body over 13:1, secondary over 5:1.
        assertTrue(contrastRatio(DesktopLightColors.foreground, page) > 13)
        assertTrue(contrastRatio(DesktopLightColors.mutedForeground, page) > 5)
        assertTrue(contrastRatio(DesktopLightColors.foreground, DesktopLightColors.muted) > 12)
        // And on the selected row, where the time, the last message and "Working…" stand.
        val selected = DesktopLightColors.sidebarAccent
        assertTrue(contrastRatio(DesktopLightColors.mutedForeground, selected) > 4.5)
        assertTrue(contrastRatio(DesktopLightColors.statusWorking, selected) > 4.5)
        for (dot in listOf(DesktopLightColors.workingDot, DesktopLightColors.unread)) assertTrue(contrastRatio(dot, selected) > 3, "$dot on the selected row")
    }

    /** What words stand on straight: the page, cards, a bot's bubble, dialogs, the message box and a row under the pointer. */
    private fun Nadi2Colors.surfaces(): List<Color> = listOf(background, card, muted, botBubble, dialog, popover, composerFill, sidebarHover.compositeOver(background))

    private fun Nadi2Colors.selectedRow(): Color = sidebarAccent.compositeOver(background)

    @Test
    fun faintWordsReadAndStayQuieterThanMutedOnes() {
        for ((name, colors) in palettes) {
            // On a phone no pointer is over a row, and its fill there is the pressed one.
            val surfaces = if (name == "phone, light") colors.surfaces().dropLast(1) else colors.surfaces()
            for (surface in surfaces) {
                val faint = contrastRatio(colors.faintForeground, surface)
                assertTrue(faint >= 4.5, "$name: $faint on $surface")
                assertTrue(contrastRatio(colors.mutedForeground, surface) >= faint * 1.25, "$name: as strong as muted on $surface")
            }
            // The time on the open chat's row, beside the last message.
            val time = contrastRatio(colors.sidebarAccentFaint, colors.selectedRow())
            assertTrue(time >= 4.5, "$name: $time on the open chat's row")
            assertTrue(contrastRatio(colors.mutedForeground, colors.selectedRow()) >= time * 1.1, "$name: as strong as muted on the open chat's row")
        }
        // Only a computer's light row is too dark for the faint grey itself.
        assertEquals(listOf("computer, light"), palettes.filterValues { it.sidebarAccentFaint != it.faintForeground }.keys.toList())
    }

    /** With the lightest and the strongest tint each is drawn on. */
    @Test
    fun statusWordsReadOnATintOfTheirOwn() {
        for ((name, colors) in palettes) for ((ink, tints) in listOf(colors.destructive to listOf(0.1f, 0.12f), colors.warning to listOf(0.1f, 0.13f), colors.success to listOf(0.12f, 0.14f))) {
            for (surface in listOf(colors.background, colors.card, colors.botBubble, colors.dialog, colors.popover)) for (tint in tints) {
                val contrast = contrastRatio(ink, ink.copy(alpha = tint).compositeOver(surface))
                assertTrue(contrast >= 4.5, "$name: $contrast for $ink at $tint on $surface")
            }
            assertTrue(contrastRatio(ink, colors.selectedRow()) >= 4.5, "$name: $ink on the open chat's row")
        }
        // A plain tag is grey on the grey of a button.
        for ((name, colors) in palettes) for (surface in listOf(colors.background, colors.card)) assertTrue(contrastRatio(colors.mutedForeground, colors.secondary.compositeOver(surface)) >= 4.5, name)
    }

    /** What a paid job costs, or that nobody knows, and its details. */
    @Test
    fun theWordsInACostPanelRead() {
        for ((name, colors) in palettes) for (ink in listOf(colors.warning, colors.foreground, colors.mutedForeground)) {
            val contrast = contrastRatio(ink, colors.secondary.compositeOver(colors.dialog))
            assertTrue(contrast >= 4.5, "$name: $contrast for $ink")
        }
    }

    @Test
    fun theUsageRingsShowOnTheIconBarAndOnWhite() {
        fun rings(colors: Nadi2Colors) = listOf(colors.ringGreen, colors.ringAmber, colors.ringRed)
        for (light in listOf(LightColors, DesktopLightColors)) for (ink in rings(light)) for (surface in listOf(light.rail, light.card, light.glassFill, light.popover)) {
            assertTrue(contrastRatio(ink, surface) >= 3, "${contrastRatio(ink, surface)} for $ink on $surface")
        }
        assertEquals(listOf("#31CF76", "#FF9412", "#FD2F3B").map(::tokenColor), rings(DarkColors))
        for ((name, colors) in palettes) {
            assertEquals(colors.mutedForeground.copy(alpha = 1f), colors.ringTrack.copy(alpha = 1f), name)
            assertEquals(0.15f, colors.ringTrack.alpha, 0.003f, name)
        }
    }

    @Test
    fun theNumberOnAPictureMarkReads() {
        assertTrue(contrastRatio(MarkRed, Color.White) >= 4.5)
    }

    private val palettes = mapOf("phone, light" to LightColors, "computer, light" to DesktopLightColors, "dark" to DarkColors)

    @Test
    fun darkOutlinesAreAsVisibleAsLightOnes() {
        val light = contrastRatio(DesktopLightColors.cardOutline, DesktopLightColors.background)
        val dark = contrastRatio(DarkColors.cardOutline, DarkColors.background)
        assertTrue(dark >= light, "dark outline $dark under light $light")
    }

    /** The surfaces that are the computer's in dark mode, on a phone too. */
    private fun Nadi2Colors.ownSurfaces() = listOf(botBubble, composerFill, composerStroke, cardOutline, sidebarHover, searchFill)

    @Test
    fun aPhoneHasTheComputersDarkSurfacesAndEachItsOwnLightOnes() {
        fun colors(vararg values: String) = values.map(::tokenColor)
        fun palette(dark: Boolean, form: Nadi2FormFactor) = nadi2Colors(dark, form).ownSurfaces()
        for (form in Nadi2FormFactor.entries) assertEquals(colors("#1D1E21", "#202124", "#FCFCFC1F", "#2C2C2E", "#232325", "#78788052"), palette(dark = true, form), "$form")
        assertEquals(colors("#FFFFFF", "#FFFFFF", "#14141416", "#E2E2E4", "#E8E8EA", "#FFFFFF"), palette(dark = false, Nadi2FormFactor.DESKTOP))
        assertEquals(colors("#F1F1F3", "#FFFFFF", "#14141416", "#14141414", "#78788029", "#7676801F"), palette(dark = false, Nadi2FormFactor.TOUCH))
        // A see-through composer would show the messages under it.
        assertEquals(1f, DarkColors.composerFill.alpha)
    }

    @Test
    fun roundButtonsAndTheSearchPillMatchTheComposer() {
        for ((name, colors) in palettes) assertEquals(listOf(colors.composerFill, colors.composerStroke), listOf(colors.glassFill, colors.glassStroke), name)
        assertEquals(listOf("#202124", "#FCFCFC1F").map(::tokenColor), listOf(DarkColors.glassFill, DarkColors.glassStroke))
        for (light in listOf(LightColors, DesktopLightColors)) assertEquals(listOf("#FFFFFF", "#14141416").map(::tokenColor), listOf(light.glassFill, light.glassStroke))
    }

    @Test
    fun whatIsOnADarkRoundButtonOrTheSearchPillReads() {
        val c = DarkColors
        val fill = c.glassFill
        // Icons, the first letter of a name and typed words; the placeholder and the magnifier; the cross that clears.
        for (ink in listOf(c.foreground, c.mutedForeground, c.faintForeground)) assertTrue(contrastRatio(ink, fill) >= 4.5, "${contrastRatio(ink, fill)} for $ink")
        // A pressed button's icon is dimmed: it still reads, and is clearly not the resting one.
        val pressed = c.foreground.copy(alpha = GLASS_PRESSED_ALPHA).compositeOver(fill)
        assertTrue(contrastRatio(pressed, fill) >= 4.5, "${contrastRatio(pressed, fill)} pressed")
        assertTrue(contrastRatio(c.foreground, pressed) >= 2, "${contrastRatio(c.foreground, pressed)} between pressed and not")
        // The pill's cross has a disc behind it under a pointer or a finger.
        assertTrue(contrastRatio(c.accent.compositeOver(fill), fill) >= 1.3, "${contrastRatio(c.accent.compositeOver(fill), fill)} for the disc")
    }

    @Test
    fun wordsReadInADarkSearchField() {
        for (surface in listOf(DarkColors.background, DarkColors.dialog)) {
            val field = DarkColors.searchFill.compositeOver(surface)
            // The field's name and the magnifier are muted.
            for (ink in listOf(DarkColors.foreground, DarkColors.mutedForeground)) assertTrue(contrastRatio(ink, field) >= 4.5, "${contrastRatio(ink, field)} on $surface")
        }
    }

    @Test
    fun aLightComputerIsWhiteOnSoftGrey() {
        val c = DesktopLightColors
        assertEquals(
            listOf("#E5E5E8", "#F3F3F5", "#FFFFFF", "#FFFFFF", "#DADADB").map(::tokenColor),
            listOf(c.rail, c.background, c.botBubble, c.searchFill, c.sidebarAccent),
        )
        // No outline and no shadow, so the fill alone sets the bubble apart, more than the grey one was.
        assertTrue(contrastRatio(c.botBubble, c.background) > 1.1)
        for (ink in listOf(c.foreground, c.mutedForeground, c.link, c.success, c.destructive)) assertTrue(contrastRatio(ink, c.botBubble) > 4.5, "$ink on the bubble")
    }

    @Test
    fun twoBotsBubblesAndFileCardsAreWhiteOnALightComputerOnly() {
        assertEquals(listOf(Color.White, Color.White), listOf(DesktopLightColors.peerBubble, DesktopLightColors.fileCard))
        for (colors in listOf(LightColors, DarkColors)) assertEquals(listOf(colors.muted, colors.card), listOf(colors.peerBubble, colors.fileCard))
        // A card in a bubble has the page's colour, and stands out from the bubble as the bubble does from the page.
        assertTrue(contrastRatio(DesktopLightColors.background, DesktopLightColors.peerBubble) > 1.1)
    }

    @Test
    fun whatIsOnABoardsCardReads() {
        for ((name, colors) in palettes) for (ink in listOf(colors.foreground, colors.mutedForeground, colors.destructive)) {
            assertTrue(contrastRatio(ink, colors.boardCard) >= 4.5, "$name: ${contrastRatio(ink, colors.boardCard)} for $ink")
        }
    }

    @Test
    fun aDarkBoardHasCardsInTheBubblesShadeOnDarkerColumns() {
        val c = DarkColors
        assertEquals(listOf("#1D1E21", "#101113").map(::tokenColor), listOf(c.boardCard, c.boardColumn))
        assertEquals(c.botBubble, c.boardCard)
        assertTrue(contrastRatio(c.boardCard, c.boardColumn) > 1.1)
        assertTrue(contrastRatio(c.faintForeground, c.boardCard) >= 4.5)
        // The outlines of a card that is open or not saved, against the card and its column.
        for (mark in listOf(c.ring, c.destructive)) for (fill in listOf(c.boardCard, c.boardColumn)) assertTrue(contrastRatio(mark, fill) >= 3.0, "$mark on $fill")
    }

    @Test
    fun aLightBoardHasWhiteCardsOnMutedColumns() {
        for (light in listOf(LightColors, DesktopLightColors)) assertEquals(listOf(Color.White, light.muted), listOf(light.boardCard, light.boardColumn))
    }

    @Test
    fun theSearchFieldKeepsItsFillElsewhere() {
        assertEquals(LightColors.secondary, LightColors.searchFill)
        assertEquals(DarkColors.accent, DarkColors.searchFill)
    }

    @Test
    fun theChatListIsLargerOnAComputerOnly() {
        val desktop = Nadi2DimensSets.Desktop
        assertEquals(listOf(44.dp, 48.dp, 12.dp, 34.dp), listOf(desktop.chatAvatar, desktop.pinnedAvatar, desktop.chatRowGap, desktop.searchHeight))
        val touch = Nadi2DimensSets.Touch
        assertEquals(listOf(52.dp, 76.dp, 12.dp, 40.dp), listOf(touch.chatAvatar, touch.pinnedAvatar, touch.chatRowGap, touch.searchHeight))
    }

    @Test
    fun darkKeepsTheOtherFills() {
        // Cards, menus, dialogs and your bubble in a group do not follow the bot's bubble or the composer.
        val others = with(DarkColors) { listOf(card, popover, dialog, muted, chatUser) }
        assertEquals(listOf("#222326", "#222326", "#1E1E1E", "#222326", "#5C5C5C").map(::tokenColor), others)
    }

    @Test
    fun whatIsInADarkBubbleStaysReadable() {
        val colors = DarkColors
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
