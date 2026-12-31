package com.nadi2.client.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.nadi2.client.ui.spaces.openSearch
import com.nadi2.client.ui.theme.Nadi2FormFactor
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** A message a search finds in a group opens that group, in the whole app. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class GroupFoundUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val list = FakeHome.spaces(bots = listOf(FakeHome.bot("a", "Writer")))
    private val withGroup = list.replace(
        """"hasGuests":false,"groups":[]""",
        """"hasGuests":false,"groups":[{"id":"g","spaceId":"home","name":"Penang trip","pinned":false,"sectionId":null,"members":[{"botId":"a","name":"Writer","color":"#2A92FE"}],"preview":"hi","unread":false,"updatedAt":"2026-12-24T01:00:00Z"}]""",
    ).also { check(it != list) }

    private fun home() = FakeHome().apply {
        answer("/search", """{"hits":[{"kind":"message","groupId":"g","groupName":"Penang trip","title":"Penang trip","snippet":"three **hotels** by the ferry","messageId":"m1","seq":1}]}""")
    }

    private fun ComposeUiTest.openWhatIsFound(form: Nadi2FormFactor) {
        if (form == Nadi2FormFactor.TOUCH) openSearch("Search")
        onAllNodes(hasSetTextAction()).onFirst().performTextInput("hotels")
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasText("three hotels", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        onAllNodes(hasText("three hotels", substring = true) and hasClickAction()).onFirst().performClick()
        waitFor("Message Penang trip")
        waitFor("Here is the plan")
    }

    @Test
    fun aMessageFoundInAGroupOpensTheGroup() {
        for (form in Nadi2FormFactor.entries) home().apply { answer("/spaces", withGroup) }.open(form, chat = null) { openWhatIsFound(form) }
    }

    @Test
    fun aGroupTheListDoesNotHaveYetOpensToo() {
        val home = home().apply { answer("/spaces", list) }
        home.open(Nadi2FormFactor.TOUCH, chat = null) {
            home.answer("/spaces", withGroup)
            val before = home.listAsked
            openWhatIsFound(Nadi2FormFactor.TOUCH)
            assertTrue(home.listAsked > before)
        }
    }
}
