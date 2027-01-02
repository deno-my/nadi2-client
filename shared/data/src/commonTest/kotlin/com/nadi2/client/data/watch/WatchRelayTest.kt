package com.nadi2.client.data.watch

import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SecureStore
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.siri.SiriSession
import com.nadi2.client.data.thread.FakeThreadServer
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class WatchRelayTest {
    private val config = Nadi2Config("https://example.test")
    private val nonce = "5B2B7C7E-8B8C-4B77-8F5B-0D6B8A2E9F42"
    private val writer = WatchChat(WatchChatKind.BOT, "b1", "Writer", "s1")
    private val send = "/api/app/thread/send"
    private val answer = "/api/app/thread/answer"
    private val transcribe = "/api/app/voice/transcribe"

    private class Looks(private val size: Int = 3) : WatchLooks {
        val drawn = mutableListOf<String>()
        override fun colors(row: ChatRow) = WatchColors(row.color, "#101010", "#FFFFFF")
        override suspend fun row(row: ChatRow) = ByteArray(size).also { drawn += row.id }
        override suspend fun face(row: ChatRow) = byteArrayOf(7)
        override suspend fun moving(row: ChatRow, frames: Int) = ByteArray(frames)
    }

    private inner class Phone(val test: TestScope, val server: FakeThreadServer = FakeThreadServer(test), store: SecureStore = InMemorySecureStore(), looks: WatchLooks = Looks()) {
        val tokens = SessionTokenStore(store)
        var shown: String? = "s1"
        val relay = WatchRelay(SiriSession(tokens, config, { shown }, engine = server.engine), looks, { "ms" }, now = { Instant.parse("2027-01-01T03:00:00Z") })

        init {
            server.json("/api/app/me", ME)
            server.json("/api/app/spaces", spaces(space("s1", "Work", bot("b1", "Writer") + "," + bot("b2", "Travel", status = "waiting_input")), space("s2", "Personal", bot("b3", "Invoices", status = "running", unread = true), isDefault = true)))
            server.json("/api/app/ai-consent", """{"scope":"x","version":"1","recipients":[]}""")
            server.json(send, """{"taskId":"t","runId":"r1","seq":12}""")
            server.json(answer, """{"ok":true}""")
        }

        suspend fun signIn(token: String = "t") = tokens.saveToken(config, token)

        suspend fun ask(request: WatchRequest): WatchReply {
            val reply = relay.handle(WatchJson.encodeToString(WatchRequest.serializer(), request).encodeToByteArray())
            assertTrue(reply.size <= 65_536, "${reply.size} bytes")
            return WatchJson.decodeFromString(WatchReply.serializer(), reply.decodeToString())
        }

        suspend fun list(space: String? = null, chat: WatchChat? = null, version: Int? = WATCH_VERSION, known: List<String>? = null) =
            ask(WatchRequest(WatchAction.CHATS, chat = chat, space = space, version = version, known = known))

        suspend fun scope() = assertNotNull(list().scope)
    }

    private fun TestScope.phone() = Phone(this)

    private suspend fun TestScope.signedIn() = phone().also { it.signIn() }

    private fun Phone.refuses(path: String, status: Int, code: String? = null) =
        server.json(path, """{"message":"No."${code?.let { ""","code":"$it"""" }.orEmpty()}}""", HttpStatusCode.fromValue(status))

    private fun chatWith(vararg messages: String, runs: String = "", cursor: Long = 10) = """{"threadId":"t1","cursor":$cursor,"messages":[${messages.joinToString(",")}],"activeRuns":[$runs]}"""

    private fun asks(block: String) = """{"id":"m5","threadId":"t1","seq":5,"role":"bot","botId":"b1","runId":"r1","blocks":[$block],"createdAt":"2027-01-01T02:00:00.000Z"}"""

    private val waiting = """{"id":"r1","userId":"me","botId":"b1","threadId":"t1","taskId":"t","status":"waiting_input","trigger":"user","createdAt":"2027-01-01T02:00:00.000Z"}"""
    private val hotelCard = """{"kind":"ask","text":"Which hotel?","detail":"Two nights","actions":[{"id":"choice-1","label":"Sea view"},{"id":"choice-2","label":"The cheapest"}]}"""
    private val hotelPrompt = WatchPrompt(WatchPromptKind.QUESTION, "Which hotel?", "Two nights", listOf(WatchOption("choice-1", "Sea view"), WatchOption("choice-2", "The cheapest")))

    /** What a Watch app from before permissions went to the iPhone sends with its answer to [permissionCard]. */
    private val permission = WatchPrompt(WatchPromptKind.APPROVAL, "Allow Notes add?", "Text: Hi", listOf(WatchOption("allow", "Allow once"), WatchOption("deny", "Deny")), "e1")
    private fun permissionCard(tool: String) =
        """{"kind":"ask","text":"Allow Notes add?","detail":"Text: Hi","approvalEffectId":"e1","status":"pending","standingAllowed":true,"ruleDraft":{"toolName":"$tool"},"actions":[{"id":"allow","label":"Allow once"},{"id":"deny","label":"Deny"}]}"""

    // Reading

    @Test
    fun signedOutOfflineAndBeforeTheFirstUnlockEachSaySo() = runTest {
        val phone = phone()
        for (request in listOf(WatchRequest(WatchAction.CHATS), WatchRequest(WatchAction.SEND, chat = writer, text = "Hi", nonce = nonce))) assertEquals(WatchFailure.SIGN_IN, phone.ask(request).error)
        assertEquals(emptyList(), phone.server.requests, "nothing is asked of the server")
        assertEquals(listOf(false, ""), phone.relay.context("1", "2").let { listOf(it.signedIn, it.identity) })

        phone.signIn()
        phone.server.routes["/api/app/spaces"] = { throw IllegalStateException("connection refused") }
        assertEquals(WatchFailure.UNAVAILABLE, phone.list().error)
        phone.server.routes["/api/app/spaces"] = { delay(60_000); respond("") }
        assertEquals(WatchFailure.UNAVAILABLE, phone.list().error)

        val locked = object : SecureStore {
            override suspend fun read(key: String): String? = error("Keychain read failed (-25308)")
            override suspend fun write(key: String, value: String) = Unit
            override suspend fun delete(key: String) = Unit
        }
        val off = Phone(this, store = locked)
        assertEquals(WatchFailure.UNLOCK_PHONE, off.list().error)
        assertNull(off.relay.context("1", "2").signedIn, "it cannot tell, so the Watch keeps what it shows")
    }

    @Test
    fun theListShowsOneSpaceAndTheOthersToChoose() = runTest {
        val phone = signedIn()
        val list = phone.list()
        assertEquals("s1", list.space)
        assertEquals(listOf("Travel", "Writer"), list.chats?.map { it.chat.name }, "in the order of the iPhone's list")
        assertEquals(listOf(WatchDoing.NEEDS_YOU, WatchDoing.QUIET), list.chats?.map { it.doing })
        assertEquals(listOf(WatchSpace("s1", "Work"), WatchSpace("s2", "Personal", 1, personal = true)), list.spaces)
        assertEquals(setOf("b1", "b2", "b3"), list.bots?.map { it.id }?.toSet(), "the watch face offers the bots of every Space")
        assertEquals(listOf("#101010", "#FFFFFF"), list.chats!!.first().let { listOf(it.bubble, it.bubbleText) })

        val other = phone.list(space = "s2")
        assertEquals(listOf("s2", "Invoices", WatchDoing.WORKING, true), other.chats!!.single().let { listOf(other.space, it.chat.name, it.doing, it.unread) })
        // A complication can open a bot of a Space that is not the one shown.
        assertEquals("s2", phone.list(space = "s1", chat = WatchChat(WatchChatKind.BOT, "b3", "")).space)
        assertEquals("s1", phone.list(space = "gone").space)
    }

    @Test
    fun oneSpaceHasNoChoiceAndNoChatsIsAnEmptyList() = runTest {
        val phone = signedIn()
        phone.server.json("/api/app/spaces", spaces(space("s1", "Work", "")))
        val list = phone.list()
        assertNull(list.error)
        assertEquals(emptyList(), list.chats)
        assertNull(list.spaces)
    }

    @Test
    fun theWatchAppBeforeThisOneKeepsItsListAndHasNoCalls() = runTest {
        val phone = signedIn()
        val list = phone.list(version = null)
        assertEquals(listOf("Work", "Work", "Personal"), list.chats?.map { it.space })
        assertEquals("", list.liveSpace)
        assertNull(list.spaces)
        val access = phone.ask(WatchRequest(WatchAction.CALL_ACCESS))
        assertNull(access.error)
    }

    @Test
    fun aSpaceThatWasLeftIsNotTheEndOfTheSession() = runTest {
        val phone = signedIn()
        val list = phone.server.routes.getValue("/api/app/spaces")
        phone.shown = "left"
        phone.server.routes["/api/app/spaces"] = { if (it.headers["x-nadi2-space-id"] == "left") respond("""{"message":"Unauthorized"}""", HttpStatusCode.Unauthorized, FakeThreadServer.JSON) else list(it) }
        assertEquals("s1", phone.list().space)

        val scope = phone.scope()
        for (path in listOf("/api/app/thread", send)) phone.refuses(path, 401)
        assertEquals(WatchFailure.RELOAD, phone.ask(WatchRequest(WatchAction.THREAD, scope, writer)).error)
        assertEquals(WatchFailure.RELOAD, phone.ask(WatchRequest(WatchAction.SEND, scope, writer, text = "Hi", nonce = nonce)).error)
        phone.refuses("/api/app/me", 401)
        assertEquals(WatchFailure.SIGN_IN, phone.ask(WatchRequest(WatchAction.SEND, scope, writer, text = "Hi", nonce = nonce)).error)
    }

    @Test
    fun anAnswerForAnotherSignInIsNeverGiven() = runTest {
        val phone = signedIn()
        val scope = phone.scope()
        assertEquals(scope, phone.scope(), "the same for one sign-in, also after iOS started the app again")
        assertEquals(scope, phone.relay.context("1", "2").identity)
        phone.signIn("another")
        assertNotEquals(scope, phone.scope())
        assertEquals(WatchFailure.RELOAD, phone.ask(WatchRequest(WatchAction.SEND, scope, writer, text = "Hi", nonce = nonce)).error)
        assertEquals(emptyList(), phone.server.paths(send))

        // Signed in as someone else while the server answers.
        val list = phone.server.routes.getValue("/api/app/spaces")
        phone.server.routes["/api/app/spaces"] = { phone.signIn("a third"); list(it) }
        assertEquals(WatchFailure.RELOAD, phone.list().let { assertNull(it.chats); it.error })
    }

    @Test
    fun aLongListFitsOneMessageAndKeepsTheChatThatWasOpened() = runTest {
        val phone = Phone(this, looks = Looks(size = 5_000)).also { it.signIn() }
        val bots = (1..150).joinToString(",") { bot("bot-with-a-long-id-$it", "Bot $it " + "n".repeat(80), preview = "é".repeat(300), minute = it % 60) }
        phone.server.json("/api/app/spaces", spaces(space("s1", "Work", bots), space("s2", "Personal", bot("b3", "Invoices"))))
        for (version in listOf(null, WATCH_VERSION)) {
            val list = phone.list(version = version, chat = WatchChat(WatchChatKind.BOT, "bot-with-a-long-id-60", ""))
            assertNull(list.error)
            assertTrue(list.chats!!.size > 20, "${list.chats!!.size}")
            assertTrue(list.chats!!.any { it.chat.id == "bot-with-a-long-id-60" })
            assertTrue(WatchJson.encodeToString(WatchReply.serializer(), list).encodeToByteArray().size <= 60_000)
        }
    }

    @Test
    fun picturesComeOnceAndTheRestWhenAsked() = runTest {
        val looks = Looks(size = 10_000)
        val phone = Phone(this, looks = looks).also { it.signIn() }
        phone.server.json("/api/app/spaces", spaces(space("s1", "Work", (1..5).joinToString(",") { bot("b$it", "Bot $it", minute = 50 - it) })))
        val list = phone.list()
        assertEquals(listOf(true, true, false, false, false), list.chats?.map { it.avatar != null })
        val third = list.chats!![2]
        assertEquals(10_000, phone.ask(WatchRequest(WatchAction.PICTURE, list.scope, bot = "b3", pictureKey = third.picture, pictureUse = "row")).picture?.size)
        assertContentEquals(byteArrayOf(7), phone.ask(WatchRequest(WatchAction.PICTURE, list.scope, bot = "b3", pictureKey = third.picture)).picture)
        assertEquals(WATCH_FRAMES, phone.ask(WatchRequest(WatchAction.PICTURE, list.scope, bot = "b3", pictureKey = third.picture, pictureUse = "moving")).picture?.size)
        assertEquals(WatchFailure.RELOAD, phone.ask(WatchRequest(WatchAction.PICTURE, list.scope, bot = "b3", pictureKey = "old")).error)
        val next = phone.list(known = list.chats!!.take(3).map { it.picture!! })
        assertEquals(listOf(false, false, false, true, true), next.chats?.map { it.avatar != null })
        assertEquals(listOf("b1", "b2", "b3", "b4", "b5"), looks.drawn.distinct())
    }

    @Test
    fun aChatIsReadAndMarkedAsReadOnce() = runTest {
        val phone = signedIn()
        val scope = phone.scope()
        phone.server.json("/api/app/thread", FakeThreadServer.thread(listOf(FakeThreadServer.message("m1", 1, "user", "Hi"), FakeThreadServer.message("m2", 2, "bot", "Hello", "b1"))))
        val chat = phone.ask(WatchRequest(WatchAction.THREAD, scope, writer, version = WATCH_VERSION))
        assertEquals(listOf("Hi", "Hello"), chat.messages?.map { it.text })
        assertEquals(false, chat.botWorking)
        phone.ask(WatchRequest(WatchAction.THREAD, scope, writer, version = WATCH_VERSION))
        assertEquals(listOf("s1"), phone.server.paths("/api/app/thread/read").map { it.headers["x-nadi2-space-id"] })
        phone.refuses("/api/app/thread", 404)
        assertEquals(WatchFailure.RELOAD, phone.ask(WatchRequest(WatchAction.THREAD, scope, writer)).error)
    }

    @Test
    fun aWaitAnswersWhenTheChatChangesOrTimeIsUp() = runTest {
        val phone = signedIn()
        val scope = phone.scope()
        val wait = WatchRequest(WatchAction.WAIT, scope, writer)
        assertEquals(true, phone.ask(wait).changed, "without a read there is nothing to wait from")
        phone.server.json("/api/app/thread", FakeThreadServer.thread(emptyList()))
        phone.ask(WatchRequest(WatchAction.THREAD, scope, writer))

        val first = async { phone.ask(wait) }
        runCurrent()
        phone.server.send(FakeThreadServer.event(11, "run.step", "{}"))
        runCurrent()
        assertFalse(first.isCompleted)
        val since = currentTime
        assertNull(first.await().changed)
        assertEquals(20_000, currentTime - since)
        assertEquals("10", phone.server.paths("/api/app/thread/events").last().url.parameters["cursor"])

        phone.server.stream = io.ktor.utils.io.ByteChannel()
        val second = async { phone.ask(wait) }
        runCurrent()
        assertEquals("11", phone.server.paths("/api/app/thread/events").last().url.parameters["cursor"])
        phone.server.send(FakeThreadServer.event(12, "thread.message.created", "{}"))
        runCurrent()
        assertEquals(true, second.await().changed)
    }

    @Test
    fun aNewWaitEndsTheLastAndSoDoesSleep() = runTest {
        val phone = signedIn()
        val scope = phone.scope()
        phone.server.json("/api/app/thread", FakeThreadServer.thread(emptyList()))
        phone.ask(WatchRequest(WatchAction.THREAD, scope, writer))
        val first = async { phone.ask(WatchRequest(WatchAction.WAIT, scope, writer)) }
        runCurrent()
        phone.server.stream = io.ktor.utils.io.ByteChannel()
        val second = async { phone.ask(WatchRequest(WatchAction.WAIT, scope, writer)) }
        runCurrent()
        assertTrue(first.isCompleted)
        assertFalse(second.isCompleted)
        phone.relay.endWait()
        runCurrent()
        assertTrue(second.isCompleted)
        phone.server.streamUp = false
        assertEquals(WatchFailure.UNAVAILABLE, phone.ask(WatchRequest(WatchAction.WAIT, scope, writer)).error)
    }

    // Requests

    @Test
    fun anAnswerGoesToTheRequestThatIsStillTheSame() = runTest {
        val phone = signedIn()
        val scope = phone.scope()
        phone.server.json("/api/app/thread", chatWith(asks(hotelCard), runs = waiting))
        fun answer(text: String, prompt: WatchPrompt? = hotelPrompt, message: String = "m5") = WatchRequest(WatchAction.ANSWER, scope, writer, text = text, nonce = nonce, messageId = message, prompt = prompt)
        assertNull(phone.ask(answer("choice-1")).error)
        assertEquals("""{"botId":"b1","runId":"r1","messageId":"m5","answer":"choice-1"}""", phone.server.bodies.last())
        for (bad in listOf(answer("allow"), answer("yes"), answer("choice-1", prompt = null), answer("choice-1", hotelPrompt.copy(detail = "One night")), answer("choice-1", message = "m9"), answer("choice-1", PHONE_PROMPT), answer(" "))) {
            assertEquals(WatchFailure.REJECTED, phone.ask(bad).error)
        }
        // It changed on the server while the Watch showed it.
        for (changed in listOf(hotelCard.replace("Two nights", "One night"), hotelCard.replace("Sea view", "Hill view"), hotelCard.replace("\"Two nights\"", "\"Two nights\",\"receipt\":{}"), hotelCard.replace("\"Two nights\"", "\"Two nights\",\"input\":\"secret\""))) {
            phone.server.json("/api/app/thread", chatWith(asks(changed), runs = waiting))
            assertEquals(WatchFailure.REJECTED, phone.ask(answer("choice-1")).error, changed)
        }
        phone.server.json("/api/app/thread", chatWith(asks("""{"kind":"image"},{"kind":"ask","text":"Post this?"}"""), runs = waiting))
        assertEquals(WatchFailure.REJECTED, phone.ask(answer("yes", WatchPrompt(WatchPromptKind.QUESTION, "Post this?", options = emptyList()))).error, "about a picture")
        phone.server.json("/api/app/thread", chatWith(asks(hotelCard), runs = waiting.replace("\"me\"", "\"aina\"")))
        assertEquals(WatchFailure.REJECTED, phone.ask(answer("choice-1")).error, "another person's request")
        assertEquals(1, phone.server.paths(this@WatchRelayTest.answer).size)
    }

    @Test
    fun whatIsForTheIPhoneIsNeverAnsweredFromTheWatch() = runTest {
        val phone = signedIn()
        val scope = phone.scope()
        for (card in listOf(
            """{"kind":"ask","text":"Your key?","input":"secret"}""",
            """{"kind":"ask","text":"The code?","oneTimeCode":{"origin":"https://a.test"}}""",
            hotelCard.replace("\"Two nights\"", "\"Two nights\",\"receipt\":{\"total\":\"RM 20\"}"),
            hotelCard.replace("\"Two nights\"", "\"Two nights\",\"credential\":{}"),
        )) {
            phone.server.json("/api/app/thread", chatWith(asks(card), runs = waiting))
            val shown = phone.ask(WatchRequest(WatchAction.THREAD, scope, writer)).messages!!.single().prompt
            assertEquals(if ("receipt" in card) PHONE_PROMPT else SECRET_PROMPT, shown)
            for (prompt in listOf(shown, hotelPrompt, WatchPrompt(WatchPromptKind.QUESTION, "Your key?", options = emptyList()))) {
                assertEquals(WatchFailure.REJECTED, phone.ask(WatchRequest(WatchAction.ANSWER, scope, writer, text = "choice-1", nonce = nonce, messageId = "m5", prompt = prompt)).error)
            }
        }
        assertEquals(emptyList(), phone.server.paths(answer))
    }

    /** Also when an old screen of the Watch still shows one: neither button reaches the server, and only its title the Watch. */
    @Test
    fun noActionInAConnectedAppIsAllowedOrDeniedFromTheWatch() = runTest {
        val phone = signedIn()
        val scope = phone.scope()
        for (tool in listOf("gmail-create-label", "stripe_create_payment_intent", "mcp__notes__add", "AIRTABLE_CREATE_RECORD", "installed__i1__create_order")) {
            phone.server.json("/api/app/thread", chatWith(asks(permissionCard(tool)), runs = waiting))
            val named = PHONE_PROMPT.copy(title = "Allow Notes add?")
            // The Watch app before this one shows its own words for it.
            for (version in listOf(WATCH_VERSION, null)) {
                val request = WatchJson.encodeToString(WatchRequest.serializer(), WatchRequest(WatchAction.THREAD, scope, writer, version = version))
                val sent = phone.relay.handle(request.encodeToByteArray()).decodeToString()
                assertEquals("""{"messages":[{"id":"m5","fromUser":false,"text":"","prompt":{"kind":"phone","title":"Allow Notes add?","options":[]},"seq":5}],"botWorking":false}""", sent, tool)
            }
            for (shown in listOf(permission, permission.copy(kind = WatchPromptKind.QUESTION), named, named.copy(kind = WatchPromptKind.QUESTION), PHONE_PROMPT, null)) for (answer in listOf("allow", "deny")) {
                val request = WatchRequest(WatchAction.ANSWER, scope, writer, text = answer, nonce = nonce, messageId = "m5", prompt = shown)
                assertEquals(WatchFailure.REJECTED, phone.ask(request).error, "$tool $answer $shown")
            }
        }
        assertEquals(emptyList(), phone.server.paths(answer))
    }

    /** The server's preview can be the title of a permission, also after the bot was stopped, and nothing says so. */
    @Test
    fun theListHasNoWordsOfAPermission() = runTest {
        val phone = signedIn()
        val asked = "Allow Stripe charge?"
        // A server that does not say what goes on in a group.
        val group = """{"id":"g1","spaceId":"s1","name":"Trip","pinned":false,"sectionId":null,"unread":false,"preview":"$asked","updatedAt":"2027-01-01T02:00:00.000Z","members":[]}"""
        for (status in listOf("waiting_input", "running", "idle")) {
            phone.server.json("/api/app/spaces", spaces(space("s1", "Work", bot("b1", "Writer", status, preview = asked)).replace("\"groups\":[]", "\"groups\":[$group]")))
            for (version in listOf(WATCH_VERSION, null)) {
                val list = phone.list(version = version)
                assertEquals(setOf("Writer", "Trip"), list.chats?.map { it.chat.name }?.toSet())
                assertTrue("Stripe" !in WatchJson.encodeToString(WatchReply.serializer(), list), status)
            }
        }
    }

    @Test
    fun anAnswerWhoseReplyWasLostIsNotSentTwice() = runTest {
        val phone = signedIn()
        val scope = phone.scope()
        phone.server.json("/api/app/thread", chatWith(asks(hotelCard), runs = waiting))
        val request = WatchRequest(WatchAction.ANSWER, scope, writer, text = "choice-2", nonce = nonce, messageId = "m5", prompt = hotelPrompt)
        phone.server.routes[answer] = { delay(30_000); respond("") }
        assertEquals(WatchFailure.ANSWER_UNCONFIRMED, phone.ask(request).error)
        // It had arrived after all.
        phone.server.json("/api/app/thread", chatWith(asks(hotelCard.replace("\"Two nights\"", "\"Two nights\",\"status\":\"answered\",\"answer\":\"choice-2\""))))
        assertNull(phone.ask(request).error)
        assertEquals(WatchFailure.REJECTED, phone.ask(WatchRequest(WatchAction.ANSWER, scope, writer, text = "choice-1", nonce = nonce, messageId = "m5", prompt = hotelPrompt)).error, "answered otherwise")
        assertEquals(1, phone.server.paths(answer).size)
    }

    /** The Watch gave up waiting for the first try, which still runs here. */
    @Test
    fun twoTriesOfAnAnswerAtOnceAreBothTaken() = runTest {
        val phone = signedIn()
        val scope = phone.scope()
        fun request(text: String) = WatchRequest(WatchAction.ANSWER, scope, writer, text = text, nonce = nonce, messageId = "m5", prompt = hotelPrompt)
        suspend fun twice(second: String): List<WatchFailure?> {
            phone.server.json("/api/app/thread", chatWith(asks(hotelCard), runs = waiting))
            var taken = false
            // As the server does: the first is taken, and for the other the request is over.
            phone.server.routes[answer] = {
                delay(1_000)
                if (taken) {
                    respond("""{"message":"No."}""", HttpStatusCode.Conflict, FakeThreadServer.JSON)
                } else {
                    taken = true
                    phone.server.json("/api/app/thread", chatWith(asks(hotelCard.replace("\"Two nights\"", "\"Two nights\",\"status\":\"answered\",\"answer\":\"choice-2\""))))
                    respond("""{"ok":true}""", HttpStatusCode.OK, FakeThreadServer.JSON)
                }
            }
            val first = async { phone.ask(request("choice-2")).error }
            val other = async { delay(10); phone.ask(request(second)).error }
            return listOf(first.await(), other.await())
        }
        assertEquals(listOf(null, null), twice("choice-2"))
        assertEquals(listOf(null, WatchFailure.REJECTED), twice("choice-1"), "another answer is still refused")
        assertEquals(4, phone.server.paths(answer).size, "both had read the request before either was taken")
    }

    @Test
    fun anAnswerIsNotGivenForWhoeverSignedInMeanwhile() = runTest {
        val phone = signedIn()
        val scope = phone.scope()
        phone.server.routes["/api/app/thread"] = {
            phone.signIn("another")
            respond(chatWith(asks(hotelCard), runs = waiting), HttpStatusCode.OK, FakeThreadServer.JSON)
        }
        val request = WatchRequest(WatchAction.ANSWER, scope, writer, text = "choice-1", nonce = nonce, messageId = "m5", prompt = hotelPrompt)
        assertEquals(WatchFailure.RELOAD, phone.ask(request).error)
        assertEquals(emptyList(), phone.server.paths(answer))
    }

    // Sending

    @Test
    fun aMessageKeepsItsNumberSoARetryIsTakenOnce() = runTest {
        val phone = signedIn()
        val scope = phone.scope()
        val request = WatchRequest(WatchAction.SEND, scope, writer, text = " Hi ", nonce = nonce, version = WATCH_VERSION)
        phone.server.routes[send] = { delay(30_000); respond("") }
        assertEquals(WatchFailure.SEND_UNCONFIRMED, phone.ask(request).error)
        phone.server.json(send, """{"taskId":"t","runId":"r1","seq":12}""")
        assertEquals(12, phone.ask(request).seq)
        val sent = phone.server.bodies.filter { "clientNonce" in it }
        assertEquals(listOf("""{"botId":"b1","text":"Hi","clientNonce":"$nonce"}"""), sent.distinct())
        assertEquals(2, sent.size)
        phone.ask(WatchRequest(WatchAction.SEND, scope, WatchChat(WatchChatKind.GROUP, "g1", "Trip", "s2"), text = "Hi", nonce = nonce))
        assertTrue("\"groupId\":\"g1\"" in phone.server.bodies.last())
        assertEquals("s2", phone.server.paths(send).last().headers["x-nadi2-space-id"])
        for (bad in listOf(WatchRequest(WatchAction.SEND, scope, writer, text = "Hi"), WatchRequest(WatchAction.SEND, scope, writer, text = "x".repeat(9_000), nonce = nonce), WatchRequest("dance", scope, writer), WatchRequest(WatchAction.SEND, scope, text = "Hi", nonce = nonce))) {
            assertEquals(WatchFailure.REJECTED, phone.ask(bad).error)
        }
        assertEquals(WatchFailure.REJECTED, WatchJson.decodeFromString(WatchReply.serializer(), phone.relay.handle(ByteArray(70_000)).decodeToString()).error)
    }

    @Test
    fun aMessageThatIsRefusedSaysWhy() = runTest {
        val phone = signedIn()
        val scope = phone.scope()
        suspend fun refused(version: Int? = WATCH_VERSION) = phone.ask(WatchRequest(WatchAction.SEND, scope, writer, text = "Hi", nonce = nonce, version = version)).error
        phone.refuses(send, 402, "SUBSCRIPTION_REQUIRED")
        assertEquals(WatchFailure.CHOOSE_PLAN, refused())
        assertEquals(WatchFailure.SEND_REJECTED, refused(version = null), "the app before this one does not know that word")
        phone.refuses(send, 409)
        assertEquals(WatchFailure.SEND_REJECTED, refused())
        phone.refuses(send, 500)
        assertEquals(WatchFailure.SEND_UNCONFIRMED, refused())
        phone.server.json("/api/app/ai-consent", """{"scope":"x","version":"1","recipients":[{"key":"k","name":"Model","use":"model"}]}""")
        val before = phone.server.paths(send).size
        assertEquals(WatchFailure.CONSENT, refused())
        assertEquals(before, phone.server.paths(send).size)
    }

    // Voice

    private fun part(scope: String, n: Int, of: Int, id: String = nonce, chat: WatchChat = writer, size: Int = 2, version: Int? = WATCH_VERSION) =
        WatchRequest(WatchAction.TRANSCRIBE, scope, chat, nonce = id, audio = ByteArray(size) { n.toByte() }, part = n, parts = of, version = version)

    @Test
    fun aRecordingInPartsBecomesWords() = runTest {
        val phone = signedIn()
        val scope = phone.scope()
        phone.server.json(transcribe, """{"text":" Make it warmer. "}""")
        assertNull(phone.ask(part(scope, 0, 2)).let { assertNull(it.error); it.text })
        assertEquals(emptyList(), phone.server.paths(transcribe))
        assertEquals("Make it warmer.", phone.ask(part(scope, 1, 2)).text)
        assertEquals("""{"audioBase64":"AAABAQ==","mimeType":"audio/m4a","language":"ms"}""", phone.server.bodies.last())
    }

    @Test
    fun partsThatAreMissingLateOrTooManyAreRefused() = runTest {
        val phone = signedIn()
        val scope = phone.scope()
        phone.server.json(transcribe, """{"text":"Hi"}""")
        suspend fun failed(request: WatchRequest) = phone.ask(request).error == WatchFailure.REJECTED
        assertTrue(failed(part(scope, 1, 2)), "no first part")
        phone.ask(part(scope, 0, 3))
        assertTrue(failed(part(scope, 2, 3)), "one is missing")
        assertTrue(failed(part(scope, 1, 3)), "and the recording is given up")
        phone.ask(part(scope, 0, 2))
        assertTrue(failed(part(scope, 1, 2, chat = writer.copy(id = "b2"))), "for another chat")
        assertTrue(failed(part(scope, 0, 17)))
        assertTrue(failed(part(scope, 2, 2)))
        assertTrue(failed(part(scope, 0, 1, size = 0)))
        // A late part of the one before leaves the new one alone.
        phone.ask(part(scope, 0, 2, id = "old"))
        phone.ask(part(scope, 0, 2))
        assertTrue(failed(part(scope, 1, 2, id = "old")))
        assertEquals("Hi", phone.ask(part(scope, 1, 2)).text)
        for (n in 0..12) assertNull(phone.ask(part(scope, n, 16, size = 48_000)).error)
        assertTrue(failed(part(scope, 13, 16, size = 48_000)), "over 640,000 bytes")
        assertEquals(1, phone.server.paths(transcribe).size)
    }

    @Test
    fun aVoiceThatCannotBeUsedSaysWhy() = runTest {
        val phone = signedIn()
        val scope = phone.scope()
        suspend fun refused(status: Int, code: String? = null, version: Int? = WATCH_VERSION): WatchFailure? {
            phone.refuses(transcribe, status, code)
            return phone.ask(part(scope, 0, 1, version = version)).error
        }
        assertEquals(listOf(WatchFailure.VOICE_ACCOUNT, WatchFailure.VOICE_ACCOUNT, WatchFailure.NO_VOICE, WatchFailure.NO_VOICE), listOf(refused(402, "VOICE_OUT_OF_CREDIT"), refused(403, "VOICE_KEY_REJECTED"), refused(409), refused(400)))
        assertEquals(listOf(WatchFailure.CHOOSE_PLAN, WatchFailure.VOICE_ACCOUNT), listOf(refused(402, "SUBSCRIPTION_REQUIRED"), refused(402, "SUBSCRIPTION_REQUIRED", version = null)))
        assertEquals(listOf(WatchFailure.VOICE_BUSY, WatchFailure.VOICE_FAILED), listOf(refused(429), refused(429, version = null)))
        assertEquals(WatchFailure.VOICE_FAILED, refused(502))
        phone.server.routes[transcribe] = { delay(100_000); respond("") }
        assertEquals(WatchFailure.VOICE_FAILED, phone.ask(part(scope, 0, 1)).error)
        phone.server.routes[transcribe] = { phone.server.json("/api/app/me", ME); respond("""{"message":"Unauthorized"}""", HttpStatusCode.Unauthorized, FakeThreadServer.JSON) }
        assertEquals(WatchFailure.RELOAD, phone.ask(part(scope, 0, 1)).error)
    }

    /** The server names a voice service only when it is the person's own. The app's asks for nothing, also without credit. */
    @Test
    fun consentIsAskedOnlyForAVoiceServiceOfThePersonsOwn() = runTest {
        val phone = signedIn()
        val scope = phone.scope()
        phone.server.json(transcribe, """{"text":"Hi"}""")
        assertEquals("Hi", phone.ask(part(scope, 0, 1)).text)
        phone.server.json("/api/app/ai-consent", """{"scope":"x","version":"1","recipients":[{"key":"k","name":"Own voice","use":"voice"}]}""")
        assertEquals(WatchFailure.CONSENT, phone.ask(part(scope, 0, 1)).error)
        phone.server.json("/api/app/ai-consent", """{"scope":"x","version":"1","recipients":[{"key":"k","name":"Own voice","use":"voice","allowed":true}]}""")
        assertEquals("Hi", phone.ask(part(scope, 0, 1)).text)
        assertEquals(2, phone.server.paths(transcribe).size)
    }

    private companion object {
        const val ME = """{"userId":"me","email":"a@example.test","name":"A","spaceId":"s1","ticketBoardEnabled":false,"needsModel":false,"canChooseHostComputer":false,"sandboxProvider":"x","avatarStyle":"organic","billingEnabled":false}"""

        fun bot(id: String, name: String, status: String = "idle", unread: Boolean = false, preview: String = "Hello", minute: Int = 0) =
            """{"id":"$id","spaceId":"s1","name":"$name","title":"","color":"#8A694A","notifyOnFinish":true,"pinned":false,"sectionId":null,"unread":$unread,"parentBotId":null,"preview":"$preview","status":"$status","updatedAt":"2027-01-01T02:${minute.toString().padStart(2, '0')}:00.000Z"}"""

        fun space(id: String, name: String, bots: String, isDefault: Boolean = false) = """{"id":"$id","name":"$name","isDefault":$isDefault,"hasContent":true,"bots":[$bots],"groups":[],"externalConversations":[],"botSections":[]}"""

        fun spaces(vararg spaces: String) = """{"current":{"id":"s1","name":"Work","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[${spaces.joinToString(",")}]}"""
    }
}
