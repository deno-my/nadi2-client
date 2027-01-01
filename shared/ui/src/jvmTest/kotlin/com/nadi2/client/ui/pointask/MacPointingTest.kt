package com.nadi2.client.ui.pointask

import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.point.PanelAsks
import com.nadi2.client.data.point.PanelInUse
import com.nadi2.client.data.point.PointAnswer
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.PointHover
import com.nadi2.client.data.point.PointPicture
import com.nadi2.client.data.point.PointTaken
import com.nadi2.client.data.point.PointChat
import com.nadi2.client.data.point.PointReader
import com.nadi2.client.data.point.PointRefusal
import com.nadi2.client.data.point.PointSending
import com.nadi2.client.data.point.PointedAt
import com.nadi2.client.data.point.PointedElement
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.PictureApi
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.thread.ThreadStores
import com.nadi2.client.ui.speech.Dictation
import com.nadi2.client.ui.speech.DictationProblem
import com.nadi2.client.ui.speech.FakeVoiceTyping
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import java.awt.Canvas
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** A picture in one colour. */
internal fun pngOf(width: Int, height: Int): ByteArray = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()

/** From the shortcut to the end of pointing, without a window. */
@OptIn(ExperimentalCoroutinesApi::class)
class MacPointingTest {
    private val did = mutableListOf<String>()
    private val bots = MutableStateFlow<List<PointBot>?>(listOf(PointBot("a", "Shop helper", "s"), PointBot("b", "Rexi", "s")))
    private val needs = mutableListOf<PointAskNeed?>()
    private val voice = FakeVoiceTyping()

    /** The bots whose chats it was made for. */
    private val voices = mutableListOf<String>()
    private var place = ScreenPlace(10.0, 10.0)
    private var locked = false
    private var held = true
    private val logged = mutableListOf<String>()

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
        override suspend fun makeWay(): Way? {
            did += "layer away"
            return Way(hadKeyboard = true) { did += "layer back" }
        }

        override fun close() {
            did += "close"
            view = null
        }
    }

    private val answers = object : AnswerScreen {
        var panel: AnswerPanel? = null
        var about: ScreenBox? = null

        override fun prepare() = Unit
        override fun open(panel: AnswerPanel, about: ScreenBox) {
            did += "answer"
            this.panel = panel
            this.about = about
        }

        override fun hide() {
            did += "hide"
        }

        override fun show() {
            did += "show"
        }

        /** Has the keyboard as it opens, and is here. */
        var keyboard = true
        var at = ScreenBox(200, 200, 560, 464)

        override suspend fun hasKeyboard() = keyboard
        override suspend fun isInTheWay(at: ScreenPlace?) = panel != null && (keyboard || at != null && at in this.at)
        override suspend fun makeWay(at: ScreenPlace?): Way? {
            if (panel == null || !keyboard && (at == null || at !in this.at)) return null
            did += "away"
            val had = keyboard
            keyboard = false
            return Way(had) { withKeyboard ->
                did += "back"
                keyboard = withKeyboard
            }
        }

        override fun stayInSight() = Unit
        override fun close() {
            did += "gone"
            panel = null
        }
    }

    private val reader = object : PointReader {
        var atBegin: PointRefusal? = null
        var refusal: PointRefusal? = null
        var stuck = false
        var layers = emptyList<Long>()

        /** Whether it still keeps the helper. */
        var keeps = false

        override suspend fun begin(): PointRefusal? {
            keeps = true
            did += "front"
            if (stuck) awaitCancellation()
            return atBegin
        }

        override suspend fun at(place: ScreenPlace, layers: List<Long>): PointAnswer {
            this.layers = layers
            return refusal?.let(PointAnswer::Refused)
                ?: PointAnswer.Seen(PointedAt(1, "Notes", "Plan", ScreenBox(0, 0, 100, 100), listOf(PointedElement("AXStaticText", "Milk", box = ScreenBox(0, 0, 50, 20)))))
        }

        var taken: PointTaken = PointTaken.Picture(PointPicture(pngOf(200, 100), 200, 100), "Notes", 1, "Plan", null, null)
        val areas = mutableListOf<Pair<ScreenBox, List<Long>>>()
        var takes = 0L

        override suspend fun take(area: ScreenBox, layers: List<Long>): PointTaken {
            areas += area to layers
            delay(takes)
            return taken
        }

        override suspend fun restore() {
            assertTrue(keeps, "it has to know where to go back to")
            did += "restore"
        }

        override suspend fun end() {
            keeps = false
        }
    }

    /** What the server was sent, and what it answers. */
    private val sent = mutableListOf<String>()
    private var answer = HttpStatusCode.OK to """{"taskId":"k1","runId":"r1","seq":4}"""
    private var served = true
    private var here = true
    private val asks = MutableStateFlow(false)
    private lateinit var stores: ThreadStores

    /** Every way the server was asked. */
    private val asked = mutableListOf<String>()
    private var stored = HttpStatusCode.OK
    private var runs = ""

    private fun chatOf(test: TestScope, bot: PointBot): PointChat? {
        val engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(test.testScheduler)
            addHandler { request ->
                val path = request.url.encodedPath.removePrefix("/api/app")
                asked += path
                val json = headersOf(HttpHeaders.ContentType, "application/json")
                when (path) {
                    "/thread/send" -> {
                        sent += (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
                        respond(answer.second, answer.first, json)
                    }
                    "/files" -> respond(if (stored == HttpStatusCode.OK) """{"id":"f1","name":"p.png","mimeType":"image/png","size":3}""" else """{"code":"BAD_REQUEST","status":400,"message":"No"}""", stored, json)
                    "/thread/events" -> respond(ByteChannel(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
                    "/thread" -> respond("""{"threadId":"t","botId":"${bot.id}","cursor":1,"olderCursor":null,"messages":[],"activeRuns":[$runs]}""", HttpStatusCode.OK, json)
                    else -> respond("""{"ok":true}""", HttpStatusCode.OK, json)
                }
            }
        }
        val transport = AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = engine)
        val api = Nadi2AppApi(transport)
        return if (here) PointChat.of(stores, bot.id, asks) { ThreadStore(api, ChatTarget(botId = bot.id), it, pictures = PictureApi(transport)) } else null
    }

    private fun test(check: TestScope.(MacPointing) -> Unit) = runTest {
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        stores = ThreadStores(scope)
        try {
            check(
                MacPointing(
                    scope, reader, bots, screens, answers, { place }, { locked }, chats = { if (served) { bot -> chatOf(this, bot) } else null }, faceOf = { null },
                    openApp = { did += "app" + it?.id.orEmpty() }, openSettings = { did += "settings" }, missing = needs::add, held = { held }, log = logged::add,
                    voice = { bot, life -> voices += bot.id; voice.typing(life) },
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
        assertEquals(listOf("close", "answer"), did.takeLast(2), "the answer comes beside it, and the other app is not needed for that")
        assertEquals(ScreenBox(0, 0, 50, 20), answers.about)
    }

    /** Marks an area and writes [text] about it. */
    private fun TestScope.askedAboutAnArea(pointing: MacPointing, text: String = "Why?"): PointView {
        pointing.toggle()
        wait()
        val view = screens.view!!
        view.pointing.drag(ScreenPlace(10.0, 10.0), ScreenPlace(110.0, 60.0))
        view.pointing.drop(ScreenPlace(110.0, 60.0), more = false)
        wait()
        view.box.writing.text.setTextAndPlaceCursorAtEnd(text)
        return view
    }

    @Test
    fun anAreaGoesOutAsAPictureOnlyOnceItIsSent() = test { pointing ->
        val view = askedAboutAnArea(pointing)
        assertEquals(listOf(ScreenBox(10, 10, 100, 50) to listOf(41L, 42L)), reader.areas, "without our own windows")
        assertTrue("/files" !in asked, "nothing left the Mac")
        repeat(2) { view.press(KeyEvent.VK_ENTER) }
        wait()
        assertTrue(""""role":"region","label":"Area","windowTitle":"Plan","imageArtifactId":"f1"""" in sent.single(), sent.single())
        assertEquals(1, asked.count { it == "/files" })
        assertEquals(ScreenBox(10, 10, 100, 50), answers.about)
    }

    @Test
    fun aRemovedPictureIsNotSentAndTheWordsStay() = test { pointing ->
        for (refused in listOf(false, true)) {
            sent.clear()
            stored = if (refused) HttpStatusCode.BadRequest else HttpStatusCode.OK
            val view = askedAboutAnArea(pointing)
            if (refused) {
                view.press(KeyEvent.VK_ENTER)
                wait()
                assertTrue(assertIs<PointSending.Failed>(view.box.writing.sending).ofPicture)
            }
            view.box.onRemove(view.pointing.state.value.picks.single())
            wait()
            assertTrue(view.pointing.state.value.picks.isEmpty())
            assertEquals("Why?" to PointSending.Writing, view.box.writing.text.text.toString() to view.box.writing.sending)
            assertTrue(sent.isEmpty())
            view.press(KeyEvent.VK_ENTER)
            wait()
            assertTrue(""""text":"Why?"""" in sent.single() && "pointSources" !in sent.single() && "artifactIds" !in sent.single(), sent.single())
            assertEquals(ScreenBox(10, 10, 100, 50), answers.about, "beside what it was about")
            pointing.close()
            wait()
        }
    }

    @Test
    fun aPictureTheServerMayHaveStays() = test { pointing ->
        answer = HttpStatusCode.BadGateway to "{}"
        val view = askedAboutAnArea(pointing)
        view.press(KeyEvent.VK_ENTER)
        wait(1)
        view.box.onRemove(view.pointing.state.value.picks.single())
        assertEquals(1, view.pointing.state.value.picks.size)
    }

    @Test
    fun aSlowPictureDoesNotHoldUpTheBoxAndGoesOutWithTheQuestion() = test { pointing ->
        reader.takes = 3_000
        val view = askedAboutAnArea(pointing)
        assertTrue(view.box.writing.open, "at once")
        assertEquals(ScreenBox(10, 10, 100, 50), view.box.writing.about)
        assertTrue(view.pointing.state.value.run { taking != null && picks.isEmpty() })
        repeat(2) { assertTrue(view.press(KeyEvent.VK_ENTER)) }
        wait()
        assertTrue(view.box.writing.waits && !view.box.writing.editable)
        assertTrue(asked.isEmpty(), "not without its picture")
        assertNotNull(screens.view)
        wait(2_000)
        assertTrue(""""text":"Why?"""" in sent.single() && """"imageArtifactId":"f1"""" in sent.single(), sent.single())
        assertNull(screens.view)
    }

    @Test
    fun withoutItsPictureAQuestionGoesOutOnlyWhenItIsSentAgain() = test { pointing ->
        for (why in listOf(PointRefusal.PASSWORD, PointRefusal.UNREADABLE, PointRefusal.NO_RECORDING)) {
            sent.clear()
            reader.takes = 1_000
            reader.taken = PointTaken.Refused(why)
            val view = askedAboutAnArea(pointing)
            view.press(KeyEvent.VK_ENTER)
            wait(1_000)
            assertEquals(why, view.pointing.state.value.note?.why, "it says why")
            assertTrue(sent.isEmpty(), "they thought that the picture goes too")
            assertTrue(view.box.writing.open && view.box.writing.editable)
            assertEquals("Why?", view.box.writing.text.text.toString())
            view.press(KeyEvent.VK_ENTER)
            wait()
            assertTrue(""""text":"Why?"""" in sent.single() && "pointSources" !in sent.single(), sent.single())
            pointing.close()
            wait()
        }
    }

    @Test
    fun withoutWordsNothingWaitsForThePicture() = test { pointing ->
        reader.takes = 1_000
        val view = askedAboutAnArea(pointing, " ")
        view.press(KeyEvent.VK_ENTER)
        assertFalse(view.box.writing.waits)
        wait(1_000)
        assertTrue(sent.isEmpty())
        assertNotNull(screens.view)
    }

    @Test
    fun anAreaWhoseReleaseIsNotSeenIsAskedAboutAllTheSame() = test { pointing ->
        pointing.toggle()
        wait()
        val view = screens.view!!
        view.pointing.drag(ScreenPlace(10.0, 10.0), ScreenPlace(110.0, 60.0))
        wait(1_000)
        assertFalse(view.box.writing.open, "the button is still down")
        held = false
        advanceTimeBy(200)
        assertFalse(view.box.writing.open, "its release can be on its way")
        wait(200)
        assertTrue(view.box.writing.open)
        assertEquals(ScreenBox(10, 10, 100, 50) to 1, view.box.writing.about to view.pointing.state.value.picks.size)
        assertEquals(listOf("Point and Ask: the button was let go unseen"), logged)
    }

    @Test
    fun aBotDoesNotTakeTheLayerAwayWhileAPictureIsTaken() = test { pointing ->
        reader.takes = 1_000
        askedAboutAnArea(pointing, "")
        var clicked = false
        val bot = CoroutineScope(StandardTestDispatcher(testScheduler)).launch { pointing.aside(null) { clicked = true } }
        advanceTimeBy(500)
        assertFalse(clicked || "layer away" in did)
        repeat(6) { wait(500) }
        assertTrue(clicked && "layer back" in did)
        bot.cancel()
    }

    @Test
    fun escapeDuringADragClosesWithoutAPicture() = test { pointing ->
        pointing.toggle()
        wait()
        val view = screens.view!!
        view.pointing.drag(place, ScreenPlace(200.0, 200.0))
        view.press(PointKey.Close)
        wait()
        view.pointing.drop(ScreenPlace(200.0, 200.0), more = false)
        wait()
        assertTrue(reader.areas.isEmpty())
        assertEquals(listOf("close", "restore"), did.takeLast(2))
    }

    @Test
    fun theSettingsOpenOnlyOnceTheLayerIsGone() = test { pointing ->
        reader.taken = PointTaken.Refused(PointRefusal.NO_RECORDING)
        val view = askedAboutAnArea(pointing, "")
        assertEquals(PointRefusal.NO_RECORDING, view.pointing.state.value.note?.why)
        assertNotNull(screens.view, "it stays, as the question can go without a picture")
        assertFalse("settings" in did, "never by itself")
        view.openSettings()
        wait()
        assertEquals(listOf("close", "settings"), did.takeLast(2))
        assertFalse(reader.keeps, "a new permission counts for a new helper only")
        assertEquals(listOf<PointAskNeed?>(null), needs)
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
        assertFalse(reader.keeps)
    }

    /** The helper of the app is shared, and one that was used once is not kept from the others. */
    @Test
    fun whoeverIsDoneKeepsNoHelper() = test { pointing ->
        repeat(2) {
            pointing.toggle()
            wait()
            assertTrue(reader.keeps)
            pointing.toggle()
            wait()
            assertEquals("restore", did.last())
            assertFalse(reader.keeps)
        }
        val panel = answered(pointing)
        assertTrue(reader.keeps, "closing the answer goes back to the other app")
        asked(pointing).press(KeyEvent.VK_ESCAPE)
        wait()
        assertTrue(reader.keeps, "the answer is still there")
        panel.onClose()
        wait()
        assertFalse(reader.keeps)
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
            assertFalse(reader.keeps, what)
        }
    }

    /** Asks, and answers the panel that opened. */
    private fun TestScope.answered(pointing: MacPointing): AnswerPanel {
        asked(pointing).press(KeyEvent.VK_ENTER)
        wait()
        did.clear()
        return answers.panel!!
    }

    private fun AnswerPanel.ask(text: String) {
        writing.text.setTextAndPlaceCursorAtEnd(text)
        send()
    }

    private val AnswerPanel.shown get() = talk.value.chat.let { it.exchange(it.store.state.value).messages.map { message -> message.plainText } }

    @Test
    fun askingMoreIsAnOrdinaryMessageToTheSameChat() = test { pointing ->
        val panel = answered(pointing)
        panel.ask(" ")
        answer = HttpStatusCode.OK to """{"taskId":"k2","runId":"r2","seq":5}"""
        repeat(2) { panel.ask("And in May?") }
        wait()
        assertEquals(2, sent.size)
        assertTrue(""""botId":"a"""" in sent[1] && """"text":"And in May?"""" in sent[1] && "pointSources" !in sent[1], sent[1])
        assertEquals("" to PointSending.Writing, panel.writing.text.text.toString() to panel.writing.sending, "the box is ready for the next one")
        assertEquals(listOf("Why?", "And in May?"), panel.shown)
        assertTrue(did.isEmpty(), "the panel stays")
    }

    private val refused = HttpStatusCode.NotFound to """{"code":"NOT_FOUND","status":404,"message":"No"}"""

    @Test
    fun aFailedFollowUpStaysInTheBoxAndCanBeSentAgain() = test { pointing ->
        val panel = answered(pointing)
        answer = refused
        panel.ask("And in May?")
        wait()
        assertIs<PointSending.Failed>(panel.writing.sending)
        assertEquals("And in May?", panel.writing.text.text.toString())
        assertEquals(listOf("Why?"), panel.shown, "it is not in the chat's part too")
        answer = HttpStatusCode.OK to """{"taskId":"k2","runId":"r2","seq":5}"""
        panel.send()
        wait()
        assertEquals(listOf("Why?", "And in May?"), panel.shown)
    }

    @Test
    fun whoeverClosesThePanelDecidesWhatBecomesOfAFailedFollowUp() = test { pointing ->
        for ((close, left) in listOf<Pair<(AnswerPanel) -> Unit, Int>>({ it: AnswerPanel -> it.onClose() } to 0, { _: AnswerPanel -> pointing.close() } to 1)) {
            answer = HttpStatusCode.OK to """{"taskId":"k1","runId":"r1","seq":4}"""
            val panel = answered(pointing)
            answer = refused
            panel.ask("And in May?")
            wait()
            val store = panel.talk.value.chat.store
            close(panel)
            wait()
            assertNull(answers.panel)
            assertEquals(left, store.state.value.messages.count { it.plainText == "And in May?" })
        }
    }

    @Test
    fun closedByThePersonTheOtherAppIsBackAndTheBotGoesOn() = test { pointing ->
        val panel = answered(pointing)
        val before = asked.size
        panel.onClose()
        wait(5_000)
        assertEquals(listOf("gone", "restore"), did)
        assertFalse(reader.keeps)
        assertEquals(before, asked.size, "nobody stops the bot, and the chat is not followed any more: ${asked.drop(before)}")
    }

    @Test
    fun thePanelClosesWithTheScreenAndWhenItMayNotBeThere() = test { pointing ->
        val on = MutableStateFlow(true)
        pointing.follow(on)
        wait()
        val signedIn = bots.value!!
        val gone = mapOf<String, () -> Unit>(
            "locked" to { locked = true }, "sleep" to pointing::close, "signed out" to { bots.value = null }, "turned off" to { on.value = false },
            "others can read the chat" to { bots.value = signedIn.drop(1) },
        )
        for ((what, happen) in gone) {
            locked = false
            on.value = true
            bots.value = signedIn
            wait()
            answered(pointing)
            wait(1_000)
            assertNotNull(answers.panel, what)
            happen()
            wait(600)
            assertNull(answers.panel, what)
            assertFalse("restore" in did, "$what: no app is brought to the front")
            assertFalse(reader.keeps, what)
        }
        assertEquals(emptyList(), asked.filter { "stop" in it })
    }

    @Test
    fun turnedOffWhilePointingTheLayerClosesToo() = test { pointing ->
        val on = MutableStateFlow(true)
        pointing.follow(on)
        pointing.toggle()
        wait()
        assertNotNull(screens.view)
        on.value = false
        wait()
        assertNull(screens.view)
    }

    @Test
    fun theShortcutPicksAgainForTheOpenPanel() = test { pointing ->
        val panel = answered(pointing)
        panel.changeBot(bots.value!![1])
        answer = HttpStatusCode.OK to """{"taskId":"k2","runId":"r2","seq":5}"""
        val view = asked(pointing, "And this?")
        assertEquals(listOf("front", "hide", "open"), did, "the panel makes room")
        assertTrue(reader.keeps)
        assertEquals("b" to false, view.pointing.state.value.bot.id to view.manyBots, "it is for the bot of the panel")
        view.press(KeyEvent.VK_ENTER)
        wait()
        assertEquals(listOf("close", "show"), did.takeLast(2))
        assertTrue(""""botId":"b"""" in sent[1] && "pointSources" in sent[1], sent[1])
        assertEquals(panel to listOf("And this?"), answers.panel to panel.shown)
    }

    @Test
    fun givingUpAPickBringsThePanelBack() = test { pointing ->
        val panel = answered(pointing)
        val view = asked(pointing)
        view.press(KeyEvent.VK_ESCAPE)
        wait()
        assertEquals(listOf("close", "show"), did.takeLast(2))
        panel.ask("And in May?")
        wait()
        assertEquals(2, sent.size, "and its chat is still there")
    }

    @Test
    fun lockedWhilePickingAgainThePanelIsGoneToo() = test { pointing ->
        answered(pointing)
        asked(pointing)
        locked = true
        wait(600)
        assertNull(screens.view)
        assertNull(answers.panel)
        assertFalse("show" in did)
    }

    @Test
    fun anotherBotIsAskedInItsOwnChatAndTheFirstKeepsWhatItWasAsked() = test { pointing ->
        val panel = answered(pointing)
        val (first, second) = bots.value!!
        panel.writing.text.setTextAndPlaceCursorAtEnd("And you?")
        panel.changeBot(second)
        wait()
        assertEquals(emptyList(), panel.shown)
        assertEquals("And you?", panel.writing.text.text.toString(), "what is written goes to the other one")
        panel.send()
        panel.changeBot(first)
        assertEquals("b", panel.talk.value.bot.id, "not while it is on its way")
        wait()
        assertTrue(""""botId":"b"""" in sent[1], sent[1])
        panel.changeBot(first)
        assertEquals(listOf("Why?"), panel.shown)
        panel.changeBot(second)
        assertEquals(listOf("And you?"), panel.shown)
    }

    @Test
    fun aRefusedFollowUpCanGoToAnotherBotButOneThatMayHaveArrivedCannot() = test { pointing ->
        val panel = answered(pointing)
        val second = bots.value!![1]
        answer = HttpStatusCode.BadGateway to "{}"
        panel.ask("And in May?")
        wait()
        panel.changeBot(second)
        assertEquals("a", panel.talk.value.bot.id)
        answer = HttpStatusCode.OK to """{"taskId":"k2","runId":"r2","seq":5}"""
        panel.send()
        wait()
        answer = refused
        panel.ask("And in June?")
        wait()
        val chat = panel.talk.value.chat.store
        panel.changeBot(second)
        assertEquals("b" to PointSending.Writing, panel.talk.value.bot.id to panel.writing.sending)
        assertFalse(chat.state.value.messages.any { it.plainText == "And in June?" }, "the first bot does not get it later")
    }

    @Test
    fun whatNeedsTheAppOpensItAtTheChatInPlaceOfThePanel() = test { pointing ->
        answered(pointing).openChat()
        wait()
        assertEquals(listOf("appa", "gone"), did)
        assertFalse(reader.keeps)
        val panel = answered(pointing)
        asks.value = true
        panel.ask("And in May?")
        runCurrent()
        assertEquals(listOf("appa", "gone"), did)
    }

    /** The bot of [panel] stands still until the person answers something. */
    private fun TestScope.waitsFor(panel: AnswerPanel) {
        runs = """{"id":"r9","botId":"a","threadId":"t","taskId":"k","status":"waiting_input","trigger":"user","createdAt":"2026-12-09T10:01:00.000Z"}"""
        backgroundScope.launch { panel.talk.value.chat.store.load(userInitiated = true) }
        wait()
        assertTrue(panel.asks)
    }

    /** One action of a bot. */
    private suspend fun <T> MacPointing.aside(at: ScreenPlace?, act: suspend () -> T): T = aside { room ->
        room.clear(at)
        act()
    }

    /** What a bot's click at [at] came to; null while it waits. */
    private fun TestScope.botClicks(pointing: MacPointing, at: ScreenPlace? = ScreenPlace(300.0, 300.0), millis: Long = 2_000): Result<Unit>? {
        var result: Result<Unit>? = null
        backgroundScope.launch { result = runCatching { pointing.aside(at) { did += "click" } } }
        wait(millis)
        return result
    }

    @Test
    fun thePanelGivesTheKeyboardBackForABotAndKeepsItsWords() = test { pointing ->
        val panel = answered(pointing)
        panel.writing.text.setTextAndPlaceCursorAtEnd("And in Ma")
        panel.writing.lastKey = TimeSource.Monotonic.markNow() - 2.seconds
        assertTrue(botClicks(pointing)!!.isSuccess)
        assertEquals(listOf("away", "restore", "front", "click", "back"), did)
        assertTrue(answers.keyboard, "it has the keyboard again")
        assertEquals("And in Ma", panel.writing.text.text.toString())
        did.clear()
        panel.onClose()
        wait()
        assertEquals(listOf("gone", "restore"), did, "closing it still goes back to the other app")
    }

    @Test
    fun aPanelThatOnlyLiesOverThePlaceMovesAndLeavesTheAppInFrontAlone() = test { pointing ->
        answered(pointing)
        answers.keyboard = false
        assertTrue(botClicks(pointing)!!.isSuccess)
        assertEquals(listOf("away", "click", "back"), did)
        did.clear()
        assertTrue(botClicks(pointing, ScreenPlace(20.0, 20.0))!!.isSuccess)
        assertTrue(botClicks(pointing, at = null)!!.isSuccess)
        assertEquals(listOf("click", "click"), did, "it is not in the way of these")
    }

    @Test
    fun aBotWaitsForAPauseInTheTypingAndThenGivesUp() = test { pointing ->
        val panel = answered(pointing)
        panel.writing.text.setTextAndPlaceCursorAtEnd("And in Ma")
        val key = KeyEvent(Canvas(), KeyEvent.KEY_PRESSED, 0, 0, KeyEvent.VK_A, 'a')
        val typed = TimeSource.Monotonic.markNow() + 1.hours
        panel.writing.hear(key)
        assertTrue(panel.writing.typing)
        // Typing that goes on for all of the test, however slow the computer is.
        panel.writing.lastKey = typed
        assertNull(botClicks(pointing, millis = 1_000), "it waits")
        wait(1_000)
        assertTrue(did.isEmpty(), "nothing is taken from the person: $did")
        assertIs<PanelInUse>(botClicks(pointing)?.exceptionOrNull())
        assertTrue(did.isEmpty(), "$did")
        assertTrue(answers.keyboard)
        assertNull(botClicks(pointing, millis = 500))
        panel.writing.lastKey = null
        wait(500)
        assertTrue("click" in did, "it goes on after a pause")
        assertEquals("And in Ma", panel.writing.text.text.toString())
        panel.writing.text.compose("ni")
        assertIs<PanelInUse>(botClicks(pointing)?.exceptionOrNull(), "an input method writes")
    }

    @Test
    fun typingInAnotherAppDoesNotHoldABotUp() = test { pointing ->
        val panel = answered(pointing)
        panel.writing.lastKey = TimeSource.Monotonic.markNow() + 1.hours
        answers.keyboard = false
        assertTrue(botClicks(pointing)!!.isSuccess)
    }

    @Test
    fun theQuestionBoxMakesWayTooButNotWhileThePersonPoints() = test { pointing ->
        pointing.toggle()
        wait()
        assertIs<PanelInUse>(botClicks(pointing)?.exceptionOrNull())
        assertFalse("click" in did)
        pointing.toggle()
        wait()
        val view = asked(pointing)
        did.clear()
        assertTrue(botClicks(pointing)!!.isSuccess)
        assertEquals(listOf("layer away", "restore", "front", "click", "layer back"), did)
        assertEquals("Why?", view.box.writing.text.text.toString())
    }

    @Test
    fun thePanelComesBackAlsoWhenTheBotFailsOrIsStopped() = test { pointing ->
        answered(pointing)
        backgroundScope.launch { runCatching { pointing.aside(ScreenPlace(300.0, 300.0)) { error("refused") } } }
        wait(1_000)
        assertEquals("back", did.last())
        val stopped = backgroundScope.launch { pointing.aside(ScreenPlace(300.0, 300.0)) { awaitCancellation() } }
        wait(1_000)
        assertFalse(answers.keyboard)
        stopped.cancel()
        wait(1_000)
        assertTrue(answers.keyboard)
    }

    @Test
    fun thePanelIsAwayOnceForAllThatABotDoes() = test { pointing ->
        answered(pointing)
        backgroundScope.launch {
            pointing.aside { room ->
                room.clear(null)
                did += "type"
                room.clear(ScreenPlace(300.0, 300.0))
                did += "click"
                room.clear(ScreenPlace(20.0, 20.0))
                did += "scroll"
            }
        }
        wait(2_000)
        // The second time as it only gave the keyboard back at first, and was over the next place.
        assertEquals(listOf("away", "restore", "front", "type", "away", "click", "scroll", "back"), did)
        assertTrue(answers.keyboard, "it has the keyboard again, which it had at first")
    }

    @Test
    fun aPanelWithACardForThePersonStaysWhereItIs() = test { pointing ->
        val panel = answered(pointing)
        assertFalse(panel.asks)
        waitsFor(panel)
        assertIs<PanelAsks>(botClicks(pointing)?.exceptionOrNull())
        assertEquals(emptyList(), did)
        answers.keyboard = false
        assertIs<PanelAsks>(botClicks(pointing)?.exceptionOrNull())
        assertEquals(emptyList(), did)
        assertTrue(botClicks(pointing, ScreenPlace(20.0, 20.0))!!.isSuccess, "it is not in the way of this one")
    }

    @Test
    fun aCardThatComesWhileThePanelIsAwayBringsItBack() = test { pointing ->
        val panel = answered(pointing)
        var result: Result<Unit>? = null
        backgroundScope.launch {
            result = runCatching {
                pointing.aside { room ->
                    room.clear(ScreenPlace(300.0, 300.0))
                    did += "click"
                    delay(500)
                    room.clear(ScreenPlace(300.0, 300.0))
                    did += "click"
                }
            }
        }
        wait(300)
        waitsFor(panel)
        wait(1_000)
        assertIs<PanelAsks>(result?.exceptionOrNull())
        assertEquals(1, did.count { it == "click" })
        assertEquals("back", did.last())
    }

    private val PointWriting.words get() = text.text.toString()
    private val PointWriting.dictation get() = voice!!.dictation

    /** The person talks. */
    private fun TestScope.says(writing: PointWriting) {
        writing.dictate()
        wait()
        assertEquals(Dictation.Status.LISTENING, writing.dictation.status)
        assertTrue(voice.listening)
    }

    private fun nobodyListens() {
        assertFalse(voice.listening)
        assertNull(voice.microphone.user.value, "another can have the microphone")
    }

    @Test
    fun whatIsSaidIsSentAsTextWithThePictureOfTheArea() = test { pointing ->
        val view = askedAboutAnArea(pointing, "And")
        says(view.box.writing)
        assertTrue(sent.isEmpty() && "/files" !in asked)
        view.press(KeyEvent.VK_ENTER)
        wait()
        assertTrue(""""text":"And in May?"""" in sent.single() && """"imageArtifactId":"f1"""" in sent.single(), sent.single())
        assertEquals(1, asked.count { it == "/files" }, "the picture, and no sound")
        nobodyListens()
        assertNotNull(answers.panel)
    }

    @Test
    fun whatIsSaidGoesOutOnceASlowPictureIsThere() = test { pointing ->
        reader.takes = 2_000
        val view = askedAboutAnArea(pointing, "")
        says(view.box.writing)
        view.box.onSend()
        wait()
        assertTrue(view.box.writing.waits && sent.isEmpty())
        wait(2_000)
        assertTrue(""""text":"in May?"""" in sent.single() && """"imageArtifactId":"f1"""" in sent.single(), sent.single())
    }

    @Test
    fun stoppedTheWordsWaitInTheBoxAndThrownAwayThereAreNone() = test { pointing ->
        val writing = asked(pointing, "And").box.writing
        says(writing)
        writing.dictation.finish()
        wait()
        assertEquals("And in May?", writing.words)
        says(writing)
        writing.dictation.cancel()
        wait()
        assertEquals("And in May?", writing.words)
        assertEquals(1, voice.heard.size)
        nobodyListens()
        assertTrue(sent.isEmpty())
        assertNotNull(screens.view, "the box stays open")
    }

    @Test
    fun whatWasNotWrittenDownIsNotSentAndTheWordsStay() = test { pointing ->
        val writing = asked(pointing, "And").box.writing
        for (error in listOf(Nadi2Error.Network(""), Nadi2Error.Http(402, "No", "VOICE_OUT_OF_CREDIT"))) {
            voice.answer = Nadi2Result.Failure(error)
            says(writing)
            screens.view!!.press(KeyEvent.VK_ENTER)
            wait()
            assertEquals(DictationProblem.Refused(error), writing.dictation.problem)
            assertEquals("And", writing.words)
            writing.dictation.problemShown()
        }
        assertTrue(sent.isEmpty())
    }

    /** Every way the box goes away, while it listens and while the words are on their way. */
    @Test
    fun aBoxThatClosesHearsNothingAnyMore() = test { pointing ->
        val ways = listOf<(PointView) -> Unit>({ it.press(KeyEvent.VK_ESCAPE) }, { pointing.toggle() }, { pointing.close() }, { screens.other = true }, { locked = true })
        for (close in ways) for (stopped in listOf(false, true)) {
            screens.other = false
            locked = false
            val late = CompletableDeferred<Unit>().also { voice.late = it }
            val view = asked(pointing, "And")
            says(view.box.writing)
            if (stopped) view.box.onSend()
            close(view)
            wait(600)
            assertNull(screens.view)
            late.complete(Unit)
            wait()
            nobodyListens()
            assertEquals("And", view.box.writing.words)
            assertEquals(emptyList(), sent)
        }
    }

    @Test
    fun aPanelThatClosesOrGetsAnotherBotHearsNothingAnyMore() = test { pointing ->
        val ways = listOf<(AnswerPanel) -> Unit>({ it.changeBot(bots.value!![1]) }, { it.onClose() }, { it.openChat() }, { pointing.close() }, { pointing.toggle() })
        for (end in ways) for (stopped in listOf(false, true)) {
            val panel = answered(pointing)
            sent.clear()
            val late = CompletableDeferred<Unit>().also { voice.late = it }
            panel.writing.text.setTextAndPlaceCursorAtEnd("And")
            says(panel.writing)
            if (stopped) panel.send()
            end(panel)
            wait(600)
            late.complete(Unit)
            wait()
            nobodyListens()
            assertFalse(panel.writing.dictates)
            assertEquals("And", panel.writing.words, "what was typed stays")
            assertEquals(emptyList(), sent)
            pointing.close()
            wait(600)
        }
    }

    @Test
    fun anotherBotIsSpokenToByTheVoiceOfItsOwnChat() = test { pointing ->
        val panel = answered(pointing)
        panel.changeBot(bots.value!![1])
        says(panel.writing)
        panel.send()
        wait()
        assertEquals(listOf("a", "a", "b"), voices, "for the box, the panel and the other bot")
        assertTrue(""""botId":"b"""" in sent.last() && """"text":"in May?"""" in sent.last(), sent.last())
    }

    @Test
    fun aBotsClickNeitherLosesNorSendsWhatIsBeingSaid() = test { pointing ->
        val panel = answered(pointing)
        sent.clear()
        says(panel.writing)
        assertTrue(botClicks(pointing)!!.isSuccess)
        assertEquals(listOf("away", "restore", "front", "click", "back"), did)
        assertTrue(voice.listening && panel.writing.dictates)
        panel.writing.dictation.finish()
        wait()
        assertEquals("in May?", panel.writing.words)
        assertTrue(sent.isEmpty())
        panel.onClose()
        wait()
        val view = asked(pointing, "And")
        says(view.box.writing)
        assertTrue(botClicks(pointing)!!.isSuccess)
        assertTrue(voice.listening)
        view.box.writing.dictation.finish()
        wait()
        assertEquals("And in May?", view.box.writing.words)
    }

    @Test
    fun whatIsAskedAboutTheMicrophoneStaysAndHasTheKeys() = test { pointing ->
        voice.allowed = false
        val view = asked(pointing, "And")
        view.box.writing.dictate()
        wait()
        assertEquals(DictationProblem.NotAllowed, view.box.writing.dictation.problem)
        assertFalse(view.press(KeyEvent.VK_ESCAPE) || view.press(KeyEvent.VK_ENTER), "they are for the question")
        view.box.writing.lastKey = null
        assertIs<PanelAsks>(botClicks(pointing)?.exceptionOrNull())
        view.box.writing.dictation.problemShown()
        view.press(KeyEvent.VK_ENTER)
        wait()
        val panel = answers.panel!!
        panel.writing.dictate()
        wait()
        assertTrue(panel.asks)
        assertIs<PanelAsks>(botClicks(pointing)?.exceptionOrNull())
    }

    @Test
    fun theLayerMakesRoomForTheSettingsAndTheShortcutBringsItsWordsBack() = test { pointing ->
        val view = asked(pointing, "And")
        did.clear()
        var shown = 0
        view.box.writing.voice!!.outside { shown++ }
        wait()
        assertEquals(listOf("layer away") to 1, did.toList() to shown)
        assertTrue(botClicks(pointing)!!.isSuccess)
        assertEquals(listOf("layer away", "click"), did, "a bot finds nothing in its way")
        pointing.toggle()
        wait()
        assertEquals("layer back", did.last())
        assertEquals("And", screens.view?.box?.writing?.words)
        pointing.toggle()
        wait()
        assertNull(screens.view, "and then it closes as ever")
    }

    @Test
    fun withNothingOpenABotGoesRightAhead() = test { pointing ->
        assertTrue(botClicks(pointing)!!.isSuccess)
        assertEquals(listOf("click"), did)
    }

    @Test
    fun theLayersAreMadeAheadOnceTheyCanBeUsed() = test { pointing ->
        val on = MutableStateFlow(false)
        val signedIn = bots.value
        bots.value = null
        pointing.follow(on)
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
        assertFalse(reader.keeps)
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
