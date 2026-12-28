package com.nadi2.client.ui

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsPageWidthTest {
    @Test
    fun theLimitsAre480To990() {
        assertEquals(990.dp, SettingsPageWidth.Max)
        assertEquals(480.dp, SettingsPageWidth.Min)
        assertEquals(32.dp, SettingsPageWidth.Edge)
    }

    @Test
    fun aWidePaneShowsTheFullPageInItsMiddle() {
        // A maximized window: the page stays 990, with half of the spare room on each side.
        assertEquals(SettingsPageLayout(305.dp, 990.dp), SettingsPageWidth.layout(1600.dp))
        assertEquals(SettingsPageLayout(65.dp, 990.dp), SettingsPageWidth.layout(1120.dp))
    }

    @Test
    fun narrowingShrinksTheSpaceOnBothSidesFirst() {
        assertEquals(SettingsPageLayout(50.dp, 990.dp), SettingsPageWidth.layout(1090.dp))
        assertEquals(SettingsPageLayout(32.dp, 990.dp), SettingsPageWidth.layout(1054.dp))
    }

    @Test
    fun thenThePageShrinksDownTo480() {
        assertEquals(SettingsPageLayout(32.dp, 736.dp), SettingsPageWidth.layout(800.dp))
        assertEquals(SettingsPageLayout(32.dp, 480.dp), SettingsPageWidth.layout(544.dp))
    }

    @Test
    fun aPaneNarrowerThanThePageNeverGoesUnder480() {
        assertEquals(SettingsPageLayout(10.dp, 480.dp), SettingsPageWidth.layout(500.dp))
        assertEquals(SettingsPageLayout(0.dp, 480.dp), SettingsPageWidth.layout(400.dp))
    }
}
