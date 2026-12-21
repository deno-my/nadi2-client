package com.nadi2.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.ui.pages.LocalPageHost
import com.nadi2.client.ui.pages.PageHost
import com.nadi2.client.ui.pages.PageRequest
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** On a phone a saved page lies over its chat, and a swipe from the left edge leads back to the chat, not past it. */
@OptIn(ExperimentalTestApi::class)
class PageSwipeUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun stop() = scope.cancel()

    @Test
    fun aSwipeFromTheEdgeClosesThePageAndStaysInTheChat() = runComposeUiTest {
        val host = PageHost { Nadi2Result.Failure(Nadi2Error.Network("made up")) }
        var left = 0
        val store = FakeChat(listOf(FakeChat.message("m1", 1, "user", "Put the plan on a page."))).store(scope).also { it.start() }
        setContent {
            CompositionLocalProvider(LocalPageHost provides host) {
                Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) {
                    val pages = listOf(
                        PhonePage("list") {},
                        PhonePage("chat") { ChatScreen(store, ChatHeader(title = "Nadi", botColor = "#FF781C", group = false, avatar = {}), wide = false, onBack = {}) },
                    )
                    PhonePages(pages, onBack = { left++ }, swipes = host.request == null)
                }
            }
        }
        waitUntil(timeoutMillis = 5_000) { !store.state.value.loading }
        host.open(PageRequest("p1", "Penang weekend", null))
        waitForIdle()
        onNodeWithText("Penang weekend").assertExists()

        fun swipe() = onRoot().performTouchInput {
            down(Offset(4f, height / 3f))
            repeat(10) { moveBy(Offset(width * 0.08f, 0f)) }
            up()
        }
        swipe()
        waitForIdle()
        assertNull(host.request, "the page is closed")
        assertEquals(0, left, "the chat is still open")
        onNodeWithText("Put the plan on a page.").assertExists()
        onNodeWithText("Penang weekend").assertDoesNotExist()

        swipe()
        waitForIdle()
        assertEquals(1, left, "the next swipe leaves the chat")
    }
}
