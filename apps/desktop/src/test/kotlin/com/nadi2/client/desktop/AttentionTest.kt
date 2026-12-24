package com.nadi2.client.desktop

import kotlin.test.Test
import kotlin.test.assertEquals

/** What a bot's question asks of the window, which must never take the keyboard from another app. */
class AttentionTest {
    @Test
    fun aHiddenOrMinimisedWindowIsShown() {
        assertEquals(Attention.SHOW, attentionFor(shown = false, minimized = false, inFront = false))
        assertEquals(Attention.SHOW, attentionFor(shown = true, minimized = true, inFront = false))
    }

    @Test
    fun oneBehindOtherAppsBouncesTheDockIcon() {
        assertEquals(Attention.BOUNCE, attentionFor(shown = true, minimized = false, inFront = false))
    }

    @Test
    fun oneInFrontIsLeftAlone() {
        assertEquals(Attention.NONE, attentionFor(shown = true, minimized = false, inFront = true))
    }
}
