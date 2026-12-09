package com.nadi2.client.ui

import androidx.compose.ui.graphics.Color
import com.nadi2.client.core.Nadi2Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HomeScreenTextTest {
    @Test
    fun showsWordmarkAndServer() {
        val text = HomeScreenText.from(Nadi2Config("https://example.test"))
        assertEquals("Nadi2", text.wordmark)
        assertEquals("Server: https://example.test", text.serverLine)
    }

    @Test
    fun colorSchemeIsBlackAndWhite() {
        val scheme = Nadi2ColorScheme
        listOf(scheme.background, scheme.onBackground, scheme.primary, scheme.onPrimary, scheme.surface, scheme.onSurface)
            .forEach { assertTrue(it == Color.Black || it == Color.White, "unexpected color $it") }
    }
}
