package com.nadi2.client.data.thread

import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.FakeThreadServer.Companion.JSON
import com.nadi2.client.data.thread.FakeThreadServer.Companion.decode
import com.nadi2.client.data.thread.FakeThreadServer.Companion.event
import com.nadi2.client.data.thread.FakeThreadServer.Companion.thread
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.errors.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.asTimeZone
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CardsTest {
    private val target = ChatTarget(botId = "b1")
    // An offset, not a name: the web target has no time zone names in tests.
    private val kl: TimeZone = UtcOffset(hours = 8).asTimeZone()

    private fun part(json: String) = ChatMessage.partOf(Nadi2Json.parseToJsonElement(json))

    private val approval =
        """{"kind":"ask","text":"Allow Gmail send email?","detail":"To: team@example.com","approvalEffectId":"e1",""" +
            """"actions":[{"id":"allow","label":"Allow"},{"id":"always","label":"Always"},{"id":"deny","label":"Deny"}]"""
    private val question =
        """{"kind":"ask","text":"Which hotel should I book?","actions":[{"id":"a","label":"Areca"},{"id":"b","label":"Seven"}]"""
    private val form =
        """{"kind":"tool_question","question":{"source":"Google Calendar","message":"Fill in","fields":[""" +
            """{"name":"title","label":"Title","required":true,"type":"text","maxLength":80}]},"expiresAt":"2026-12-13T10:00:00Z","publicKey":"k","status":"""

    private fun card(id: String, block: String, runId: String = "r1") =
        """{"id":"$id","threadId":"t1","seq":1,"role":"bot","blocks":[$block],"botId":"b1","runId":"$runId","createdAt":"2026-12-09T10:00:00.000Z"}"""

    private fun runs(status: String, user: String = "u1") =
        ""","activeRuns":[{"id":"r1","userId":"$user","botId":"b1","threadId":"t1","taskId":"k","status":"$status","trigger":"user","createdAt":"2026-12-09T10:00:00.000Z"}]"""

    private fun TestScope.waiting(block: String, status: String = "waiting_input", user: String = "u1"): Pair<FakeThreadServer, ThreadStore> {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread", thread(listOf(card("m1", block)), extra = runs(status, user)))
        server.json(
            "/api/app/me",
            """{"ticketBoardEnabled":false,"userId":"u1","email":"a@example.test","name":"A","spaceId":"s","needsModel":false,""" +
                """"canChooseHostComputer":false,"sandboxProvider":"x","avatarStyle":"organic","billingEnabled":false}""",
        )
        return server to ThreadStore(server.api, target, backgroundScope)
    }

    private fun ThreadStore.card() = state.value.messages.single().let { state.value.cardAccess(it, it.parts.single()) }

    @Test
    fun readsApprovalsAndQuestions() {
        val ask = assertIs<MessagePart.Ask>(part("$approval}"))
        assertTrue(ask.approval)
        assertTrue(ask.detailIsCode)
        assertEquals(listOf("allow", "always", "deny"), ask.actions.map { it.id })
        assertFalse(ask.answered)

        val choice = assertIs<MessagePart.Ask>(part("""$question,"detail":"2 adults","status":"answered","answer":"b"}"""))
        assertFalse(choice.approval)
        assertFalse(choice.detailIsCode)
        assertEquals("b", choice.answer)
        assertEquals("How much is 1.5?", assertIs<MessagePart.Ask>(part("""{"kind":"ask","text":"How much is 1\\.5?"}""")).text)
    }

    @Test
    fun cardsItDoesNotKnowStayPlainLines() {
        // A permission with an action this app does not know must not look like a harmless question.
        assertEquals(MessagePart.Notice("Allow?"), part("""{"kind":"ask","text":"Allow?","approvalEffectId":"e","actions":[{"id":"allow","label":""},{"id":"burn","label":""}]}"""))
        assertEquals(MessagePart.Notice("Changed"), part("""{"kind":"ask","text":"Changed","settingsUpdate":{"botId":"b"}}"""))
    }

    @Test
    fun aDraftIsApprovedByTheDraftItself() {
        val ask = assertIs<MessagePart.Ask>(
            part("""$approval,"outgoingDraft":{"source":"Gmail","values":{"kind":"email","to":"t@example.com","subject":"Hi","body":"B"},"keys":{"to":"to","body":"body"}}}"""),
        )
        val draft = ask.draft!!
        assertEquals("""{"outgoingDraft":{"kind":"email","to":"t@example.com","subject":"Hi","body":"B"}}""", draft.answer(draft.written))
        assertTrue(draft.takes(draft.written))
        assertFalse(draft.takes(draft.written.copy(to = "t@example")))
        assertFalse(draft.takes(draft.written.copy(subject = " ", body = "")))
    }

    @Test
    fun aDraftsAnswerRepeatsWhatTheCardShowsAndWhatIsTicked() {
        val fixed = """[{"key":"to","role":"to","values":["a@example.com","b@example.com"]},{"key":"thread_id","role":"original","values":["id1"]}]"""
        val email = assertIs<MessagePart.Ask>(
            part("""$approval,"outgoingDraft":{"source":"Gmail","values":{"kind":"email","to":"a@example.com","subject":"Hi","body":"B"},"keys":{"body":"body"},"fixed":$fixed,"allowable":["a@example.com","b@example.com"]}}"""),
        ).draft!!
        // The message it answers has only an id, which says nothing to a person.
        assertEquals(listOf(DraftField(DraftField.Role.TO, "a@example.com, b@example.com")), email.fixed)
        assertEquals(
            """{"outgoingDraft":{"kind":"email","to":"a@example.com","subject":"Hi","body":"New"},"fixed":$fixed,"alwaysAllow":["b@example.com"]}""",
            email.answer(email.written.copy(body = "New"), setOf("b@example.com")),
        )

        val post = assertIs<MessagePart.Ask>(
            part("""$approval,"outgoingDraft":{"source":"Slack","values":{"kind":"post","replyTo":"p1","body":"B"},"keys":{"body":"body"},"allowDestination":{"service":"slack","id":"C1","label":"#trips","wholeChannel":true}}}"""),
        ).draft!!
        assertEquals("""{"outgoingDraft":{"kind":"post","replyTo":"p1","body":"B"},"alwaysAllowDestination":true}""", post.answer(post.written, setOf("#trips")))
        assertFalse(post.takes(post.written.copy(body = " ")))
    }

    @Test
    fun aChatAsksWhileAReplyWaitsForThisPersonAlsoWithoutItsCard() = runTest {
        for ((run, asks) in listOf(runs("waiting_input") to true, runs("running") to false, runs("waiting_input", user = "u2") to false)) {
            val (server, store) = waiting("$approval}")
            for (cards in listOf(listOf(card("m1", "$approval}")), emptyList())) {
                server.json("/api/app/thread", thread(cards, extra = run))
                store.load()
                assertEquals(asks, store.state.value.asksPerson, "$run with ${cards.size} cards")
            }
        }
    }

    @Test
    fun onlyCardsThatWaitForThePersonNeedThem() = runTest {
        val (mine, store) = waiting("$question}")
        assertEquals(emptyList(), store.state.value.needingYou)
        store.load()
        assertEquals(listOf("m1"), store.state.value.needingYou.map { it.id })
        mine.json("/api/app/thread", thread(listOf(card("m1", """$question,"status":"answered","answer":"a"}""")), extra = runs("running")))
        store.load()
        assertEquals(emptyList(), store.state.value.needingYou, "answered on another device")

        val (_, theirs) = waiting("$question}", user = "someone")
        theirs.load()
        assertEquals(emptyList(), theirs.state.value.needingYou, "it waits for someone else")
        val (_, going) = waiting("$form\"pending\"}", status = "running")
        going.load()
        assertEquals(1, going.state.value.needingYou.size, "a form waits while the reply goes on")
        val (_, over) = waiting("$question}", status = "running")
        over.load()
        assertEquals(emptyList(), over.state.value.needingYou)
    }

    @Test
    fun answeringSendsTheIdsAndShowsTheNextRead() = runTest {
        val (server, store) = waiting("$approval}")
        store.load()
        assertEquals(CardAccess.OPEN, store.card())
        assertFalse(store.state.value.working) // the composer can send while a card waits
        assertTrue(store.state.value.needingYou.isNotEmpty())

        server.json("/api/app/thread", thread(listOf(card("m1", """$approval,"status":"answered","answer":"allow"}""")), extra = runs("queued")))
        store.answer("m1", "allow")

        assertEquals("""{"botId":"b1","runId":"r1","messageId":"m1","answer":"allow"}""", server.bodies.first { "answer" in it })
        assertTrue(assertIs<MessagePart.Ask>(store.state.value.messages.single().parts.single()).answered)
        assertTrue(store.state.value.working)

        store.answer("m1", "deny") // a second press sends nothing
        assertEquals(1, server.paths("/api/app/thread/answer").size)
    }

    @Test
    fun dismissingSendsAnEmptyAnswer() = runTest {
        val (server, store) = waiting("$question}")
        store.load()
        store.dismiss("m1")
        assertEquals("""{"botId":"b1","runId":"r1","messageId":"m1","answer":"","dismiss":true}""", server.bodies.first { "answer" in it })
    }

    @Test
    fun aToolFormIsAnsweredWhileTheReplyGoesOn() = runTest {
        val (server, store) = waiting("""$form"pending"}""", status = "running")
        store.load()
        assertEquals(CardAccess.OPEN, store.card())
        assertTrue(store.state.value.writing.isEmpty()) // it stands still until the form is answered
        store.answerToolQuestion("m1", Json.parseToJsonElement("""{"title":"Dinner","guests":4,"call":true}""").jsonObject)
        assertEquals("""{"botId":"b1","messageId":"m1","action":"accept","values":{"title":"Dinner","guests":4,"call":true}}""", server.bodies.first { "accept" in it })
        assertEquals(1, store.state.value.writing.size)
    }

    @Test
    fun decliningAToolFormSendsNoValues() = runTest {
        val (server, store) = waiting("""$form"pending"}""", status = "running")
        store.load()
        store.answerToolQuestion("m1", null)
        assertEquals("""{"botId":"b1","messageId":"m1","action":"decline"}""", server.bodies.first { "decline" in it })
    }

    @Test
    fun aFailedAnswerCanBeSentAgain() = runTest {
        val (server, store) = waiting("$question}")
        store.load()
        server.routes["/api/app/thread/answer"] = { throw IOException("offline") }
        store.answer("m1", "a")
        assertEquals(CardSend("a", CardError.Offline), store.state.value.answers["m1"])

        server.json("/api/app/thread/answer", """{"code":"BAD_REQUEST","status":400,"message":"Too long"}""", HttpStatusCode.BadRequest)
        store.answer("m1", "a")
        assertEquals(CardError.Refused("Too long"), store.state.value.answers["m1"]?.error)

        server.json("/api/app/thread/answer", """{"ok":true}""")
        store.answer("m1", "b")
        assertEquals(CardSend("b"), store.state.value.answers["m1"])
    }

    @Test
    fun anAnswerTakenElsewhereLoadsTheChatAgain() = runTest {
        val (server, store) = waiting("$question}")
        store.load()
        server.routes["/api/app/thread/answer"] = {
            server.json("/api/app/thread", thread(listOf(card("m1", """$question,"status":"answered","answer":"b"}"""))))
            respond("""{"code":"CONFLICT","status":409,"message":"gone"}""", HttpStatusCode.Conflict, JSON)
        }
        store.answer("m1", "a")
        assertEquals(CardError.Closed, store.state.value.answers["m1"]?.error)
        assertEquals("b", assertIs<MessagePart.Ask>(store.state.value.messages.single().parts.single()).answer)
    }

    private val command =
        """{"kind":"ask","text":"Allow this command?","detail":"pnpm test","detailFormat":"code","approvalEffectId":"e1",""" +
            """"actions":[{"id":"allow","label":"Allow"},{"id":"deny","label":"Deny"}]"""
    private val draft = """"ruleDraft":{"toolName":"bash","command":"pnpm test","cwd":"/work/app","deviceId":"d1"}"""

    @Test
    fun aPermissionTakesARuleUnderTheWebsConditions() {
        fun ruleDraft(json: String) = assertIs<MessagePart.Ask>(part(json)).ruleDraft
        val read = ruleDraft("""$command,"standingAllowed":true,$draft}""")!!
        assertEquals("""{"toolName":"bash","command":"pnpm test","cwd":"/work/app","deviceId":"d1"}""", read.action.toString())
        assertEquals("d1" to true, read.deviceId to read.isCommand)
        assertFalse(ruleDraft("""$command,"standingAllowed":true,"ruleDraft":{"toolName":"gmail_send"}}""")!!.isCommand)
        // What cannot be judged alone, but always asks anyway, is the server's to refuse.
        assertTrue(ruleDraft("""$command,"standingAllowed":true,$draft,"rulesCannotApprove":true}""") != null)
        assertTrue(ruleDraft("""$command,"standingAllowed":true,$draft,"rulesCannotApprove":true,"rulesCannotCover":true,"alwaysAsks":true}""") != null)

        assertNull(ruleDraft("""$command,$draft}"""), "a server that does not say so")
        assertNull(ruleDraft("""$command,"standingAllowed":false,$draft}"""))
        assertNull(ruleDraft("""$command,"standingAllowed":true}"""), "the rule is there already")
        assertNull(ruleDraft("""$command,"standingAllowed":true,"existingRule":"Always allow pnpm test"}"""))
        assertNull(ruleDraft("""$command,"standingAllowed":true,$draft,"rulesCannotApprove":true,"rulesCannotCover":true}"""))
        assertNull(ruleDraft("""$command,"standingAllowed":true,$draft,"unapprovedRoutine":{"approval":"new","routines":[{"id":"r1","name":"Digest"}]}}"""))
        assertNull(ruleDraft("""$approval,"standingAllowed":true,$draft}"""), "an older card with Always of its own")
        assertNull(ruleDraft("""$question,"standingAllowed":true,$draft}"""), "a question is not an approval")
    }

    @Test
    fun aRuleSavedFromACardAllowsItAndIsRememberedHere() = runTest {
        for ((already, saved) in listOf(false to SavedRule.NEW, true to SavedRule.ALREADY)) {
            val (server, store) = waiting("$command}")
            store.load()
            val runs = mutableListOf<String>()
            val gate = CompletableDeferred<Unit>()
            val saving = async {
                store.allowWithRule("m1") { run ->
                    runs += run
                    gate.await()
                    server.json("/api/app/thread", thread(listOf(card("m1", """$command,"status":"answered","answer":"allow"}"""))))
                    Nadi2Result.Success(already)
                }
            }
            runCurrent()
            assertEquals(CardSend("allow"), store.state.value.answers["m1"], "the card is busy")
            // Neither a second press nor another button does anything meanwhile.
            assertFalse(store.allowWithRule("m1") { error("saved twice") })
            store.answer("m1", "deny")
            assertTrue(server.bodies.none { "deny" in it })
            gate.complete(Unit)
            assertTrue(saving.await())
            assertEquals(listOf("r1"), runs)
            assertEquals(mapOf("m1" to saved), store.state.value.savedRules)
            assertTrue(assertIs<MessagePart.Ask>(store.state.value.messages.single().parts.single()).answered)
        }
    }

    @Test
    fun aRuleThatIsNotSavedLeavesTheCardOpen() = runTest {
        val (_, store) = waiting("$command}")
        store.load()
        assertFalse(store.allowWithRule("m1") { Nadi2Result.Failure(Nadi2Error.Http(400, "This always asks.", "BAD_REQUEST")) })
        assertEquals(CardSend("allow", CardError.Refused("This always asks.")), store.state.value.answers["m1"])
        assertEquals(CardAccess.OPEN, store.card())
        assertTrue(store.state.value.savedRules.isEmpty())
        store.forgetFailedAnswer("m1")
        assertTrue(store.state.value.answers.isEmpty())
    }

    @Test
    fun onlyTheRunsOwnPersonCanAnswer() = runTest {
        val (_, store) = waiting("$question}", user = "u2")
        store.load()
        assertEquals(CardAccess.SOMEONE_ELSE, store.card())
    }

    @Test
    fun liveEventsOpenAndCloseACard() = runTest {
        val server = FakeThreadServer(this)
        val store = ThreadStore(server.api, target, backgroundScope)
        store.apply(decode(event(11, "run.started", "{}")))
        store.apply(decode(event(12, "thread.message.created", """{"messageId":"m1","role":"bot","blocks":[$question}]}""")))
        assertEquals(CardAccess.BUSY, store.card())
        store.apply(decode(event(13, "run.waiting_input", """{"userId":"u1"}""")))
        assertEquals(CardAccess.OPEN, store.card())
        assertFalse(store.state.value.working)
        store.apply(decode(event(14, "run.started", "{}")))
        assertEquals(CardAccess.BUSY, store.card())
        assertTrue(store.state.value.working)
        store.apply(decode(event(15, "run.cancelled", "{}")))
        assertEquals(CardAccess.CLOSED, store.card())
        runCurrent()
    }

    @Test
    fun aTypedAnswerSetsTheWaitingReplyGoing() = runTest {
        val (server, store) = waiting("""{"kind":"ask","text":"What is her name?"}""")
        store.load()
        server.json("/api/app/thread/send", """{"taskId":"k","runId":"r1","seq":2}""")
        assertTrue(store.send("Mira"))
        runCurrent()
        assertTrue(store.state.value.working)
        assertEquals(1, store.state.value.runs.size)
    }

    private val fields = listOf(
        ToolField.Text("title", "Title", null, true, null, 80, "Dinner"),
        ToolField.Text("start", "Start", null, true, "date-time", 2000, "2026-12-13T11:30:00Z"),
        ToolField.Number("guests", "Guests", null, false, integer = true, default = null),
        ToolField.Choice("remind", "Reminder", null, true, listOf("30" to "30 minutes", "60" to "1 hour"), null),
        ToolField.YesNo("call", "Video call", null, true, null),
        ToolField.YesNo("private", "Private", null, false, null),
    )

    @Test
    fun aFormStartsOnItsDefaultsAndSendsThemBack() {
        val drafts = fields.associate { it.name to it.initialDraft(kl) }
        assertEquals(FieldDraft("2026-12-13", "19:30"), drafts["start"])
        val result = toolFormValues(fields, drafts, kl)
        assertEquals(emptyMap(), result.problems)
        assertEquals("""{"title":"Dinner","start":"2026-12-13T11:30:00Z","remind":"30","call":false}""", result.values.toString())
    }

    @Test
    fun aFormSaysWhatIsMissingOrWrong() {
        val drafts = mapOf("title" to FieldDraft(" "), "start" to FieldDraft("2026-12-13", "25:00"), "guests" to FieldDraft("four"), "remind" to FieldDraft("30"), "call" to FieldDraft(on = true))
        assertEquals(
            mapOf("title" to FieldProblem.REQUIRED, "start" to FieldProblem.NOT_A_TIME, "guests" to FieldProblem.NOT_A_NUMBER),
            toolFormValues(fields, drafts, kl).problems,
        )
        val number = listOf(ToolField.Number("n", "N", null, true, false, null))
        assertEquals(1.5, toolFormValues(number, mapOf("n" to FieldDraft("1,5")), kl).values["n"]!!.jsonPrimitive.content.toDouble())
        assertEquals(JsonPrimitive(4L), toolFormValues(number, mapOf("n" to FieldDraft("4")), kl).values["n"])
        assertNull(parseTime("7pm"))
        assertEquals("09:05", parseTime("905").toString())
    }

    @Test
    fun readsAToolForm() {
        val card = assertIs<MessagePart.ToolQuestion>(part("""$form"declined"}"""))
        assertEquals("Google Calendar", card.source)
        assertEquals(ToolQuestionStatus.DECLINED, card.status)
        assertEquals(listOf<ToolField>(ToolField.Text("title", "Title", null, true, null, 80, null)), card.fields)
    }

    @Test
    fun aPermissionKeepsWhyItAsksAndWhatNoRuleCovers() {
        val ask = assertIs<MessagePart.Ask>(
            part(
                approval + ""","commandPurpose":" Lists the files ","alwaysAsks":true,"rulesCannotApprove":true,"uncovered":["curl x","rm y"],"anySite":true,"detailMarkdown":true,
                "outsideContent":{"reason":"The page \u2014 as read \n asked for it"},
                "unapprovedRoutine":{"approval":"outside","routines":[{"id":"r1","name":"Digest"}]}}""",
            ),
        )
        assertEquals("Lists the files", ask.commandPurpose)
        assertEquals(RuleLimit.ALWAYS, ask.ruleLimit)
        assertEquals(listOf("curl x", "rm y"), ask.uncovered)
        assertTrue(ask.anySite)
        assertFalse(ask.detailIsMarkdown, "what a permission covers is shown as it is")
        assertEquals("The page - as read asked for it", ask.outsideReason)
        assertEquals(UnapprovedRoutine(afterOutsideContent = true, listOf("r1" to "Digest")), ask.unapprovedRoutine)
    }

    @Test
    fun anEmailToSomeoneNewSaysWhoGetsItAndWhatItSays() {
        val email = assertIs<MessagePart.Ask>(
            part(approval + ""","detail":"Your order\n\nHi Jo,\n\nIt is ready.","detailFormat":"text","emailEnvelope":{"to":["jo@example.org","mei@example.com"],"cc":["ops@example.com"]},"emailRecipients":["jo@example.org"]}"""),
        ).email!!
        assertEquals(listOf("jo@example.org", "mei@example.com") to listOf("ops@example.com"), email.to to email.cc)
        assertEquals(setOf("jo@example.org"), email.new)
        assertEquals("Your order" to "Hi Jo,\n\nIt is ready.", email.subject to email.body)
        assertNull(assertIs<MessagePart.Ask>(part("$approval}")).email)
        assertNull(assertIs<MessagePart.Ask>(part("""{"kind":"ask","text":"Which one?","emailEnvelope":{"to":["jo@example.org"],"cc":[]}}""")).email, "a question is not an approval")
    }

    @Test
    fun aPurchaseShowsWhatThePageSaysAndNoLinePosesAsItsTotal() {
        val receipt = assertIs<MessagePart.Ask>(
            part(
                approval + ""","receipt":{"button":"Pay now","amount":"RM 90","amountSource":"button","total":"RM 120","more":{"count":3,"atLeast":true},
                "items":[{"name":"Lamp","amount":"RM 40"},{"name":"Total due","amount":"RM 1"},{"name":"Totally flat rug","amount":"RM 50"}]}}""",
            ),
        ).receipt!!
        assertEquals(listOf("Lamp", "Totally flat rug"), receipt.items.withoutOwnRows(listOf("Total", "On the button")).map { it.name })
        assertEquals(listOf("Pay now", "RM 90", "RM 120", true, 3, true, null), listOf(receipt.button, receipt.amount, receipt.total, receipt.amountOnButton, receipt.more, receipt.moreAtLeast, receipt.quote))
    }

    @Test
    fun aPaidJobShowsItsQuoteOrThatThereIsNone() {
        fun quote(credits: String) = assertIs<MessagePart.Ask>(
            part(approval + ""","receipt":{"amountSource":"quote","quotedBy":"Video Lab"$credits,"items":[{"name":"model","key":"model","amount":"Fast","cheapest":true}]}}"""),
        ).receipt!!
        assertEquals(JobQuote("Video Lab", 12.0), quote(""","credits":12""").quote)
        assertEquals(JobQuote("Video Lab", null), quote("").quote)
        assertEquals(listOf(ReceiptItem("model", "Fast", "model", cheapest = true)), quote("").items)
    }

    @Test
    fun theCodeOfAnEarlierQuoteIsNotForThePerson() {
        val code = "quote:hf_9f8e7d6c-5b4a.3210:video"
        val ask = assertIs<MessagePart.Ask>(
            part(
                """{"kind":"ask","text":"Make a video?","approvalEffectId":"e","actions":[{"id":"allow","label":"Allow once"},{"id":"deny","label":"Deny"}],""" +
                    """"detail":"From an earlier quote: $code\nCost: 12.5 credits","detailFormat":"text",""" +
                    """"receipt":{"amountSource":"quote","quotedBy":"Video Lab","credits":12.5,"items":[{"name":"From an earlier quote","key":"earlierQuote","amount":"$code"}]}}""",
            ),
        )
        assertEquals(JobQuote("Video Lab", 12.5, earlier = true), ask.receipt!!.quote)
        assertEquals(emptyList(), ask.receipt!!.items)
        assertEquals("From an earlier quote\nCost: 12.5 credits", ask.detail)
        assertFalse(code in ask.toString())
    }

    @Test
    fun aPermissionsTitleIsPlainWords() {
        fun title(text: String) = assertIs<MessagePart.Ask>(
            part("""{"kind":"ask","text":${JsonPrimitive(text)},"approvalEffectId":"e","actions":[{"id":"allow","label":"Allow once"},{"id":"deny","label":"Deny"}]}"""),
        ).text
        assertEquals("Make a video with Higgsfield?", title("Make a video with **Higgsfield**?"))
        assertEquals("Retry the image with Higgsfield?", title("Retry the image with Higgsfield?"))
        assertEquals("Let Aina use Studio Mac?", title("Let **Aina** use **Studio Mac**?"))
        // What is escaped is part of the name, also at its ends.
        assertEquals("Make a video with Star*Lab_2 [beta]?", title("""Make a video with **Star\*Lab\_2 \[beta\]**?"""))
        assertEquals("Make a video with **Lab**?", title("""Make a video with **\*\*Lab\*\***?"""))
        assertEquals("""Make a video with C:\Lab\?""", title("""Make a video with **C:\\Lab\\**?"""))
        // Stars that are not around a name are the text's own.
        assertEquals("Use Foo*app for 2 ** 3 ** 4?", title("Use Foo*app for 2 ** 3 ** 4?"))
        assertEquals("Read **/a.kt and **/b.kt?", title("Read **/a.kt and **/b.kt?"))
    }

    @Test
    fun newInstructionsCanBeChangedBeforeTheyApply() {
        val ask = assertIs<MessagePart.Ask>(part(approval + ""","instructionUpdate":{"botId":"b1","before":"Old","after":"New","reason":""}}"""))
        assertTrue(ask.instructionUpdate)
        assertEquals("New", ask.newInstructions)
    }

    @Test
    fun onlyTheFirstOpenAskOfAMessageTakesAnAnswer() = runTest {
        val secret = """{"kind":"ask","text":"The key?","input":"secret","purpose":"password","status":"pending"}"""
        val (server, store) = waiting("$question},$question},$secret")
        store.load()
        fun access() = store.state.value.messages.single().let { m -> m.parts.map { store.state.value.cardAccess(m, it) } }
        assertEquals(listOf(CardAccess.OPEN, CardAccess.HELD, CardAccess.HELD), access())
        assertEquals(listOf(true, false, false), store.state.value.messages.single().parts.map { it.waitsForPerson })
        assertEquals(1, store.state.value.needingYou.size)

        server.json("/api/app/thread", thread(listOf(card("m1", """$question,"status":"answered","answer":"a"},$question},$secret""")), extra = runs("waiting_input")))
        store.load()
        assertEquals(listOf(CardAccess.OPEN, CardAccess.HELD), access().drop(1), "its turn comes once the first is answered")

        // This version cannot draw the first one, and the answer would still go to it.
        val unknown = """{"kind":"ask","text":"Pay RM 40?","approvalEffectId":"e","actions":[{"id":"pay_now","label":"Pay"}],"status":"pending"}"""
        server.json("/api/app/thread", thread(listOf(card("m1", "$unknown,$question}")), extra = runs("waiting_input")))
        store.load()
        assertIs<MessagePart.Notice>(store.state.value.messages.single().parts.first())
        assertEquals(CardAccess.HELD, access().last())
        assertEquals(emptyList(), store.state.value.needingYou, "no card here can be answered")
    }
}
