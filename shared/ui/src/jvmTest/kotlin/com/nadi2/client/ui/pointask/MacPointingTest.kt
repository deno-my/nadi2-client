package com.nadi2.client.ui.pointask

import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.point.PointAnswer
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.PointHover
import com.nadi2.client.data.point.PointMessage
import com.nadi2.client.data.point.PointReader
import com.nadi2.client.data.point.PointRefusal
import com.nadi2.client.data.point.PointSending
import com.nadi2.client.data.point.PointedAt
import com.nadi2.client.data.point.PointedElement
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.thread.ThreadStores
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import java.awt.Canvas
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

/** From the shortcut to the end of pointing, without a window. */
@OptIn(ExperimentalCoroutinesApi::class)
class MacPointingTest {
    private val did = mutableListOf<String>()
    private val bots = MutableStateFlow<List<PointBot>?>(listOf(PointBot("a", "Shop helper", "s"), PointBot("b", "Rexi", "s")))
    private val needs = mutableListOf<PointAskNeed?>()
    private var place = ScreenPlace(10.0, 10.0)
    private var locked = false

    private val screens = object : PointScreens {
        var view: PointView? = null
        var other = false

        override fun prepare() {
            did += "prepare"
        }

        override suspend fun open(view: PointView): List<Long> {
            did += "open"
            this.view = view
            return listOf(41, 42)
        }

        override fun pointerAt(place: ScreenPlace) = Unit
        override fun changed() = other
        override fun close() {
            did += "close"
            view = null
        }
    }

    private val reader = object : PointReader {
        var atBegin: PointRefusal? = null
        var refusal: PointRefusal? = null
        var stuck = false
        var layers = emptyList<Long>()

        override suspend fun begin(): PointRefusal? {
            did += "front"
            if (stuck) awaitCancellation()
            return atBegin
        }

        override suspend fun at(place: ScreenPlace, layers: List<Long>): PointAnswer {
            this.layers = layers
            return refusal?.let(PointAnswer::Refused)
                ?: PointAnswer.Seen(PointedAt(1, "Notes", "Plan", ScreenBox(0, 0, 100, 100), listOf(PointedElement("AXStaticText", "Milk", box = ScreenBox(0, 0, 50, 20)))))
        }

        override suspend fun restore() {
            did += "restore"
        }
    }

    /** What the server was sent, and what it answers. */
    private val sent = mutableListOf<String>()
    private var answer = HttpStatusCode.OK to """{"taskId":"k1","runId":"r1","seq":4}"""
    private var served = true
    private var here = true
    private val asks = MutableStateFlow(false)
    private lateinit var stores: ThreadStores

    private fun messageOf(test: TestScope, bot: PointBot): PointMessage? {
        val engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(test.testScheduler)
            addHandler { request ->
                sent += (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
                respond(answer.second, answer.first, headersOf(HttpHeaders.ContentType, "application/json"))
            }
        }
        val api = Nadi2AppApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = engine))
        return if (here) PointMessage.to(stores, bot.id, asks) { ThreadStore(api, ChatTarget(botId = bot.id), it) } else null
    }

    private fun test(check: TestScope.(MacPointing) -> Unit) = runTest {
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        stores = ThreadStores(scope)
        try {
            check(
                MacPointing(
                    scope, reader, bots, screens, { place }, { locked }, messages = { if (served) { bot -> messageOf(this, bot) } else null }, faceOf = { null },
                    openApp = { did += "app" + it?.id.orEmpty() }, missing = needs::add,
                ),
            )
        } finally {
            // Following the pointer never ends by itself, and a failed test would wait for it.
            scope.cancel()
        }
    }

    /** Also gives the look at the lock, which is off the drawing thread, the time to end. */
    private fun TestScope.wait(millis: Long = 100) = repeat(2) {
        advanceTimeBy(millis)
        Thread.sleep(30)
        advanceTimeBy(1)
    }

    @Test
    fun theShortcutOpensTheLayerAndClosesItAgain() = test { pointing ->
        pointing.toggle()
        wait()
        assertEquals(listOf("front", "open"), did, "the app in front is remembered before anything is over it")
        assertEquals(listOf<PointAskNeed?>(null), needs)
        val view = assertNotNull(screens.view)
        assertIs<PointHover.Thing>(view.pointing.state.value.hover)
        assertEquals(listOf(41L, 42L), reader.layers, "the layers are looked through")
        place = ScreenPlace(12.0, 10.0)
        wait()
        assertEquals(place, view.pointer)
        pointing.toggle()
        wait()
        assertEquals(listOf("front", "open", "close", "restore"), did)
        pointing.toggle()
        wait()
        assertNotNull(screens.view, "and it opens again")
    }

    @Test
    fun escapeClosesAndTabChangesTheBot() = test { pointing ->
        pointing.toggle()
        wait()
        val view = screens.view!!
        view.press(PointKey.ChangeBot(1))
        assertEquals("b", view.pointing.state.value.bot.id)
        view.press(PointKey.Close)
        wait()
        assertEquals(listOf("close", "restore"), did.takeLast(2))
    }

    /** Opens the layer, picks what is under the pointer and writes [text] in the question. */
    private fun TestScope.asked(pointing: MacPointing, text: String = "Why?"): PointView {
        pointing.toggle()
        wait()
        val view = screens.view!!
        view.pointing.click(place, more = false)
        wait()
        view.box.writing.text.setTextAndPlaceCursorAtEnd(text)
        return view
    }

    private fun PointView.press(code: Int, held: Int = 0) = press(KeyEvent(Canvas(), KeyEvent.KEY_PRESSED, 0, held, code, KeyEvent.CHAR_UNDEFINED))

    @Test
    fun aPickOrTypingOpensTheQuestionAndThePointerIsNotFollowedAnyMore() = test { pointing ->
        for (end in listOf<(PointView) -> Unit>({ it.pointing.click(place, more = false) }, { it.press(KeyEvent.VK_ENTER) }, { it.box.onType() })) {
            pointing.toggle()
            wait()
            val view = screens.view!!
            end(view)
            wait()
            assertTrue(view.box.writing.open)
            assertNull(view.pointing.state.value.hover, "nothing is outlined but what was picked")
            val before = place
            place = ScreenPlace(before.x + 5, before.y)
            wait()
            assertEquals(before, view.pointer)
            assertNotNull(screens.view, "the layer stays")
            pointing.toggle()
            wait()
        }
        assertTrue(sent.isEmpty(), "nothing left the Mac")
    }

    @Test
    fun enterSendsWhatWasPickedOnceAndClosesTheLayer() = test { pointing ->
        val view = asked(pointing)
        assertFalse(view.press(KeyEvent.VK_ENTER, InputEvent.SHIFT_DOWN_MASK), "a new line, which is the field's")
        repeat(3) { view.press(KeyEvent.VK_ENTER) }
        wait()
        assertTrue(""""botId":"a"""" in sent.single() && """"pointSources":[{"app":"Notes","role":"text","label":"Milk","text":"Milk"""" in sent.single(), sent.single())
        assertNull(screens.view)
        assertEquals(listOf("close", "restore"), did.takeLast(2))
    }

    @Test
    fun aQuestionWithoutWordsIsNotSent() = test { pointing ->
        val view = asked(pointing, " ")
        view.press(KeyEvent.VK_ENTER)
        wait()
        assertTrue(sent.isEmpty())
        assertNotNull(screens.view)
    }

    @Test
    fun aFailedQuestionStaysWithItsWordsAndCanBeSentAgain() = test { pointing ->
        val good = answer
        answer = HttpStatusCode.BadRequest to """{"code":"POINT_SOURCE_REFUSED","status":400,"message":"No"}"""
        val view = asked(pointing)
        view.press(KeyEvent.VK_ENTER)
        wait()
        assertIs<PointSending.Failed>(view.box.writing.sending)
        assertEquals("Why?", view.box.writing.text.text.toString())
        assertNotNull(screens.view)
        answer = good
        view.press(KeyEvent.VK_ENTER)
        wait()
        assertEquals(2, sent.size)
        assertNull(screens.view)
    }

    @Test
    fun escapeAfterAFailureGivesTheQuestionUp() = test { pointing ->
        answer = HttpStatusCode.BadRequest to """{"code":"POINT_SOURCE_REFUSED","status":400,"message":"No"}"""
        val view = asked(pointing)
        view.press(KeyEvent.VK_ENTER)
        wait()
        assertTrue(view.press(KeyEvent.VK_ESCAPE))
        wait()
        assertEquals(listOf("close", "restore"), did.takeLast(2))
        assertTrue(stores.open("a") { ThreadStore(Nadi2AppApi(AppApiTransport(Nadi2Config(), { null })), ChatTarget("a"), it) }.state.value.messages.isEmpty())
    }

    @Test
    fun aBotThatIsGoneIsSaid() = test { pointing ->
        here = false
        val view = asked(pointing)
        view.press(KeyEvent.VK_ENTER)
        wait()
        assertIs<PointSending.Failed>(view.box.writing.sending)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun whatTheAppAsksBeforeSendingIsAnsweredInTheApp() = test { pointing ->
        asks.value = true
        val view = asked(pointing)
        view.press(KeyEvent.VK_ENTER)
        wait()
        assertNull(screens.view)
        assertEquals(listOf("close", "appa"), did.takeLast(2), "at the chat of the bot, and the other app is not brought back")
    }

    @Test
    fun whileAnInputMethodWritesItsKeysAreItsOwn() = test { pointing ->
        val view = asked(pointing, "")
        view.box.writing.text.compose("ni")
        for (key in listOf(KeyEvent.VK_ENTER, KeyEvent.VK_ESCAPE, KeyEvent.VK_TAB)) assertFalse(view.press(key))
        wait()
        assertTrue(sent.isEmpty())
        assertNotNull(screens.view)
    }

    @Test
    fun aServerThatTakesNoSuchQuestionIsSaidBeforeAnythingOpens() = test { pointing ->
        served = false
        pointing.toggle()
        wait()
        assertTrue(did.isEmpty())
        assertEquals(listOf<PointAskNeed?>(PointAskNeed.SERVER), needs)
    }

    @Test
    fun signedOutItOpensTheAppInstead() = test { pointing ->
        bots.value = null
        pointing.toggle()
        wait()
        assertEquals(listOf("app"), did)
        bots.value = emptyList()
        pointing.toggle()
        wait()
        assertEquals(listOf("app"), did)
        assertEquals(listOf<PointAskNeed?>(PointAskNeed.BOT), needs)
    }

    @Test
    fun withoutThePermissionItSaysSoInsteadOfOpening() = test { pointing ->
        reader.atBegin = PointRefusal.NO_PERMISSION
        pointing.toggle()
        wait()
        assertEquals(listOf("front"), did)
        assertEquals(listOf<PointAskNeed?>(PointAskNeed.ACCESSIBILITY), needs)
    }

    @Test
    fun aPermissionTakenAwayClosesItAndSaysSo() = test { pointing ->
        pointing.toggle()
        wait()
        reader.refusal = PointRefusal.NO_PERMISSION
        place = ScreenPlace(30.0, 10.0)
        wait()
        assertEquals("close", did.last())
        assertEquals(PointAskNeed.ACCESSIBILITY, needs.last())
    }

    @Test
    fun aHelperThatDoesNotAnswerDoesNotKeepItClosed() = test { pointing ->
        reader.stuck = true
        pointing.toggle()
        wait(300)
        assertNotNull(screens.view)
    }

    @Test
    fun itClosesWhenTheScreenGoesAway() = test { pointing ->
        val gone = mapOf<String, () -> Unit>(
            "locked" to { locked = true }, "another screen" to { screens.other = true }, "sleep" to pointing::close, "signed out" to { bots.value = null },
        )
        val signedIn = bots.value
        for ((what, happen) in gone) {
            locked = false
            screens.other = false
            bots.value = signedIn
            did.clear()
            pointing.toggle()
            wait()
            assertNotNull(screens.view, what)
            happen()
            wait(600)
            assertNull(screens.view, what)
            assertFalse("restore" in did, "$what: no app is brought to the front")
        }
    }

    @Test
    fun theLayersAreMadeAheadOnceTheyCanBeUsed() = test { pointing ->
        val on = MutableStateFlow(false)
        val signedIn = bots.value
        bots.value = null
        pointing.prepare(on)
        wait()
        on.value = true
        wait()
        assertTrue(did.isEmpty(), "nobody is signed in")
        bots.value = signedIn
        wait()
        assertEquals(listOf("prepare"), did)
    }

    @Test
    fun aLockedScreenIsLeftAlone() = test { pointing ->
        reader.atBegin = PointRefusal.LOCKED
        pointing.toggle()
        wait()
        assertEquals(listOf("front"), did)
        assertTrue(needs.isEmpty())
    }
}

/** Writes [letters] as an input method does before the person has chosen what they stand for. Compose keeps that to itself. */
private fun TextFieldState.compose(letters: String) {
    val write: (TextFieldBuffer) -> Unit = { buffer ->
        buffer.append(letters)
        TextFieldBuffer::class.java.methods.first { it.name.startsWith("setComposition\$") && it.parameterCount == 3 }.invoke(buffer, 0, letters.length, null)
    }
    TextFieldState::class.java.methods.first { it.name.startsWith("editWithNoSideEffects\$") }.invoke(this, write)
}
