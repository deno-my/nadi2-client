package com.nadi2.client.ui

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsPageWidthTest {
    @Test
    fun theLimitsAre480To680AndMoreForFigures() {
        assertEquals(680.dp, SettingsPageWidth.Max)
        assertEquals(990.dp, SettingsPageWidth.Wide)
        assertEquals(480.dp, SettingsPageWidth.Min)
        assertEquals(32.dp, SettingsPageWidth.Edge)
    }

    @Test
    fun aWidePaneShowsTheFullPageInItsMiddle() {
        // A maximized window: the page stays 680, with half of the spare room on each side.
        assertEquals(SettingsPageLayout(460.dp, 680.dp), SettingsPageWidth.layout(1600.dp))
        assertEquals(SettingsPageLayout(220.dp, 680.dp), SettingsPageWidth.layout(1120.dp))
        assertEquals(SettingsPageLayout(65.dp, 990.dp), SettingsPageWidth.layout(1120.dp, SettingsPageWidth.Wide))
    }

    @Test
    fun narrowingShrinksTheSpaceOnBothSidesFirst() {
        assertEquals(SettingsPageLayout(60.dp, 680.dp), SettingsPageWidth.layout(800.dp))
        assertEquals(SettingsPageLayout(32.dp, 680.dp), SettingsPageWidth.layout(744.dp))
    }

    @Test
    fun thenThePageShrinksDownTo480() {
        assertEquals(SettingsPageLayout(32.dp, 636.dp), SettingsPageWidth.layout(700.dp))
        assertEquals(SettingsPageLayout(32.dp, 480.dp), SettingsPageWidth.layout(544.dp))
    }

    @Test
    fun aPaneNarrowerThanThePageNeverGoesUnder480() {
        assertEquals(SettingsPageLayout(10.dp, 480.dp), SettingsPageWidth.layout(500.dp))
        assertEquals(SettingsPageLayout(0.dp, 480.dp), SettingsPageWidth.layout(400.dp))
    }
}
