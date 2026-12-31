package com.nadi2.client.ui.spaces

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** The way from an answer to the picture it answers, in a chat of a Space that is not the first. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class ReplyJumpInSpaceUiTest {
    private val home = FakeHome()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(OneMainThread)
        home.hasSpaces("Personal", "Work", "School")
        home.files["art_1"] = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(60, 40, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()
        for (space in listOf("Personal", "Work")) {
            home.answer("${idOf(space)}:/thread", """{"threadId":"t-$space","cursor":99,"olderCursor":40,"messages":[${page(space, 40, 69)},${answer(space)}],"activeRuns":[]}""")
            home.answer("${idOf(space)}:/thread/messages", older(space))
        }
    }

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun said(space: String, n: Int, blocks: String, extra: String = "") =
        """{"id":"m$n","threadId":"t-$space","seq":$n,"role":"${if (n % 2 == 0) "user" else "bot"}","blocks":[$blocks],$extra"createdAt":"2026-12-09T10:00:00.000Z"}"""

    private fun page(space: String, from: Int, to: Int) = (from..to).joinToString(",") { said(space, it, """{"kind":"text","text":"$space message $it"}""") }

    /** The page before the loaded one. The picture is message 12, under words that find it. */
    private fun older(space: String) = """{"threadId":"t-$space","olderCursor":null,"messages":[${page(space, 10, 11)},${
        said(space, 12, """{"kind":"text","text":"$space photo"},{"kind":"image","artifactId":"art_1","name":"IMG_1.png","mimeType":"image/png"}""")
    },${page(space, 13, 39)}]}"""

    private fun answer(space: String) = said(
        space, 70, """{"kind":"text","text":"$space answer"}""",
        """"replyToMessageId":"m12","replyPreview":{"role":"user","text":"","attachment":{"kind":"image","artifactId":"art_1","mimeType":"image/png","name":"IMG_1.png"}},""",
    )

    private val line = hasContentDescription("Picture, Show in chat") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    private fun ComposeUiTest.press(name: String) {
        onAllNodes((hasContentDescription(name) or hasText(name)) and hasClickAction()).onFirst().performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.openWork(form: Nadi2FormFactor) {
        if (form == Nadi2FormFactor.TOUCH) chooseSpace("Work") else press("Work")
        press("Work bot")
        waitFor("Work answer")
        waitForIdle()
    }

    private fun ComposeUiTest.pressTheLine(form: Nadi2FormFactor) {
        if (form == Nadi2FormFactor.DESKTOP) onNode(line).performMouseInput { click() } else onNode(line).performTouchInput { click() }
    }

    private fun ComposeUiTest.isInSight(text: String) = runCatching { onNodeWithText(text).assertIsDisplayed() }.isSuccess

    private fun open(form: Nadi2FormFactor, test: ComposeUiTest.() -> Unit) = home.open(form, chat = null, shown = "Personal bot", test = test)

    @Test
    fun itLeadsToThePictureAndStaysInTheSpace() {
        for (form in Nadi2FormFactor.entries) open(form) {
            openWork(form)
            assertFalse(shows("Work photo"))
            pressTheLine(form)
            waitUntil("$form", 8_000) { isInSight("Work photo") }
            waitForIdle()
            assertEquals(setOf<String?>("work"), home.askedIn("/thread/messages").toSet(), "$form")
            assertFalse(shows("Personal photo"))
            if (form == Nadi2FormFactor.DESKTOP) {
                // Under the tabs and the bar with the chat's name.
                assertTrue(onNodeWithText("Work photo").fetchSemanticsNode().boundsInRoot.top >= 88f)
                onNodeWithContentDescription("Work").assertIsSelected()
            } else {
                press("Back")
                waitFor("Work bot")
                assertEquals("Work, opens the Spaces menu", saidOfSpaces())
            }
        }
    }

    /** The tab changes while the page with the picture is still being read. */
    @Test
    fun aTabThatIsPressedMeanwhileWins() {
        val late = Held(older("Work")).also { home.answers["work:/thread/messages"] = it }
        open(Nadi2FormFactor.DESKTOP) {
            press("Personal bot")
            waitFor("Personal answer")
            openWork(Nadi2FormFactor.DESKTOP)
            pressTheLine(Nadi2FormFactor.DESKTOP)
            waitUntil("the older page is asked for", 5_000) { "work" in home.askedIn("/thread/messages") }
            press("Personal")
            waitFor("Personal answer")
            late.letGo()
            mainClock.advanceTimeBy(4_000)
            waitForIdle()
            assertTrue(isInSight("Personal answer"))
            assertFalse(shows("Work photo") || shows("Personal photo"))
            assertFalse(shows("That message is no longer in the chat."))
            onNodeWithContentDescription("Personal").assertIsSelected()
        }
    }
}
