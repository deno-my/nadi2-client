package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SettingsMenuUiTest {
    /** The icon is drawn in the row's first 32 points, and only the name is read out. */
    @Test
    fun everySectionOfAComputersMenuHasAnIconBesideItsName() = runComposeUiTest {
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                Box(Modifier.requiredSize(290.dp, 800.dp)) { SettingsSectionsSidebar(DesktopSettingsPages, SettingsPage.GENERAL, {}) }
            }
        }
        val rows = onAllNodes(isSelectable())
        val shown = rows.fetchSemanticsNodes()
        assertEquals(DesktopSettingsPages.size, shown.size)
        shown.forEachIndexed { i, row ->
            val page = DesktopSettingsPages[i]
            assertEquals(1, row.config.getOrNull(SemanticsProperties.Text)?.size, "$page is read out by its name alone")
            assertEquals(null, row.config.getOrNull(SemanticsProperties.ContentDescription), "the icon of $page is not read out")
            val picture = rows[i].captureToImage().toPixelMap()
            val y = picture.height / 2
            val scale = picture.width / 274f
            val fill = picture[(4 * scale).toInt(), y]
            val drawn = (0 until picture.height).any { row -> ((8 * scale).toInt() until (24 * scale).toInt()).any { picture[it, row] != fill } }
            assertTrue(drawn, "$page has an icon")
        }
    }

    @Test
    fun noTwoSectionsOfAComputersMenuLookTheSame() {
        assertEquals(DesktopSettingsPages.size, DesktopSettingsPages.map { it.icon.name }.toSet().size)
    }
}
