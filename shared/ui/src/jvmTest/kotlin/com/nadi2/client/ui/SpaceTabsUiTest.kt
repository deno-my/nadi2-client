package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSpace
import com.nadi2.client.ui.needsyou.NEEDS_YOU_NAME_DOT_TAG
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalTestApi::class)
class SpaceTabsUiTest {
    private val chosen = mutableListOf<String>()

    private fun space(name: String, unread: Int) = ChatSpace(
        name.lowercase(), name, isCurrent = false,
        rows = List(unread) { ChatRow("$name-$it", ChatRow.Kind.BOT, "Bot", "", null, null, emptyList(), pinned = false, unread = true) },
    )

    private fun ComposeUiTest.show(form: Nadi2FormFactor, vararg spaces: ChatSpace) = setContent {
        Nadi2Theme(darkTheme = false, formFactor = form, reduceMotion = true) {
            Box(Modifier.width(390.dp)) { SpaceTabs(spaces.toList(), spaces[0].spaceId, Instant.DISTANT_FUTURE, onSelect = { chosen += it.orEmpty() }) }
        }
    }

    @Test
    fun aTabSaysItsUnreadChatsAndShowsItsSpace() = runComposeUiTest {
        show(Nadi2FormFactor.TOUCH, space("Personal", 0), space("Work", 4))
        onNodeWithContentDescription("Personal").assertIsSelected()
        onNodeWithContentDescription("Work, 4 unread").performClick()
        assertEquals(listOf("work"), chosen)
        onNode(hasContentDescription("More Spaces", substring = true)).assertDoesNotExist()
    }

    private fun ComposeUiTest.showNeeding(form: Nadi2FormFactor, vararg spaces: ChatSpace, needing: Set<String>, origins: Map<String, String> = emptyMap(), width: Int = 390) = setContent {
        Nadi2Theme(darkTheme = false, formFactor = form, reduceMotion = true) {
            Box(Modifier.width(width.dp)) { SpaceTabs(spaces.toList(), spaces[0].spaceId.takeIf { origins.isEmpty() }, Instant.DISTANT_FUTURE, onSelect = { chosen += it.orEmpty() }, origins = origins, needsYou = { it.spaceId in needing }) }
        }
    }

    private fun ComposeUiTest.dots() = onAllNodesWithTag(NEEDS_YOU_NAME_DOT_TAG, useUnmergedTree = true).fetchSemanticsNodes()

    @Test
    fun aTabSaysThatItsSpaceNeedsYouBeforeItsUnreadChats() {
        for (form in Nadi2FormFactor.entries) runComposeUiTest {
            showNeeding(form, space("Home", 2), space("Work", 0), space("Club", 4), needing = setOf("home", "work"))
            onNodeWithContentDescription("Home, needs you, 2 unread").assertIsSelected()
            onNodeWithContentDescription("Work, needs you").assertExists()
            onNodeWithContentDescription("Club, 4 unread").assertExists()
            assertEquals(2, dots().size)
            val name = onNodeWithText("Home", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val count = onNodeWithText("2", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val dot = dots().first().boundsInRoot
            assertTrue(name.right < dot.left && dot.right < count.left, "$name $dot $count")
        }
    }

    @Test
    fun allSaysItForEachSpace() = runComposeUiTest {
        val origins = mapOf("home" to "One", "work" to "Two")
        showNeeding(Nadi2FormFactor.TOUCH, space("Home", 1), space("Work", 0), needing = setOf("work"), origins = origins)
        onNodeWithContentDescription("All, needs you, 1 unread").assertIsSelected()
        onNodeWithContentDescription("One, 1 unread").assertExists()
        onNodeWithContentDescription("Two, needs you").assertExists()
    }

    @Test
    fun theArrowSaysThatASpaceOutOfViewNeedsYou() {
        for (form in Nadi2FormFactor.entries) runComposeUiTest {
            showNeeding(form, *many, needing = setOf("book club"), width = 300)
            fun arrows() = onAllNodes(hasContentDescription("More Spaces", substring = true))
            fun said() = arrows().fetchSemanticsNodes().map { it.config[SemanticsProperties.ContentDescription].single() }
            assertTrue(said().single().startsWith("More Spaces, needs you, "), said().toString())
            // Its dot is in view at the far end, and the arrow there is gone.
            repeat(8) { if (said().size > 1 || "needs you" in said().single()) arrows().onLast().performClick() }
            assertTrue("needs you" !in said().single(), said().toString())
        }
    }

    private val many = arrayOf(space("Personal", 1), space("Work", 4), space("Family", 2), space("University", 5), space("Neighbourhood", 1), space("Book club", 3))

    @Test
    fun tabsThatDoNotFitSayWhatIsUnreadOutOfViewOnATablet() = edgesCount(Nadi2FormFactor.TOUCH)

    @Test
    fun tabsThatDoNotFitSayWhatIsUnreadOutOfViewOnAComputer() = edgesCount(Nadi2FormFactor.DESKTOP)

    private fun edgesCount(form: Nadi2FormFactor) = runComposeUiTest {
        show(form, *many)
        fun edges() = onAllNodes(hasContentDescription("More Spaces", substring = true))
        fun said() = edges().fetchSemanticsNodes().map { it.config[SemanticsProperties.ContentDescription].single() }
        // The last three at least are out of view, at the end only.
        val first = said().single()
        assertTrue(first.filter { it.isDigit() }.toInt() in 9..11, first)
        // Scrolled a part at a time, with a button at each side on the way.
        repeat(6) { if (said().size > 1 || said().single() == first) edges().onLast().performClick() }
        // At the far end the hidden ones are at the start: Personal and Work at least.
        val last = said().single()
        assertTrue(last.filter { it.isDigit() }.toInt() in 5..12, last)
    }
}
