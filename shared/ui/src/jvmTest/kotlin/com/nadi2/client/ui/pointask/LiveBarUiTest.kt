package com.nadi2.client.ui.pointask

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.live.LiveAsk
import com.nadi2.client.data.live.LiveDoing
import com.nadi2.client.data.live.LiveNote
import com.nadi2.client.data.live.LiveNow
import com.nadi2.client.data.live.LiveQuestion
import com.nadi2.client.data.live.LiveStep
import com.nadi2.client.data.live.LiveTarget
import com.nadi2.client.data.live.LiveYes
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.ui.ProvideAppLanguage
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the bar and the question show, and what can be pressed. */
@OptIn(ExperimentalTestApi::class)
class LiveBarUiTest {
    private val language = Locale.getDefault()
    private val target = LiveTarget(11, 100, 5, "Safari", "New order", ScreenBox(0, 0, 400, 300))
    private val now = LiveNow(LiveYes(target.copy(app = "Mail", title = "Inbox"), "a", "s", switching = false), target, LiveDoing.Working)
    private val question = LiveQuestion(7, LiveAsk.Buys, "Coffee beans (6)", "RM 476.00", "bekal.example", LiveStep.Click("Place order"), "Safari", null)
    private val did = mutableListOf<String>()
    private val view = LiveBarView(PointBot("a", "Shop helper", "s"), { null }, now, isPerson = { true }, { did += "stop" }, { did += "resume" }, { did += "allow ${it.number}" }, { did += "deny" })

    @AfterTest
    fun setLanguage() = Locale.setDefault(language)

    private fun bar(language: String = "en", width: Int = 1_000, height: Int = 700, text: Float = 1f, check: ComposeUiTest.() -> Unit) = runComposeUiTest {
        setContent {
            ProvideAppLanguage(language) {
                Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, text)) {
                        Box(Modifier.size(width.dp, height.dp)) { Box(Modifier.fillMaxWidth(), Alignment.TopCenter) { LiveBar(view, DpOffset(width.dp, height.dp)) { null } } }
                    }
                }
            }
        }
        check()
    }

    private fun ComposeUiTest.sees(vararg texts: String) = texts.forEach { onNodeWithText(it, substring = true, useUnmergedTree = true).assertIsDisplayed() }
    private fun ComposeUiTest.missing(vararg texts: String) = texts.forEach { onNodeWithText(it, substring = true, useUnmergedTree = true).assertDoesNotExist() }
    private fun ComposeUiTest.pressable() = onAllNodes(hasClickAction()).fetchSemanticsNodes().map { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("")
            ?: node.children.firstNotNullOf { it.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("") }
    }

    @Test
    fun itSaysWhereTheBotIsNowAndWhatItDoes() = bar {
        sees("Live Assist", "Working", "Safari, New order", "Stop")
        missing("Mail", "Continue")
        for ((doing, word) in listOf(LiveDoing.Listening to "Listening", LiveDoing.NeedsYou to "Needs you", LiveDoing.Paused to "Paused")) {
            view.now = now.copy(doing = doing)
            sees(word)
        }
        view.now = now.copy(place = target.copy(title = ""))
        sees("Safari")
        view.now = now.copy(place = null)
        sees("The window closed")
    }

    /** Nothing there changes whether the bot may switch. */
    @Test
    fun thereIsNothingToPressButTypingTheMicrophoneStopAndContinueInAPause() = bar {
        val always = listOf("Type to the bot", "Microphone", "Stop")
        for (switching in listOf(false, true)) for (doing in LiveDoing.entries.filter { it != LiveDoing.Paused && it != LiveDoing.NeedsYou }) {
            view.now = now.copy(yes = now.yes.copy(switching = switching), doing = doing)
            view.note = LiveNote.CannotSwitch("Numbers")
            waitForIdle()
            assertEquals(always, pressable())
        }
        view.now = now.copy(doing = LiveDoing.Paused)
        waitForIdle()
        assertEquals(listOf("Continue") + always, pressable())
        onNodeWithText("Continue").performClick()
        onNodeWithText("Stop").performClick()
        assertEquals(listOf("resume", "stop"), did)
    }

    @Test
    fun theNotesSayWhatWasDone() = bar {
        val notes = mapOf(
            LiveNote.Clicked("Send", "Mail") to "Just now  Clicked “Send” in Mail",
            LiveNote.Clicked(null, "Mail") to "Just now  Clicked a button with no name in Mail",
            LiveNote.Changed("Milk, 1 litre", "4", "12") to "Just now  Changed “Milk, 1 litre” from 4 to 12",
            LiveNote.Filled("Name", "Safari") to "Just now  Filled in “Name” in Safari",
            LiveNote.Pressed("Return", "Notes") to "Just now  Pressed Return in Notes",
            LiveNote.Switched("Numbers") to "Just now  Switched to Numbers",
            LiveNote.CannotSwitch("Numbers") to "Shop helper  I can’t switch to Numbers in this session. To allow it, press Stop, start again and tick “Also allow the bot to switch apps and windows”.",
            LiveNote.CannotSwitch(null) to "Shop helper  I can’t switch apps or windows in this session. To allow it, press Stop, start again and tick “Also allow the bot to switch apps and windows”.",
            LiveNote.Password to "Shop helper  I can’t fill in passwords. Type it yourself, then say “continue”.",
            LiveNote.TookOver(true) to "You moved the mouse  Say “continue” or press Continue to go on.",
            LiveNote.TookOver(false) to "You used the keyboard  Say “continue” or press Continue to go on.",
        )
        for ((note, text) in notes) {
            view.note = note
            onNodeWithText(text).assertIsDisplayed()
        }
    }

    @Test
    fun aMinuteBeforeItEndsTheLineSaysSo() {
        val ending = mapOf("en" to "Still there?  Live Assist ends within a minute unless you speak, type or click.", "ms" to "Masih di situ?  Live Assist akan tamat dalam masa seminit melainkan anda bercakap, menaip atau mengklik.")
        for ((language, text) in ending) bar(language) {
            for (note in listOf(null, LiveNote.Clicked("Send", "Mail"), LiveNote.CannotSwitch("Numbers"))) {
                view.now = now.copy(endsSoon = true)
                view.note = note
                onNodeWithText(text).assertIsDisplayed()
                missing("Mail", "Numbers")
            }
            view.now = now
            view.note = null
            waitForIdle()
            missing(text)
        }
    }

    @Test
    fun whyItIsPausedAndAnOpenQuestionStayWhenItEndsSoon() = bar {
        val ending = "Live Assist ends within a minute unless you speak, type or click."
        view.now = now.copy(doing = LiveDoing.Paused, endsSoon = true)
        view.note = LiveNote.TookOver(true)
        onNodeWithText("You moved the mouse  Say “continue” or press Continue to go on. $ending").assertIsDisplayed()
        view.note = LiveNote.Password
        onNodeWithText("Shop helper  I can’t fill in passwords. Type it yourself, then say “continue”. $ending").assertIsDisplayed()
        view.note = null
        view.now = now.copy(doing = LiveDoing.NeedsYou, question = question, endsSoon = true)
        sees("Place this order?", "Allow once", "Deny")
        missing(ending)
    }

    /** Its window never has the keyboard either: see [PointWindowTest]. */
    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun noKeyAnswersTheQuestion() = bar {
        view.now = now.copy(doing = LiveDoing.NeedsYou, question = question)
        view.settled = true
        waitForIdle()
        for (key in listOf(Key.Enter, Key.NumPadEnter, Key.Spacebar, Key.Escape, Key.Y)) onRoot().performKeyInput { pressKey(key) }
        waitForIdle()
        assertEquals(emptyList(), did)
    }

    @Test
    fun theQuestionShowsWhatWasReadAndCanBeAnsweredOnceItSettled() = bar {
        view.now = now.copy(doing = LiveDoing.NeedsYou, question = question)
        sees("Place this order?", "Coffee beans (6)", "RM 476.00", "bekal.example", "Click “Place order” in Safari", "not your voice")
        onNodeWithText("Allow once").assertIsNotEnabled()
        onNodeWithText("Allow once").performClick()
        assertEquals(emptyList(), did)
        view.settled = true
        onNodeWithText("Allow once").assertIsEnabled().performClick()
        onNodeWithText("Deny").performClick()
        assertEquals(listOf("allow 7", "deny"), did)
        view.now = now.copy(question = question.copy(ask = LiveAsk.MayBuy, total = null, step = LiveStep.Click(null)))
        sees("This may buy something. Go on?", "Not found on the page", "Click a button with no name in Safari")
        view.now = now.copy(question = question.copy(ask = LiveAsk.CardDetails, step = LiveStep.Fill("Card number")))
        sees("Enter these card details?", "Fill in “Card number” in Safari", "nothing is entered")
    }

    @Test
    fun theAnswersStayInSightWithLargeTextOnASmallScreen() {
        view.now = now.copy(doing = LiveDoing.NeedsYou, question = question)
        for (language in listOf("en", "ms")) bar(language, 960, 540, 2f) {
            for (text in if (language == "en") listOf("Deny", "Allow once", "Stop") else listOf("Tolak", "Benarkan sekali", "Henti")) {
                val box = onNodeWithText(text).assertIsDisplayed().getUnclippedBoundsInRoot()
                assertTrue(box.top >= 0.dp && box.bottom <= 540.dp && box.left >= 0.dp && box.right <= 960.dp, "$text at $box")
            }
        }
    }
}
