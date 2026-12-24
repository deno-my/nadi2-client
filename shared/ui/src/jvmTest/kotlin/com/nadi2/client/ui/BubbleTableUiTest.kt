package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.components.LocalOnCopied
import androidx.compose.ui.unit.height
import com.nadi2.client.ui.components.BUBBLE_TAG
import com.nadi2.client.ui.components.BotBubble
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class BubbleTableUiTest {
    /** A cell scrolled out of view still sets the height of its row, and of no other row. */
    @Test
    fun everyRowIsAsTallAsItsTallestCell() = runComposeUiTest {
        val note = "Quiet street, and the rooms at the back face a small garden"
        val source = """
            | Hotel | Area | Price a night | Breakfast | Walk to the sea | Check in | Notes |
            |---|---|---|---|---|---|---|
            | first | George Town | RM 280 | Yes | 12 min | 15:00 | $note |
            | second | George Town | RM 320 | Yes | 9 min | 15:00 | short |
            | third | George Town | RM 350 | No | 15 min | 15:00 | short |
            | last | George Town | RM 350 | No | 15 min | 15:00 | short |
        """.trimIndent()
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                Box(Modifier.width(600.dp)) { BotBubble { MarkdownContent(source) } }
            }
        }
        fun bounds(text: String) = onNodeWithText(text).getUnclippedBoundsInRoot()
        fun rowHeight(row: String, next: String) = bounds(next).top - bounds(row).top
        fun expected(tallest: String) = bounds(tallest).height + Nadi2Spacing.sm * 2 + Nadi2Layout.hairline

        assertTrue(bounds(note).left > onNodeWithTag(BUBBLE_TAG).getUnclippedBoundsInRoot().right, "the note is out of view")
        assertTrue(bounds(note).height >= bounds("first").height * 2, "the note wraps")
        assertEquals(expected(note), rowHeight("first", "second"))
        assertEquals(expected("second"), rowHeight("second", "third"))
        assertEquals(expected("third"), rowHeight("third", "last"))
    }

    @Test
    fun aTableIsCopiedAndOpenedLarge() = runComposeUiTest {
        var copied = 0
        @Suppress("DEPRECATION")
        val clipboard = object : ClipboardManager {
            var text: String? = null
            override fun setText(annotatedString: AnnotatedString) { text = annotatedString.text }
            override fun getText(): AnnotatedString? = text?.let(::AnnotatedString)
        }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                @Suppress("DEPRECATION")
                CompositionLocalProvider(LocalClipboardManager provides clipboard, LocalOnCopied provides { copied++ }) {
                    BotBubble { MarkdownContent("| Day | Plan |\n|---|---|\n| Mon | **Ferry** |") }
                }
            }
        }
        onNodeWithContentDescription("Copy rows").performClick()
        assertEquals("Day\tPlan\nMon\tFerry", clipboard.text)
        assertEquals(1, copied)
        onNodeWithContentDescription("Expand table").performClick()
        onNodeWithContentDescription("Close table").performClick()
        onNodeWithContentDescription("Close table").assertDoesNotExist()
    }
}
