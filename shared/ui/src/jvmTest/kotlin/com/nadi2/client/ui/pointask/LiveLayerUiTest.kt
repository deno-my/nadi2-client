package com.nadi2.client.ui.pointask

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.live.LiveLook
import com.nadi2.client.data.live.LiveRefusal
import com.nadi2.client.data.live.LiveTarget
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.ui.ProvideAppLanguage
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What is drawn of choosing a window and of the permission. */
@OptIn(ExperimentalTestApi::class)
class LiveLayerUiTest {
    private val language = Locale.getDefault()
    private val target = LiveTarget(11, 100, 5, "Notes", "Plan", ScreenBox(1_100, 100, 400, 300))
    private val did = mutableListOf<String>()
    private val view = LiveView(PointBot("a", "Rexi", "s"), "Google Gemini", { null }, isPerson = { true }, onClick = {}, onAllow = { did += "allow ${it.switching}" }, onClose = { did += "close" })
    private var pointer by mutableStateOf(DpOffset(300.dp, 200.dp))

    @AfterTest
    fun setLanguage() = Locale.setDefault(language)

    /** On the second of two screens, 1,000 points to the right of the first. */
    private fun layer(language: String = "en", width: Int = 900, height: Int = 700, text: Float = 1f, check: ComposeUiTest.() -> Unit) = runComposeUiTest {
        setContent {
            ProvideAppLanguage(language) {
                Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, text)) {
                        Box(Modifier.size(width.dp, height.dp)) { LiveLayer(view, ScreenBox(1_000, 0, width, height), { pointer }, here = true, { null }) }
                    }
                }
            }
        }
        check()
    }

    private fun ComposeUiTest.sees(text: String) = onNodeWithText(text, useUnmergedTree = true).assertExists(text)
    private fun ComposeUiTest.missing(text: String) = onNodeWithText(text, useUnmergedTree = true).assertDoesNotExist()

    private fun ask(target: LiveTarget = this.target) = LiveAsking(target).also {
        it.settled = true
        view.askedAt = ScreenPlace(1_200.0, 200.0)
        view.asking = it
    }

    @Test
    fun theWindowUnderThePointerIsNamedAndTheHintSaysWhatAClickDoes() = layer {
        view.hover = LiveLook.Seen(target)
        for (text in listOf("Notes", "Plan", "Rexi", "Click where you want the bot to start", "Esc", "cancel")) sees(text)
        view.hover = LiveLook.Refused(LiveRefusal.OwnWindow)
        sees("Live Assist works in other apps. Move Nadi Bot out of the way.")
        missing("Plan")
        view.hover = LiveLook.Refused(LiveRefusal.Private)
        sees("This window is private, so the bot can't start here.")
    }

    @Test
    fun thePermissionSaysTheSameInBothLanguages() {
        val english = listOf(
            "Let Rexi use this Mac?", "Only for this Live Assist session. You are asked every time.", "Starts in Notes, Plan", "Change", "Also allow the bot to switch apps and windows",
            "It acts without asking, including sending and deleting.", "It asks before buying or entering card details, but it may miss some.", "What it hears and sees goes to Google Gemini.",
            "Password fields, password managers and private windows stay blocked.", "AI can make mistakes. Watch what the bot does. You can stop it at any time.",
            "By clicking Allow, you agree to let the bot act on this Mac and accept the risk of its mistakes.", "Not now", "Allow",
        )
        val malay = listOf(
            "Benarkan Rexi menggunakan Mac ini?", "Untuk sesi Live Assist ini sahaja. Anda ditanya setiap kali.", "Bermula dalam Notes, Plan", "Tukar", "Benarkan juga bot bertukar aplikasi dan tetingkap",
            "Bot bertindak tanpa bertanya, termasuk menghantar dan memadam.", "Bot bertanya sebelum membeli atau mengisi butiran kad, tetapi mungkin ada yang terlepas.",
            "Apa yang bot dengar dan lihat dihantar kepada Google Gemini.", "Kata laluan, pengurus kata laluan dan tetingkap peribadi kekal disekat.",
            "AI boleh membuat kesilapan. Perhatikan apa yang bot lakukan. Anda boleh menghentikannya pada bila-bila masa.",
            "Dengan mengklik Benarkan, anda bersetuju membiarkan bot bertindak pada Mac ini dan menerima risiko kesilapannya.", "Bukan sekarang", "Benarkan",
        )
        val box = mapOf(
            "en" to listOf("Without this, it stays in this window, its tabs and the dialogs it opens.", "It can use any window or app on this Mac."),
            "ms" to listOf("Tanpa ini, bot kekal dalam tetingkap ini, tabnya dan dialog yang dibukanya.", "Bot boleh menggunakan mana-mana tetingkap atau aplikasi pada Mac ini."),
        )
        for ((language, words) in listOf("en" to english, "ms" to malay)) layer(language) {
            val asking = ask()
            words.forEach { sees(it) }
            val (off, on) = box.getValue(language)
            sees(off)
            missing(on)
            onNodeWithText(words[4]).performClick()
            assertTrue(asking.switching)
            sees(on)
            missing(off)
        }
    }

    @Test
    fun nothingIsSelectedAsItOpensAndARealKeyOnAllowWorks() = layer {
        ask()
        waitForIdle()
        fun press(keys: List<Key>) = onAllNodes(isRoot()).onFirst().performKeyInput { keys.forEach { pressKey(it) } }
        assertEquals(0, onAllNodes(isFocused()).fetchSemanticsNodes().size)
        press(listOf(Key.Enter, Key.Spacebar))
        assertEquals(emptyList(), did)
        // Change, the box, Not now, Allow.
        press(List(4) { Key.Tab } + Key.Enter)
        assertEquals(listOf("allow false"), did)
        press(listOf(Key.Spacebar))
        assertEquals(listOf("allow false", "allow false"), did)
    }

    @Test
    fun whatWasSelectedIsLeftWhenItHasToBeReadAgain() = layer {
        val asking = ask()
        waitForIdle()
        // Change, then the box.
        onAllNodes(isRoot()).onFirst().performKeyInput { repeat(2) { pressKey(Key.Tab) } }
        assertEquals(1, onAllNodes(isFocused()).fetchSemanticsNodes().size)
        asking.settled = false
        waitForIdle()
        onNodeWithText("Allow").assertIsNotEnabled()
        asking.settled = true
        waitForIdle()
        assertEquals(0, onAllNodes(isFocused()).fetchSemanticsNodes().size)
    }

    @Test
    fun aClosedWindowIsSaidAndCannotBeAllowed() = layer {
        val asking = ask()
        onNodeWithText("Allow").assertIsEnabled()
        asking.why = LiveRefusal.Closed
        sees("This window is closed. Choose another.")
        onNodeWithText("Allow").assertIsNotEnabled().performClick()
        assertEquals(emptyList(), did)
        onNodeWithText("Change").performClick()
        assertEquals(null, view.asking)
    }

    @Test
    fun aHiddenWindowIsOnlyHidden() = layer {
        ask(target.copy(hidden = true, title = ""))
        sees("Starts in Notes")
        sees("This window is hidden. It comes to the front after you click Allow.")
        onNodeWithText("Allow").assertIsEnabled()
    }

    @Test
    fun aTitleCannotPretendToBeSomethingElse() = layer {
        ask(target.copy(app = "%2\$s \uE001", title = "\uE000 x"))
        sees("Starts in %2\$s \uE001, \uE000 x")
    }

    @Test
    fun theRiskAndTheButtonsStayInSightOnASmallScreenWithLargeText() {
        for ((language, words) in listOf("en" to listOf("AI can make", "By clicking Allow", "Not now", "Allow"), "ms" to listOf("AI boleh membuat", "Dengan mengklik", "Bukan sekarang", "Benarkan"))) layer(language, 1_024, 640, text = 2f) {
            ask(target.copy(title = "A long title ".repeat(20))).why = LiveRefusal.Unclear
            waitForIdle()
            for (word in words.take(2)) onNodeWithText(word, substring = true, useUnmergedTree = true).run {
                assertIsDisplayed()
                getUnclippedBoundsInRoot().let { assertTrue(it.top >= 0.dp && it.bottom <= 640.dp, "$word $it") }
            }
            for (word in words.drop(2)) onNodeWithText(word).run {
                assertIsDisplayed()
                val button = getUnclippedBoundsInRoot()
                val drawn = mutableListOf<TextLayoutResult>()
                onNodeWithText(word, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(drawn) }
                assertTrue(button.bottom <= 640.dp && button.right <= 1_024.dp, "$word $button")
                assertFalse(drawn.single().didOverflowHeight, "$word is cut off")
            }
        }
    }

    @Test
    fun everyRefusalHasItsWordsInBothLanguages() {
        val said = listOf("en", "ms").map { language ->
            val texts = mutableMapOf<LiveRefusal, String>()
            runComposeUiTest { setContent { ProvideAppLanguage(language) { for (why in LiveRefusal.entries) texts[why] = refusalText(why, chosen = true) } } }
            texts
        }
        for (why in LiveRefusal.entries) assertTrue(said[0].getValue(why).length > 10 && said[0][why] != said[1][why], "$why")
        assertEquals(LiveRefusal.entries.size - 1, said[0].values.toSet().size, "only closed and restarted say the same")
    }

    @Test
    fun aSessionThatEndedInSilenceSaysSoAndNotThatItDidNotStart() {
        val said = mapOf("en" to listOf("Live Assist ended", "You didn't speak, type or click for 10 minutes."), "ms" to listOf("Live Assist telah tamat", "Anda tidak bercakap, menaip atau mengklik selama 10 minit."))
        for ((language, texts) in said) runComposeUiTest {
            setContent { ProvideAppLanguage(language) { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { LiveNotStarted(LiveRefusal.Silent) } } }
            texts.forEach { sees(it) }
            missing("Live Assist didn't start")
        }
    }
}
