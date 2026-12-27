package com.nadi2.client.ui

import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import com.nadi2.client.ui.components.UserBubble
import com.nadi2.client.ui.theme.LightColors
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.userBubbleColors
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class OwnBubbleUiTest {
    /** What stands behind selected words, then behind found ones, in the bubble of a bot in [color]. */
    private fun highlights(color: String): Pair<Color, Color?> {
        var seen: Pair<Color, Color?>? = null
        runComposeUiTest {
            setContent {
                Nadi2Theme(darkTheme = false) {
                    UserBubble("Hello", userBubbleColors(Nadi2Theme.colors, color, group = false), above = { seen = LocalTextSelectionColors.current.backgroundColor to LocalFindTint.current })
                }
            }
            waitForIdle()
        }
        return seen!!
    }

    @Test
    fun selectedAndFoundWordsFollowTheBubblesText() {
        // Lighter behind near-black words, darker behind white ones.
        val behindDark = Color.White.copy(alpha = 0.4f)
        val behindWhite = Color.Black.copy(alpha = 0.3f)
        assertEquals(behindDark to behindDark, highlights("#FF781C"))
        assertEquals(behindWhite to behindWhite, highlights("#A97EFE"))
        // The neutral bubble has the theme's.
        assertEquals(LightColors.link.copy(alpha = 0.35f) to null, highlights("#FFFFFF"))
    }
}
