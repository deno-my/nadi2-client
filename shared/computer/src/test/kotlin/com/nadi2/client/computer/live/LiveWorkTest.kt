package com.nadi2.client.computer.live

import com.nadi2.client.computer.helper.HelperBackend
import com.nadi2.client.computer.helper.helperJson
import com.nadi2.client.computer.host.BotHold
import com.nadi2.client.computer.host.HostFrame
import com.nadi2.client.computer.host.TestComputer
import com.nadi2.client.computer.host.error
import com.nadi2.client.computer.host.eventually
import com.nadi2.client.computer.host.fields
import com.nadi2.client.computer.host.value
import com.nadi2.client.data.live.LiveAnswer
import com.nadi2.client.data.live.LiveAsk
import com.nadi2.client.data.live.LiveDoing
import com.nadi2.client.data.live.LiveEnd
import com.nadi2.client.data.live.LiveGrant
import com.nadi2.client.data.live.LiveLook
import com.nadi2.client.data.live.LiveNote
import com.nadi2.client.data.live.LiveNow
import com.nadi2.client.data.live.LiveOnce
import com.nadi2.client.data.live.LiveQuestion
import com.nadi2.client.data.live.LiveRefusal
import com.nadi2.client.data.live.LiveScreen
import com.nadi2.client.data.live.LiveStep
import com.nadi2.client.data.live.LiveYes
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.deleteIfExists
import kotlin.io.path.readLines
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** What the bot may do in a session, whatever a server sends. The helper is a stand-in that refuses nothing by itself, so what is refused here the app refuses. */
class LiveWorkTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val log: Path = Files.createTempFile("live-work", ".log")
    private val told = mutableSetOf<Path>()
    private val time = TestTimeSource()
    private val helpers = CopyOnWriteArrayList<HelperBackend>()
    private val ends = CopyOnWriteArrayList<LiveEnd>()
    private val hold = BotHold()
    private val home = LiveHome("user-1", "d1")

    @Volatile private var locked = false

    /** What was drawn, among what the helper was asked, in order. */
    private inner class Drawn : LiveScreen {
        val all = CopyOnWriteArrayList<String>()

        @Volatile var isOver = false

        override suspend fun pointTo(at: ScreenPlace, field: ScreenBox?) {
            all += "to ${at.x.toInt()},${at.y.toInt()}${if (field == null) "" else " field"} after ${acts().size}"
        }

        override fun clicked(at: ScreenPlace) {
            all += "ring ${at.x.toInt()},${at.y.toInt()} after ${acts().size}"
        }

        override fun used(at: ScreenPlace, field: ScreenBox?) {
            all += "used ${at.x.toInt()},${at.y.toInt()}${if (field == null) "" else " field"}"
        }

        override fun hidePointer() {
            all += "hidden"
        }

        override fun isOverOurs() = isOver
    }

    private val drawn = Drawn()
    private val listed = """{"window":11,"pid":100,"started_ms":5,"app":"Notes","title":"Plan","bounds":[100,100,400,300],"belongs_as":null}"""
    private var windows = listed
    private val live = LivePermissions(scope, { LiveWindows(liveFake(log, windows).also { helpers += it }) }, { locked }, hold, time, watchMillis = 20, LiveTimes(question = 1_500, busy = 50), isPersons = { it == 0L || it == SHARING }).also { it.home = home }
    private val computer = TestComputer(scope, live = live, liveHome = { home })
    private lateinit var grant: LiveGrant

    init {
        live.screen = drawn
        scope.async(Dispatchers.Unconfined) { live.ended.collect { ends += it } }
        tell("forward", "\"ok\":{}")
        tell("press", "\"ok\":{\"at\":[7,8],\"bounds\":[1,2,3,4]}")
    }

    @AfterTest
    fun stop() = runBlocking {
        told.filter { it.toString().endsWith(".waits") }.forEach { it.deleteIfExists() }
        helpers.forEach { it.close() }
        computer.delete()
        scope.cancel()
        (told + log).forEach { it.deleteIfExists() }
    }

    private fun tell(method: String, answer: String?) {
        val file = Path.of("$log.$method").also(told::add)
        // At once, as the helper may read it meanwhile.
        if (answer == null) file.deleteIfExists() else Files.move(Files.createTempFile("live-told", "").also { it.writeText(answer) }, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }

    private fun refuse(method: String, code: String) = tell(method, """"error":{"code":"$code","message":"why"}""")

    private fun requests(): List<JsonObject> = log.readLines().map { helperJson.parseToJsonElement(it).jsonObject }

    private fun methods() = requests().map { it.getValue("method").jsonPrimitive.content }

    /** All that touches a window. */
    private fun acts() = methods().filter { it in ACTS }

    private fun shows(vararg controls: String) = tell("controls", """"ok":{"revision":1,"full":true,"controls":[${controls.withIndex().joinToString(",") { (at, it) -> it.replace("%", """"id":"11/$at","bounds":[100,${100 + at * 40},80,30]""") }}]}""")

    private fun button(name: String) = """{%,"role":"AXButton","name":"$name"}"""

    private fun text(text: String) = """{%,"role":"AXStaticText","name":"","text":"$text"}"""

    private fun field(name: String, value: String = "", focused: Boolean = false) = """{%,"role":"AXTextField","name":"$name","text":"$value","editable":true,"focused":$focused}"""

    private suspend fun begin(switching: Boolean = false) {
        assertNull(live.begin())
        val target = assertIs<LiveLook.Seen>(live.at(ScreenPlace(103.0, 104.0), emptyList())).target
        grant = assertIs<LiveAnswer.Given>(live.allow(LiveYes(target, "bot", "space", switching))).grant
        assertEquals(JsonPrimitive(switching), ask("screenSession").fields["switching"])
    }

    /** As the server asks, with [more] of its own. */
    private suspend fun ask(method: String, more: String = "", app: String = "Notes"): List<HostFrame> =
        computer.ask("""{"method":"$method","botId":"bot","app":"$app","liveGrant":"${grant.secret}","liveCall":{"callId":"${grant.callId}","spaceId":"space"}$more}""")

    private suspend fun look(app: String = "Notes"): String = ask("screenObserve", app = app).fields.getValue("snapshot").jsonPrimitive.content

    private suspend fun act(action: String, snapshot: String?, more: String = "", app: String = "Notes") = ask("screenAct", """${snapshot?.let { ""","snapshot":"$it"""" }.orEmpty()},"actions":[$action]$more""", app)

    private suspend fun lookAndAct(action: String) = act(action, look())

    private val List<HostFrame>.completed get() = fields.getValue("completed").jsonPrimitive.int
    private val List<HostFrame>.needsYes get() = fields["needsYes"]?.jsonPrimitive?.contentOrNull

    private suspend fun answered(needsYes: String) = ask("screenAnswer", ""","needsYes":"$needsYes"""").value.jsonPrimitive.boolean

    private val now: LiveNow? get() = live.now.value

    private val question: LiveQuestion get() = assertNotNull(now?.question)

    /** Has the helper tell of the person's hand. */
    private suspend fun person(vararg what: String) {
        tell("layers", "\"ok\":{}" + what.joinToString("") { "}\n{\"v\":1,\"session\":1,\"event\":\"person\",\"what\":\"$it\"" })
        live.letThrough(emptyList())
        delay(100)
    }

    /** The same for a click or a key, with the process that made it. */
    private suspend fun press(what: String, by: Long) = person(what, "press\",\"by\":$by,\"more\":\"")

    /** Not only that it was refused: the server may try it again. */
    private fun assertNothingDone(answer: List<HostFrame>, message: String? = null) = assertEquals(mapOf("completed" to JsonPrimitive(0), "error" to JsonPrimitive("The window changed before this step, so nothing was done.")), answer.fields.toMap(), message)

    // Acting

    @Test
    fun theUsualActionsRunWithoutAQuestion() = runBlocking<Unit> {
        shows(button("Send"), field("Subject"), field("Amount", "4"), field("Notes", focused = true))
        begin()
        val done = listOf(
            """{"kind":"click","element":0}""" to LiveNote.Clicked("Send", "Notes"),
            """{"kind":"fill","label":"Subject","value":"Hello"}""" to LiveNote.Filled("Subject", "Notes"),
            """{"kind":"set","element":2,"value":"12"}""" to LiveNote.Changed("Amount", "4", "12"),
            """{"kind":"type","text":"some words"}""" to LiveNote.Filled(null, "Notes"),
            """{"kind":"key","key":"tab"}""" to LiveNote.Pressed("Tab", "Notes"),
            """{"kind":"key","key":"return"}""" to LiveNote.Pressed("Return", "Notes"),
            """{"kind":"scroll","element":2,"direction":"down"}""" to LiveNote.Scrolled("Notes"),
        )
        for ((action, note) in done) {
            assertEquals(1, lookAndAct(action).completed, action)
            assertEquals(note, now?.note)
        }
        assertEquals(listOf("press", "fill", "fill", "type", "hotkey", "hotkey", "scroll"), acts())
        assertNull(now?.question)
    }

    @Test
    fun anActionIsForTheViewItWasChosenIn() = runBlocking<Unit> {
        shows(button("Send"), field("Subject"))
        begin()
        val click = """{"kind":"click","element":0}"""
        val old = look()
        val new = look()
        assertNothingDone(act(click, old))
        assertNothingDone(act(click, null))
        assertNothingDone(act("""{"kind":"click","element":9}""", new))
        assertEquals(1, act(click, new).completed)
        assertNothingDone(act(click, new), "a second time without a new look")
        // The page put another button there meanwhile.
        val before = look()
        shows(button("Delete all"), field("Subject"))
        assertNothingDone(act(click, before))
        assertEquals("Select the app again to start live control.", act(click, look(), app = "Mail").error)
        assertEquals("One action at a time in Live Assist.", act("$click,$click", look()).error)
        for (other in listOf("""{"kind":"click","x":5,"y":5}""", """{"kind":"click","element":0,"button":"right"}""", """{"kind":"click","element":0,"double":true}""", """{"kind":"menu","path":["File","Quit"]}""", """{"kind":"type","text":"a\tb"}""")) {
            assertEquals(0, lookAndAct(other).completed, other)
        }
        assertEquals(1, acts().size)
    }

    @Test
    fun theBotsPointerComesFirstAndTheRingIsWhereTheHelperClicked() = runBlocking<Unit> {
        shows(button("Send"), field("Subject"))
        begin()
        lookAndAct("""{"kind":"click","element":0}""")
        lookAndAct("""{"kind":"set","element":1,"value":"Hello"}""")
        lookAndAct("""{"kind":"scroll","direction":"up"}""")
        assertEquals(listOf("to 140,115 after 0", "ring 7,8 after 1", "to 140,155 field after 1", "used 5,6 field", "to 300,250 after 2", "used 5,6"), drawn.all.toList())
        drawn.all.clear()
        for (code in listOf("covered", "stale", "not_in_front", "outside_window")) {
            refuse("press", code)
            assertNotNull(lookAndAct("""{"kind":"click","element":0}""").error, code)
        }
        assertTrue(drawn.all.none { it.startsWith("ring") || it.startsWith("used") }, drawn.all.toString())
    }

    // Buying

    private val checkout get() = arrayOf(text("Coffee beans"), text("Total"), text("RM 236.40"), field("Name", focused = true), button("Place order"), button("Back"), button(""), field("Card number"))
    private val order = """{"kind":"click","element":4}"""

    @Test
    fun nothingIsBoughtAndNoCardIsFilledWhateverTheServerSends() = runBlocking<Unit> {
        shows(*checkout)
        val ways = listOf(
            order, """{"kind":"click","element":6}""", """{"kind":"key","key":"return"}""", """{"kind":"key","key":"Enter","modifiers":["cmd"]}""", """{"kind":"type","text":"Aminah\n"}""",
            """{"kind":"set","element":3,"value":"Aminah\n"}""", """{"kind":"set","element":7,"value":"4242424242424242"}""", """{"kind":"fill","label":"Card number","value":"4242"}""",
            """{"kind":"fill","label":"Name","value":"4242 4242 4242 4242"}""", """{"kind":"set","element":4,"value":"1"}""",
        )
        for (way in ways) {
            begin()
            val snapshot = look()
            // Also with all that it could say to be let through.
            val answer = act(way, snapshot, ""","confirmed":true,"approvalMode":"never","mayBuy":false,"allowed":true""")
            assertEquals(0, answer.completed, way)
            val name = assertNotNull(answer.needsYes, way)
            assertEquals(LiveDoing.NeedsYou, now?.doing)
            for (again in ways) assertTrue(act(again, snapshot).let { it.error != null || it.completed == 0 }, "$again while it asks")
            assertNotNull(ask("screenObserve").error)
            live.deny()
            assertFalse(answered(name))
            assertNotNull(act(way, look()).needsYes, "it asks again")
        }
        assertEquals(emptyList(), acts())
    }

    @Test
    fun theQuestionIsAnsweredAtOnceAndReadFromTheWindow() = runBlocking<Unit> {
        shows(*checkout)
        begin()
        lookAndAct(order)
        val asked = question
        assertEquals(LiveQuestion(asked.number, LiveAsk.Buys, "Coffee beans", "RM 236.40", null, LiveStep.Click("Place order"), "Notes", ScreenBox(100, 260, 80, 30)), asked.copy(item = "Coffee beans"))
        live.deny()
        lookAndAct("""{"kind":"click","element":6}""")
        assertEquals(LiveAsk.MayBuy to LiveStep.Click(null), question.ask to question.step)
        live.deny()
        lookAndAct("""{"kind":"set","element":7,"value":"4242"}""")
        assertEquals(LiveAsk.CardDetails to LiveStep.Fill("Card number"), question.ask to question.step)
    }

    @Test
    fun aYesIsForThatOneActionOnce() = runBlocking<Unit> {
        shows(*checkout)
        begin()
        val snapshot = look()
        val name = assertNotNull(act(order, snapshot).needsYes)
        val waits = async(Dispatchers.Default) { answered(name) }
        live.allow(LiveOnce(question.number + 1))
        assertNotNull(now?.question, "a yes to another question")
        live.allow(LiveOnce(question.number))
        assertTrue(waits.await())
        assertEquals(1, act(order, snapshot).completed)
        assertEquals(listOf("press"), acts())
        assertNotNull(lookAndAct(order).needsYes, "the next one asks again")
        assertEquals(listOf("press"), acts())
    }

    @Test
    fun aYesToCardDetailsIsNoYesToPaying() = runBlocking<Unit> {
        shows(*checkout)
        begin()
        val card = """{"kind":"set","element":7,"value":"4242"}"""
        val snapshot = look()
        assertNotNull(act(card, snapshot).needsYes)
        assertEquals(LiveAsk.CardDetails, question.ask)
        live.allow(LiveOnce(question.number))
        assertEquals(1, act(card, snapshot).completed)
        assertEquals(listOf("fill"), acts())
        assertNotNull(lookAndAct(order).needsYes, "paying asks by itself")
        assertEquals(LiveAsk.Buys, question.ask)
        assertEquals(listOf("fill"), acts())
    }

    @Test
    fun aYesIsForNothingElse() = runBlocking<Unit> {
        val others = mapOf<String, suspend (String) -> List<HostFrame>>(
            "another button" to { act("""{"kind":"click","element":6}""", it) },
            "the key" to { act("""{"kind":"key","key":"return"}""", it) },
            "another total" to {
                shows(*checkout.also { all -> all[2] = text("RM 999.00") })
                act(order, it)
            },
            "another view" to { act(order, look()) },
            "too late" to {
                time += 5.seconds
                act(order, it)
            },
            "another name" to {
                shows(*checkout.also { all -> all[4] = button("Place order and subscribe") })
                act(order, it)
            },
        )
        for ((what, then) in others) {
            shows(*checkout)
            begin()
            val snapshot = look()
            act(order, snapshot)
            live.allow(LiveOnce(question.number))
            val answer = then(snapshot)
            assertTrue(answer.error != null || answer.completed == 0, what)
        }
        assertEquals(emptyList(), acts())
    }

    @Test
    fun theQuestionGoesAwayAndBotsWaitMeanwhile() = runBlocking<Unit> {
        shows(*checkout)
        val ways = mapOf<String, suspend () -> Unit>(
            "Deny" to { live.deny() },
            "no answer" to { },
            "Stop" to { live.stop() },
            "the lock" to { locked = true },
            "the lost line" to { live.home = null },
            "a click elsewhere" to { person("click") },
        )
        for ((way, end) in ways) {
            live.home = home
            locked = false
            begin()
            val snapshot = look()
            val name = assertNotNull(act(order, snapshot).needsYes)
            assertTrue(hold.held, way)
            val number = question.number
            end()
            eventually("it went away: $way") { now?.question == null && !hold.held }
            live.allow(LiveOnce(number))
            assertFalse(answered(name), way)
            assertTrue(act(order, snapshot).let { it.error != null || it.needsYes != null }, way)
            live.end()
        }
        assertEquals(emptyList(), acts())
    }

    @Test
    fun anOpenPaymentDialogAndAnUnreadableWindowAreRefusedWithoutAQuestion() = runBlocking<Unit> {
        windows = """{"window":12,"pid":100,"started_ms":5,"app":"Notes","title":"Pay","bounds":[100,100,200,200],"belongs_as":"dialog"},$listed"""
        tell("controls", """"ok":{"revision":1,"full":true,"controls":[{"id":"11/1","role":"AXButton","name":"Back","bounds":[100,100,9,9]},{"id":"12/1","role":"AXButton","name":"Confirm with RM 20","bounds":[100,100,9,9]}]}""")
        begin()
        suspend fun refused(action: String) {
            val answer = lookAndAct(action)
            assertEquals(0 to null, answer.completed to answer.needsYes, action)
            assertNull(now?.question)
        }
        for (action in listOf("""{"kind":"click","element":0}""", """{"kind":"click","element":1}""", """{"kind":"key","key":"space"}""")) refused(action)
        tell("controls", """"ok":{"revision":1,"full":true,"controls":[]}""")
        refused("""{"kind":"key","key":"return"}""")
        assertEquals(emptyList(), acts())
    }

    // What the server wants asked

    private val asks = helperJson.parseToJsonElement(checkNotNull(javaClass.getResourceAsStream("/live-asks.json")).use { it.readBytes().decodeToString() }).jsonObject

    private fun showsWindow(name: String) = shows(*asks.getValue("windows").jsonObject.getValue(name).jsonObject.getValue("controls").jsonArray.map { it.jsonObject }.map { control ->
        """{%,"editable":${control["role"] == JsonPrimitive("AXTextField")},${control.toString().drop(1)}"""
    }.toTypedArray())

    /** The same file is in the server's tests, so what one side sends and answers is what the other expects. */
    @Test
    fun bothSidesAgreeOnEachExample() = runBlocking<Unit> {
        val examples = asks.getValue("examples").jsonArray.map { it.jsonObject }
        for (example in examples) {
            val name = example.getValue("name").jsonPrimitive.content
            showsWindow(example.getValue("window").jsonPrimitive.content)
            begin()
            assertEquals(asks.getValue("windows").jsonObject.getValue(example.getValue("window").jsonPrimitive.content).jsonObject.getValue("rows").jsonArray.joinToString("\n") { it.jsonPrimitive.content }, ask("screenObserve").fields.getValue("tree").jsonPrimitive.content, name)
            val snapshot = look()
            var asked = ""
            for (turn in example.getValue("exchange").jsonArray.map { it.jsonObject }) {
                val request = turn["request"]?.jsonObject
                if (request != null) {
                    val method = request.getValue("method").jsonPrimitive.content
                    val more = JsonObject(request - "method").toString().replace("<view>", snapshot).replace("<question>", asked).drop(1).dropLast(1)
                    val answer = async(Dispatchers.Default) { ask(method, ",$more").value }
                    when (turn["person"]?.jsonPrimitive?.content) {
                        "yes" -> live.allow(LiveOnce(question.number))
                        "no" -> live.deny()
                    }
                    val given = answer.await()
                    asked = (given as? JsonObject)?.get("needsYes")?.jsonPrimitive?.content ?: asked
                    assertEquals(turn.getValue("answer").toString().replace("<question>", asked), given.toString(), name)
                }
                turn["then"]?.let { showsWindow(it.jsonPrimitive.content) }
            }
            live.end()
        }
        assertTrue(examples.size > 20)
    }

    @Test
    fun theServerCanHaveThePersonAskedAboutWhatTheOwnCheckLetsThrough() = runBlocking<Unit> {
        shows(button("Send"), field("Digits"))
        val steps = listOf(
            Triple("""{"kind":"click","element":0}""", "buying", LiveQuestion(0, LiveAsk.MayBuy, null, null, null, LiveStep.Click("Send"), "Notes", ScreenBox(100, 100, 80, 30))),
            Triple("""{"kind":"set","element":1,"value":"4242"}""", "card", LiveQuestion(0, LiveAsk.CardDetails, null, null, null, LiveStep.Fill("Digits"), "Notes", ScreenBox(100, 140, 80, 30))),
        )
        for ((step, about, wanted) in steps) {
            begin()
            val before = acts().size
            val more = ""","ask":"$about""""
            assertNotNull(act(step, look(), more).needsYes, about)
            assertEquals(wanted, question.copy(number = 0))
            live.deny()
            assertNotNull(act(step, look(), more).needsYes, "after a no it asks again")
            time += 2.seconds
            live.allow(LiveOnce(question.number))
            assertNotNull(act(step, look(), more).needsYes, "a yes is for its view")
            live.allow(LiveOnce(question.number))
            time += 5.seconds
            val late = look()
            assertNotNull(act(step, late, more).needsYes)
            live.allow(LiveOnce(question.number))
            time += 5.seconds
            assertNotNull(act(step, late, more).needsYes, "a yes is over after 5 seconds")
            assertEquals(before, acts().size)
            live.allow(LiveOnce(question.number))
            assertEquals(1, act(step, late, more).completed)
            assertEquals(before + 1, acts().size)
        }
        // What was entered is not repeated on the bar.
        assertEquals(LiveNote.Filled("Digits", "Notes"), now?.note)
    }

    @Test
    fun anAskTakesNoOtherQuestionAwayAndIsReadStrictly() = runBlocking<Unit> {
        shows(*checkout)
        begin()
        // The app's own reason stays, as it knows more.
        assertNotNull(act(order, look(), ""","ask":"buying"""").needsYes)
        assertEquals(LiveAsk.Buys, question.ask)
        live.deny()
        for (odd in listOf("\"\"", "\"Buying\"", "\"none\"", "\"buying,card\"", "7", "true", "[\"buying\"]", "{}")) {
            val answer = act("""{"kind":"click","element":5}""", look(), ""","ask":$odd""")
            assertTrue(answer.error != null || answer.completed == 0, odd)
        }
        // What the app leaves to the person is not made possible by a question.
        shows(button("Next"), """{%,"role":"AXSheet"}""", """{%,"role":"AXStaticText","text":"RM 20.00"}""")
        assertEquals("A payment dialog is open, or the window can't be read. The person has to do this step.", act("""{"kind":"click","element":0}""", look(), ""","ask":"buying"""").fields["error"]?.jsonPrimitive?.content)
        assertNull(now?.question)
        assertEquals(emptyList(), acts())
        assertEquals("Select the app again to start live control.", computer.ask("""{"method":"screenAct","botId":"b","app":"Notes","ask":"buying","actions":[{"kind":"menu","path":["File"]}]}""").error)
        assertEquals(emptyList(), computer.screen.asked.toList())
    }

    /** "The window changed." is only for what may have been done. */
    @Test
    fun whatWasSentAndFailedIsNotCalledUndone() = runBlocking<Unit> {
        shows(button("Send"))
        begin()
        for (code in listOf("stale", "covered", "not_in_front")) {
            refuse("press", code)
            assertEquals("The window changed.", lookAndAct("""{"kind":"click","element":0}""").error, code)
        }
        tell("press", "\"ok\":{\"at\":[7,8]}")
        refuse("controls", "stale")
        val before = acts().size
        tell("controls", null)
        shows(button("Send"))
        val snapshot = look()
        refuse("controls", "stale")
        assertNothingDone(act("""{"kind":"click","element":0}""", snapshot))
        assertEquals(before, acts().size)
    }

    // Staying and switching

    @Test
    fun theBarTellsWhereTheServerRefusedToGo() = runBlocking<Unit> {
        begin()
        assertTrue(ask("screenCheck", ""","cannotSwitchTo":"Numbers"""").value.jsonPrimitive.boolean)
        assertEquals(LiveNote.CannotSwitch("Numbers"), now?.note)
        assertFalse(ask("screenCheck", ""","cannotSwitchTo":"Mail"""", app = "Mail").value.jsonPrimitive.boolean)
        assertEquals(LiveNote.CannotSwitch("Numbers"), now?.note)
        begin(switching = true)
        assertTrue(ask("screenCheck", ""","cannotSwitchTo":"Numbers"""").value.jsonPrimitive.boolean)
        assertNull(now?.note, "here it may go there")
        assertTrue(methods().none { it == "others" || it == "switch" })
    }

    @Test
    fun withTheBoxEmptyItNeverLeavesTheWindow() = runBlocking<Unit> {
        shows(button("Send"))
        begin()
        val snapshot = look()
        for (to in listOf("\"Mail\"", "\"Notes\"", "\"Plan\"", "\"Nadi Bot\"", """{"kind":"googleMaps","route":{}}""", "\"\"", "7")) {
            assertEquals(JsonNull, ask("screenSession", ""","switchTo":$to,"switching":true,"permission":"session"""").value, to)
        }
        assertEquals(LiveNote.CannotSwitch(null), now?.note)
        ask("screenSession", ""","switchTo":"Numbers"""")
        assertEquals(LiveNote.CannotSwitch("Numbers"), now?.note)
        assertEquals("Notes" to false, now?.place?.app to now?.yes?.switching)
        for (method in listOf("screenObserve", "screenWatch")) assertTrue(ask(method, app = "Mail").none { it is HostFrame.Value }, method)
        assertNotNull(act("""{"kind":"click","element":0}""", snapshot, app = "Mail").error)
        assertTrue(methods().none { it == "others" || it == "switch" })
        assertEquals(emptyList(), acts())
        assertTrue(ask("screenCheck").value.jsonPrimitive.boolean, "and it goes on where it is")
    }

    @Test
    fun withTheBoxTickedItGoesToTheWindowByItsThreeNumbers() = runBlocking<Unit> {
        shows(button("Send"))
        begin(switching = true)
        val snapshot = look()
        val went = ask("screenSession", ""","switchTo":" mail """").fields
        assertEquals(mapOf("app" to JsonPrimitive("Mail"), "name" to JsonPrimitive("Mail"), "permission" to JsonPrimitive("session"), "switching" to JsonPrimitive(true)), went.toMap())
        assertEquals("""{"target":7,"window":21,"pid":300,"started_ms":9}""", requests().last { it.getValue("method").jsonPrimitive.content == "switch" }["params"].toString())
        assertEquals(Triple("Mail", "Inbox", LiveNote.Switched("Mail")), now?.run { Triple(place?.app, place?.title, note) })
        assertNotNull(act("""{"kind":"click","element":0}""", snapshot).error, "what was chosen before, by the old name")
        assertNothingDone(act("""{"kind":"click","element":0}""", snapshot, app = "Mail"))
        assertEquals(emptyList(), acts())
        // By its title, and never to what is not open or is this app.
        assertEquals(JsonPrimitive("Mail"), ask("screenSession", ""","switchTo":"Draft"""").fields["app"])
        assertEquals("Draft", now?.place?.title)
        val before = methods().count { it == "switch" }
        for (to in listOf("Nadi Bot", "Numbers", "Mai")) assertEquals(JsonNull, ask("screenSession", ""","switchTo":"$to"""").value, to)
        assertEquals(before, methods().count { it == "switch" })
        // The helper refuses it, such as a private one.
        refuse("switch", "private")
        assertEquals(JsonNull, ask("screenSession", ""","switchTo":"Mail"""").value)
        assertEquals("Draft", now?.place?.title)
    }

    @Test
    fun aWindowThatClosesEndsTheSessionOnlyWithTheBoxEmpty() = runBlocking<Unit> {
        shows(button("Send"))
        begin()
        refuse("window_again", "window_gone")
        eventually("it ended") { now == null && ends.size == 1 }
        tell("window_again", null)
        begin(switching = true)
        refuse("window_again", "window_gone")
        eventually("the bar says so") { now != null && now?.place == null }
        assertTrue(ask("screenCheck").value.jsonPrimitive.boolean)
        tell("window_again", null)
        ask("screenSession", ""","switchTo":"Mail"""")
        assertEquals("Mail", now?.place?.app)
        assertEquals(1, ends.size)
    }

    @Test
    fun theBarFollowsTheTitleOfTheWindow() = runBlocking<Unit> {
        begin()
        tell("window_again", """"ok":{"title":"Another tab","bounds":[1,2,300,200],"hidden":false}""")
        eventually("the title came") { now?.place?.title == "Another tab" }
    }

    // The person's hand

    @Test
    fun theHandOfThePersonStopsEverythingUntilContinue() = runBlocking<Unit> {
        shows(button("Send"))
        for ((what, note) in listOf("move" to LiveNote.TookOver(true), "click" to LiveNote.TookOver(true), "scroll" to LiveNote.TookOver(true), "key" to LiveNote.TookOver(false))) {
            begin()
            val snapshot = look()
            person(what)
            assertEquals(LiveDoing.Paused to note, now?.doing to now?.note)
            assertEquals("hidden", drawn.all.last())
            val before = methods().size
            assertNotNull(ask("screenObserve").error)
            assertNotNull(act("""{"kind":"click","element":0}""", snapshot).error)
            assertEquals(listOf<HostFrame>(HostFrame.Done), ask("screenWatch", ""","snapshot":"$snapshot""""))
            assertEquals(emptyList(), methods().drop(before).filter { it != "window_again" }, "nothing is read, pictured or done")
            assertTrue(ask("screenCheck").value.jsonPrimitive.boolean, "but the session lives")
            live.resume()
            assertEquals(LiveDoing.Listening to null, now?.doing to now?.note)
            assertNothingDone(act("""{"kind":"click","element":0}""", snapshot), "what was chosen before the pause")
            assertEquals(1, act("""{"kind":"click","element":0}""", look()).completed)
        }
    }

    @Test
    fun aHandOnItsWayToTheBarNeedsNoContinue() = runBlocking<Unit> {
        begin()
        drawn.isOver = true
        person("move", "click", "scroll")
        assertEquals(LiveDoing.Listening, now?.doing)
        // Away from it again.
        drawn.isOver = false
        person("move")
        assertEquals(LiveDoing.Listening, now?.doing)
        time += 2.seconds
        person("move")
        assertEquals(LiveDoing.Paused, now?.doing)
        time += 500.milliseconds
        drawn.isOver = true
        person("move")
        assertEquals(LiveDoing.Listening, now?.doing)
        // It did something else first, or came much later.
        for (then in listOf<suspend () -> Unit>({ person("click") }, { time += 2.seconds })) {
            drawn.isOver = false
            time += 2.seconds
            person("move")
            then()
            drawn.isOver = true
            person("move")
            assertEquals(LiveDoing.Paused, now?.doing)
            live.resume()
        }
    }

    @Test
    fun movingToTheQuestionDoesNotTakeItAway() = runBlocking<Unit> {
        shows(*checkout)
        begin()
        lookAndAct(order)
        person("move")
        assertNotNull(now?.question)
        person("key")
        assertEquals(LiveDoing.Paused to null, now?.doing to now?.question)
    }

    @Test
    fun aPasswordFieldWaitsForThePerson() = runBlocking<Unit> {
        shows(field("Password"))
        begin()
        refuse("fill", "protected")
        assertEquals("Passwords can't be filled in here. The person types it.", lookAndAct("""{"kind":"set","element":0,"value":"x"}""").error)
        assertEquals(LiveDoing.NeedsYou to LiveNote.Password, now?.doing to now?.note)
        assertNotNull(ask("screenObserve").error)
        live.resume()
        assertEquals(LiveDoing.Listening, now?.doing)
        look()
    }

    // Silence

    private suspend fun goesSilent() {
        time += 595.seconds
        eventually("the bar says it ends soon") { now?.endsSoon == true }
    }

    private suspend fun endsNow(what: String = "") {
        time += 5.seconds
        eventually("it ended: $what") { ends.isNotEmpty() }
        assertEquals(listOf(LiveEnd(LiveRefusal.Silent, began = true)), ends.toList(), what)
        assertNull(now, what)
        ends.clear()
    }

    @Test
    fun itEndsTenMinutesAfterAllowAndSaysSoAMinuteBefore() = runBlocking<Unit> {
        shows(button("Send"))
        begin()
        time += 539.seconds
        delay(100)
        assertEquals(false, now?.endsSoon)
        time += 1.seconds
        eventually("the bar says it ends soon") { now?.endsSoon == true }
        time += 59.seconds
        delay(100)
        assertTrue(ask("screenCheck").value.jsonPrimitive.boolean, "not a second before")
        val snapshot = look()
        time += 1.seconds
        eventually("it ended") { ends.isNotEmpty() }
        assertEquals(LiveEnd(LiveRefusal.Silent, began = true), ends.single())
        assertNull(now)
        assertEquals("hidden", drawn.all.last())
        // Nothing works with the old permission.
        assertEquals(JsonNull, ask("screenSession").value)
        assertFalse(ask("screenCheck").value.jsonPrimitive.boolean)
        assertNotNull(ask("screenObserve").error)
        assertNotNull(act("""{"kind":"click","element":0}""", snapshot).error)
        assertEquals(listOf<HostFrame>(HostFrame.Done), ask("screenWatch", ""","snapshot":"$snapshot""""))
        live.spoke()
        live.resume()
        assertNull(now)
        assertEquals(emptyList(), acts())
        eventually("the window is let go of") { !ProcessHandle.of(helpers.last().processId).map { it.isAlive }.orElse(false) }
    }

    @Test
    fun eachSignOfThePersonStartsTheTenMinutesAgain() = runBlocking<Unit> {
        shows(button("Send"))
        val signs = mapOf<String, suspend () -> Unit>(
            "a click" to { press("click", by = 0) },
            "a key" to { press("key", by = 0) },
            "a click through Screen Sharing" to { press("click", by = SHARING) },
            "a click on the bar" to {
                drawn.isOver = true
                press("click", by = 0)
                drawn.isOver = false
            },
            "Continue" to { live.resume() },
            "speech" to { live.spoke() },
        )
        for ((sign, happens) in signs) {
            begin()
            goesSilent()
            happens()
            eventually("the note goes: $sign") { now?.endsSoon == false }
            time += 530.seconds
            delay(100)
            assertEquals(false, now?.endsSoon, sign)
            time += 65.seconds
            eventually("it counts again: $sign") { now?.endsSoon == true }
            assertEquals(emptyList(), ends.toList(), sign)
            endsNow(sign)
        }
    }

    @Test
    fun movingScrollingTheBotAndOtherProgramsDoNot() = runBlocking<Unit> {
        shows(button("Send"))
        val others = mapOf<String, suspend () -> Unit>(
            "moving" to { person("move") },
            "scrolling" to { person("scroll") },
            "moving to the bar, which goes on by itself" to {
                person("move")
                drawn.isOver = true
                person("move")
                drawn.isOver = false
                assertEquals(LiveDoing.Listening, now?.doing)
            },
            "a program's click" to { press("click", by = 77) },
            "a program's key" to { press("key", by = 77) },
            "a program's click on the bar" to {
                drawn.isOver = true
                press("click", by = 77)
                drawn.isOver = false
            },
            "a program's Deny" to { live.deny() },
            "the bot" to { assertEquals(1, lookAndAct("""{"kind":"click","element":0}""").completed) },
        )
        for ((what, happens) in others) {
            begin()
            goesSilent()
            happens()
            delay(60)
            assertEquals(true, now?.endsSoon, what)
            endsNow(what)
        }
    }

    @Test
    fun itAlsoEndsInAPauseAndKeepsWhyItIsPaused() = runBlocking<Unit> {
        shows(field("Password"))
        begin()
        person("click")
        goesSilent()
        assertEquals(LiveDoing.Paused to LiveNote.TookOver(true), now?.doing to now?.note)
        endsNow("paused")
        begin()
        refuse("fill", "protected")
        lookAndAct("""{"kind":"set","element":0,"value":"x"}""")
        goesSilent()
        assertEquals(LiveDoing.NeedsYou to LiveNote.Password, now?.doing to now?.note)
        endsNow("password")
    }

    @Test
    fun anOpenQuestionStaysAndCountsAsNoWhenItEnds() = runBlocking<Unit> {
        shows(*checkout)
        begin()
        val snapshot = look()
        val name = assertNotNull(act(order, snapshot).needsYes)
        val asked = question
        val waits = async(Dispatchers.Default) { answered(name) }
        goesSilent()
        assertEquals(asked, now?.question)
        endsNow()
        assertFalse(waits.await())
        assertFalse(hold.held)
        live.allow(LiveOnce(asked.number))
        assertNotNull(act(order, snapshot).error)
        assertEquals(emptyList(), acts())
    }

    @Test
    fun itEndsWithoutWaitingForAnActionThatHangs() = runBlocking<Unit> {
        shows(button("Send"))
        begin()
        val snapshot = look()
        val waits = Path.of("$log.press.waits").also(told::add).also { it.writeText("") }
        val action = async(Dispatchers.Default) { act("""{"kind":"click","element":0}""", snapshot) }
        eventually("the helper was asked") { "press" in methods() }
        goesSilent()
        endsNow()
        assertEquals("Select the app again to start live control.", action.await().error)
        waits.deleteIfExists()
    }

    // Stop

    @Test
    fun stopEndsItInTheMiddleOfAnActionWithoutWaiting() = runBlocking<Unit> {
        shows(button("Send"))
        begin()
        val snapshot = look()
        val waits = Path.of("$log.press.waits").also(told::add).also { it.writeText("") }
        val action = async(Dispatchers.Default) { act("""{"kind":"click","element":0}""", snapshot) }
        eventually("the helper was asked") { "press" in methods() }
        assertEquals(LiveDoing.Working, now?.doing)
        val since = System.nanoTime()
        live.stop()
        assertTrue(System.nanoTime() - since < 500_000_000, "it waits for nothing, not even for a helper that hangs")
        assertNull(now)
        // The helper is ended by force when it does not end by itself.
        eventually("the helper is gone") { !ProcessHandle.of(helpers.last().processId).map { it.isAlive }.orElse(false) }
        assertEquals("Select the app again to start live control.", action.await().error)
        assertTrue(drawn.all.none { it.startsWith("ring") })
        assertEquals("hidden", drawn.all.last())
        waits.deleteIfExists()
        assertFalse(ask("screenCheck").value.jsonPrimitive.boolean)
    }

    @Test
    fun itSaysThatItWorksOnlyWhileItDoes() = runBlocking<Unit> {
        shows(button("Send"))
        begin()
        assertEquals(LiveDoing.Listening, now?.doing)
        lookAndAct("""{"kind":"click","element":0}""")
        assertEquals(LiveDoing.Working, now?.doing)
        eventually("it rests") { now?.doing == LiveDoing.Listening }
    }

    private companion object {
        const val SHARING = 5L
        val ACTS = setOf("press", "fill", "pick", "click", "scroll", "type", "hotkey")
    }
}
