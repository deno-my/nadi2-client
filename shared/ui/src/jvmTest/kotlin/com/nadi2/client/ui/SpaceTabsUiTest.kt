package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSpace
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

    private val many = arrayOf(space("Personal", 1), space("Work", 4), space("Family", 2), space("University", 5), space("Neighbourhood", 1), space("Book club", 3))

    @Test
    fun tabsThatDoNotFitSayWhatIsUnreadOutOfViewOnAPhone() = edgesCount(Nadi2FormFactor.TOUCH)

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

    @Test
    fun onlyTheTooltipOfATabNamesItsShortcut() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP, space("Personal", 0), space("Work", 0))
        onNodeWithText("Work \u23182").assertDoesNotExist()
        onNodeWithContentDescription("Work").performMouseInput { moveTo(center) }
        mainClock.advanceTimeBy(1_000)
        onNodeWithText("Work \u23182").assertExists()
    }
}
