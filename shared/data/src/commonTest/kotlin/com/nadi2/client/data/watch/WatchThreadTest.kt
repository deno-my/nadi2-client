package com.nadi2.client.data.watch

import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.api.app.ThreadsGetResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject

class WatchThreadTest {
    private val allowDeny = """"actions":[{"id":"allow","label":"Allow"},{"id":"always","label":"Always allow"},{"id":"deny","label":"Deny"}]"""

    private fun prompt(fields: String) = watchPrompt(Nadi2Json.parseToJsonElement("""{"kind":"ask",$fields}""") as JsonObject)

    private fun approval(more: String = "", title: String = "Add this event?", detail: String = "Dinner with Aina") =
        prompt(""""text":"$title","detail":"$detail","approvalEffectId":"e1",$allowDeny$more""")

    @Test
    fun aQuestionAndAPlainPermissionShowOnTheWatch() {
        assertEquals(WatchPrompt(WatchPromptKind.QUESTION, "What time?", options = emptyList()), prompt(""""text":"What time?""""))
        assertEquals(
            WatchPrompt(WatchPromptKind.QUESTION, "Which hotel?", options = listOf(WatchOption("a", "Sea view"), WatchOption("b", "The cheapest"))),
            prompt(""""text":"Which hotel?","actions":[{"id":"a","label":"Sea view"},{"id":"b","label":"The cheapest"}]"""),
        )
        assertEquals(listOf("a"), prompt(""""text":"Hi, what first?","actions":[{"id":"a","label":"Plan"},{"id":"agent-import","label":"Move"}]""").options.map { it.id })
        // Never "Always allow": that is a decision for the larger screen.
        assertEquals(
            WatchPrompt(WatchPromptKind.APPROVAL, "Send to #ops?", "Hi", listOf(WatchOption("allow", "Allow"), WatchOption("deny", "Deny")), "e1"),
            approval(""","standingAllowed":true,"ruleDraft":{"toolName":"x"},"status":"pending"""", title = "Send to \\\\#ops?".replace("\\\\#", "#"), detail = "Hi"),
        )
        assertEquals("Use *this*?", approval(title = """Use \\*this\\*?""").title)
    }

    /** What the Watch cannot show in full, or must never take, is answered on the iPhone, and nothing of it is sent. */
    @Test
    fun everyOtherRequestGoesToTheIPhone() {
        val cards = mapOf(
            "secret" to prompt(""""text":"Your API key?","input":"secret""""),
            "login" to prompt(""""text":"Sign in","input":"secret","credential":{"auth":{"type":"login"}},"loginFields":["Email","Password"]"""),
            "login without its kind" to prompt(""""text":"Sign in","credential":{"auth":{"type":"login"}}"""),
            "one-time code" to prompt(""""text":"The code?","oneTimeCode":{"origin":"https://a.test"}"""),
            "an input this app does not know" to prompt(""""text":"Look here","input":"face""""),
            "payment" to approval(""","receipt":{"total":"RM 20"}"""),
            "command" to approval(""","detailFormat":"code""""),
            "command with a purpose" to approval(""","commandPurpose":"Cleans up""""),
            "command among other values" to approval(title = "Allow Shell?", detail = "Cleans up\\nCommand: rm -rf x"),
            "a rule for a command" to approval(""","ruleDraft":{"toolName":"shell","command":"ls"}"""),
            "a file of the person's own computer" to approval(""","detailFormat":"text","ruleDraft":{"toolName":"copy","deviceId":"d1","path":"/Users/a/x"}"""),
            "a copy without the draft of a rule" to approval(""","detailFormat":"text","standingAllowed":false""", title = "Copy “x” from “Mac”?", detail = "/Users/a/x"),
            "a saved login" to approval(""","detailFormat":"text"""", title = "Sign in to a.test with Work?", detail = "This types the login's authenticator code."),
            "a private file" to approval(""","existingRule":"sensitive_file""""),
            "a lasting rule" to prompt(""""text":"Always allow this?","detail":"Now: asks","approvalEffectId":"e1","actions":[{"id":"allow","label":"Apply now"},{"id":"deny","label":"Deny"}]"""),
            "a whole Space" to prompt(""""text":"Use Notes?","detail":"x","approvalEffectId":"e1","actions":[{"id":"allow","label":"Allow in this space"},{"id":"deny","label":"Deny"}]"""),
            "a new Space" to prompt(""""text":"New?","detail":"x","approvalEffectId":"e1","actions":[{"id":"allow","label":"Allow","outcome":"created"},{"id":"deny","label":"Deny"}]"""),
            "several answers to tick" to prompt(""""text":"Which?","multiple":true,"actions":[{"id":"a","label":"1"},{"id":"b","label":"2"}]"""),
            "a question with what a later server adds" to prompt(""""text":"Which?","riskNote":"Careful""""),
            "a permission whose name is no word" to prompt(""""text":"Go?","detail":"x","approvalEffectId":{},$allowDeny"""),
            "a detail that is no word" to prompt(""""text":"Go?","detail":["x"]"""),
            "shortened title" to approval(title = "Add this ev…"),
            "shortened detail" to approval(detail = "Dinner with…"),
            "no detail" to approval(detail = " "),
            "instructions" to approval(""","instructionUpdate":{"before":"a","after":"b"}"""),
            "settings" to prompt(""""text":"Changed","settingsUpdate":{}"""),
            "routine" to approval(""","routineUpdate":{"changes":[]}"""),
            "email" to approval(""","emailRecipients":[{"address":"a@example.test"}]"""),
            "message draft" to approval(""","outgoingDraft":{"text":"Hi"}"""),
            "after what was read outside" to approval(""","outsideContent":{"reason":"x"}"""),
            "another bot's computer" to approval(""","botComputerAsk":{"fromBotName":"A"}"""),
            "what a later server adds" to approval(""","riskNote":"Careful""""),
            "a permission without Deny" to prompt(""""text":"Go?","detail":"x","approvalEffectId":"e1","actions":[{"id":"allow","label":"Allow"}]"""),
            "a permission with another choice" to prompt(""""text":"Go?","detail":"x","approvalEffectId":"e1","actions":[{"id":"allow","label":"Allow"},{"id":"deny","label":"Deny"},{"id":"import","label":"Import"}]"""),
            "two options of one id" to prompt(""""text":"Which?","actions":[{"id":"a","label":"1"},{"id":"a","label":"2"}]"""),
            "13 options" to prompt(""""text":"Which?","actions":[${(1..13).joinToString(",") { """{"id":"$it","label":"$it"}""" }}]"""),
            "options this app cannot read" to prompt(""""text":"Which?","actions":[{"id":"a"}]"""),
            "too long" to approval(detail = "x".repeat(9_000)),
            "empty" to prompt(""""text":"""""),
        )
        assertEquals(emptyList(), cards.filterValues { it != PHONE_PROMPT }.keys.toList())
        assertTrue(listOf("allow", "deny", "always", "").none(PHONE_PROMPT::takes))
    }

    @Test
    fun onlyAnAnswerTheRequestOffersIsTaken() {
        assertEquals(listOf(true, true, false, false), listOf("allow", "deny", "always", "Allow").map(approval()::takes))
        val hotels = prompt(""""text":"Which hotel?","actions":[{"id":"a","label":"Sea view"}]""")
        assertEquals(listOf(true, false), listOf("a", "Sea view").map(hotels::takes))
        assertTrue(prompt(""""text":"What time?"""").takes("About two"))
    }

    private fun message(id: String, role: String, blocks: String, more: String = "") =
        """{"id":"$id","threadId":"t1","seq":${id.drop(1)},"role":"$role","blocks":[$blocks],"createdAt":"2027-01-01T02:00:00.000Z"$more}"""

    private fun text(words: String) = """{"kind":"text","text":"$words"}"""

    private fun run(id: String, status: String, user: String = "me", trigger: String = "user") =
        """{"id":"$id","userId":"$user","botId":"b1","threadId":"t1","taskId":"t","status":"$status","trigger":"$trigger","createdAt":"2027-01-01T02:00:00.000Z"}"""

    private fun thread(messages: List<String>, runs: String = "", more: String = ""): ThreadsGetResponse = Nadi2Json.decodeFromString(
        ThreadsGetResponse.serializer(), """{"threadId":"t1","cursor":9,"messages":[${messages.joinToString(",")}],"activeRuns":[$runs]$more}""",
    )

    @Test
    fun aRequestIsOnlyForThePersonWhoseRunWaits() {
        val asks = listOf(message("m1", "bot", """{"kind":"ask","text":"What time?"}""", ""","runId":"r1","botId":"b1""""))
        assertEquals("What time?", thread(asks, run("r1", "waiting_input")).watchMessages("me").single().prompt?.title)
        for (runs in listOf(run("r1", "waiting_input", user = "aina"), run("r1", "running"), run("r2", "waiting_input"), "")) {
            assertEquals(emptyList(), thread(asks, runs).watchMessages("me"), runs)
        }
    }

    @Test
    fun aRunThatNamesNobodyIsThePersonsOwnAsOnTheIPhone() {
        val ask = message("m1", "bot", """{"kind":"ask","text":"Which hotel?","status":"pending"}""", ""","runId":"r1"""")
        val nobody = run("r1", "waiting_input").replace(""""userId":"me",""", "")
        assertEquals(WatchPromptKind.QUESTION, thread(listOf(ask), nobody).watchMessages("me").single().prompt?.kind)
    }

    @Test
    fun aQuestionAboutAPictureGoesToTheIPhone() {
        val ask = """{"kind":"ask","text":"Shall I post this?"}"""
        val ofRun = ""","runId":"r1""""
        fun asked(vararg before: String) = thread(listOf(*before, message("m5", "bot", ask, ofRun)), run("r1", "waiting_input")).watchMessages("me").last().prompt
        for (kind in listOf("image", "file", "page")) assertEquals(PHONE_PROMPT, asked(message("m4", "bot", """{"kind":"$kind"}""", ofRun)), kind)
        assertEquals(PHONE_PROMPT, thread(listOf(message("m5", "bot", """{"kind":"image"},$ask""", ofRun)), run("r1", "waiting_input")).watchMessages("me").single().prompt)
        assertEquals(WatchPromptKind.QUESTION, asked(message("m3", "bot", """{"kind":"image"}""", ofRun), message("m4", "user", text("Nice")))?.kind, "one from before the person spoke")
        assertEquals(WatchPromptKind.QUESTION, asked(message("m4", "bot", text("Done"), ofRun))?.kind)
        assertEquals(PHONE_PROMPT, asked(message("m3", "bot", """{"kind":"image"}""", ofRun), message("m4", "bot", text("Hi"), ""","runId":"r2"""")), "another bot of the group spoke in between")
        val event = message("m5", "bot", """{"kind":"ask","text":"Add this event?","detail":"Dinner","approvalEffectId":"e1",$allowDeny}""", ofRun)
        val permission = thread(listOf(message("m4", "bot", """{"kind":"file"}""", ofRun), event), run("r1", "waiting_input")).watchMessages("me").last().prompt
        assertEquals(WatchPromptKind.APPROVAL, permission?.kind, "a permission says everything itself")
    }

    @Test
    fun cardsWithTheirOwnScreenGoToTheIPhone() {
        for (card in listOf("""{"kind":"mcp_approval"}""", """{"kind":"mcp_approval","status":"pending"}""", """{"kind":"tool_question","status":"pending"}""")) {
            val waits = thread(listOf(message("m1", "bot", card, ""","runId":"r1"""")), run("r1", "waiting_input"))
            assertEquals(PHONE_PROMPT, waits.watchMessages("me").single().prompt, card)
        }
        assertEquals(emptyList(), thread(listOf(message("m1", "bot", """{"kind":"mcp_approval","status":"allowed"}""", ""","runId":"r1"""")), run("r1", "running")).watchMessages("me"))
    }

    @Test
    fun theChatIsInPlainWordsWithWhoSaidThem() {
        val shown = thread(
            listOf(
                message("m1", "user", text("Hi"), ""","author":{"id":"me","name":"Me"}"""),
                message("m2", "user", text("Hello"), ""","author":{"id":"aina","name":"Aina"}"""),
                message("m3", "bot", text("One") + "," + text("Two"), ""","botId":"b1""""),
                message("m4", "bot", """{"kind":"ask","text":"What time?","status":"answered","answer":"Two"},{"kind":"ask","text":"Key?","input":"secret","status":"answered"}""", ""","botId":"b1""""),
                message("m5", "bot", """{"kind":"image","artifactId":"a"}"""),
                message("m6", "user", text("Start"), ""","runId":"r5"""").replace(text("Start"), """{"kind":"delivery"},${text("Start")}"""),
            ),
            more = ""","groupId":"g1","members":[{"botId":"b1","name":"Writer","color":"#8A694A"}]""",
        ).watchMessages("me")
        assertEquals(listOf("m1", "m2", "m3", "m4"), shown.map { it.id })
        assertEquals(listOf(true, false, false, false), shown.map { it.fromUser })
        assertEquals(listOf(null, "Aina", null, null), shown.map { it.author })
        assertEquals(listOf(null, null, "Writer", "Writer"), shown.map { it.bot })
        assertEquals(listOf("One\n\nTwo", "What time?"), shown.drop(2).map { it.text })
        assertNull(thread(listOf(message("m3", "bot", text("One"), ""","botId":"b1""""))).watchMessages("me").single().bot, "a bot's own chat names nobody")
    }

    @Test
    fun anAnswerGivenOnTheCardShowsUnderItsQuestion() {
        fun answered(more: String) = thread(listOf(message("m1", "bot", """{"kind":"ask","text":"Which hotel?","status":"answered","answer":"a","actions":[{"id":"a","label":"Sea view"}]$more}"""))).watchMessages("me")
        assertEquals(listOf("Which hotel?" to false, "Sea view" to true), answered("").map { it.text to it.fromUser })
        for (more in listOf(""","answerMessageId":"m2"""", ""","dismissed":true""", ""","approvalEffectId":"e1"""")) assertEquals(1, answered(more).size, more)
    }

    @Test
    fun aLongChatIsCutToWhatAMessageCarries() {
        val waiting = message("m1", "bot", """{"kind":"ask","text":"What time?"}""", ""","runId":"r1"""")
        val long = (2..40).map { message("m$it", "bot", text("é".repeat(3_000))) }
        val shown = thread(listOf(waiting) + long, run("r1", "waiting_input")).watchMessages("me")
        assertEquals("m1", shown.first().id, "a request that waits stays, however old")
        assertEquals("m40", shown.last().id)
        assertEquals(17, shown.size)
        assertEquals(1_000, shown.last().text.length)
        assertTrue(shown.last().text.endsWith("…"))
        assertTrue(shown.sumOf { bytesOf(WatchMessage.serializer(), it) } <= 40_000)
        assertEquals("ab…", "ab😀cd".cut(4))
    }

    @Test
    fun theBotWorksWhileARunDoes() {
        assertEquals(listOf(true, true, true, false, false), listOf("queued", "leased", "running", "waiting_input", "waiting_takeover").map { thread(emptyList(), run("r1", it)).botWorking })
    }
}
