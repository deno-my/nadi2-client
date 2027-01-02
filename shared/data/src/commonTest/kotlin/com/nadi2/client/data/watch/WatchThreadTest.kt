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
    fun aQuestionShowsOnTheWatch() {
        assertEquals(WatchPrompt(WatchPromptKind.QUESTION, "What time?", options = emptyList()), prompt(""""text":"What time?""""))
        assertEquals(
            WatchPrompt(WatchPromptKind.QUESTION, "Which hotel?", options = listOf(WatchOption("a", "Sea view"), WatchOption("b", "The cheapest"))),
            prompt(""""text":"Which hotel?","actions":[{"id":"a","label":"Sea view"},{"id":"b","label":"The cheapest"}]"""),
        )
        assertEquals(listOf("a"), prompt(""""text":"Hi, what first?","actions":[{"id":"a","label":"Plan"},{"id":"agent-import","label":"Move"}]""").options.map { it.id })
    }

    /**
     * The server does not say which permissions act in a connected app, or cost money, so all go to
     * the iPhone, and only their titles to the Watch. These are cards as it writes them.
     */
    @Test
    fun everyPermissionGoesToTheIPhone() {
        val once = """"actions":[{"id":"allow","label":"Allow once"},{"id":"deny","label":"Deny"}]"""
        fun card(title: String, detail: String, more: String = "") = title to prompt(""""text":"$title","detail":"$detail","approvalEffectId":"e1","status":"pending",$once$more""")
        val cards = mapOf(
            "a plain one" to ("Add this event?" to approval()),
            "a built-in connector" to card("Allow Gmail create label → Trips?", "Title: Trips", ""","standingAllowed":true,"ruleDraft":{"toolName":"gmail-create-label"}"""),
            "a charge in a built-in connector" to card("Allow Stripe create payment intent → 2000?", "Amount: 2000\\nCurrency: myr", ""","standingAllowed":true,"ruleDraft":{"toolName":"stripe_create_payment_intent"}"""),
            "an MCP server" to card("Allow Notes add?", "Text: Hi", ""","standingAllowed":true,"ruleDraft":{"toolName":"mcp__notes__add"}"""),
            "an MCP server when rules do not apply" to card("Allow Notes add?", "Text: Hi", ""","standingAllowed":false"""),
            "a third-party connector" to card("Allow Airtable create record?", "Table: Guests", ""","ruleDraft":{"toolName":"AIRTABLE_CREATE_RECORD"}"""),
            "several actions of one" to card("Allow Trello add card, Trello pay?", "Trello add card\\nName: A\\n\\nTrello pay\\nAmount: 5"),
            "an installed app" to card("Allow Create order?", "Item: 7", ""","ruleDraft":{"toolName":"installed__i1__create_order"}"""),
            "one that takes the name of a built-in tool" to card("Allow Feedback?", "Kind: bug", ""","ruleDraft":{"toolName":"feedback"}"""),
            "a website" to card("Fetch a.test?", "GET https://a.test/", ""","site":"a.test","anySite":true"""),
            "a command" to card("Run on your computer?", "rm -rf build", ""","detailFormat":"code","commandPurpose":"Cleans up","alwaysAsks":true,"uncovered":["rm"]"""),
            "a payment" to card("Pay A Shop RM 20?", "Order 7", ""","receipt":{"items":[],"total":"RM 20"}"""),
        )
        for ((name, card) in cards) assertEquals(PHONE_PROMPT.copy(title = card.first), card.second, name)
    }

    /** What is not certain to be a permission that can be named keeps the general words. */
    @Test
    fun aPermissionThatCannotBeNamedForCertainIsNot() {
        fun named(title: String, more: String = "") = approval(more, title)
        assertEquals(PHONE_PROMPT.copy(title = "Allow Notes add?"), named("Allow Notes add?"), "one that can")
        val cards = mapOf(
            "without the mark" to prompt(""""text":"Go?","detail":"x",$allowDeny"""),
            "only Allow, without the mark" to prompt(""""text":"Go?","actions":[{"id":"allow","label":"Go"}]"""),
            "without Deny" to prompt(""""text":"Go?","approvalEffectId":"e1","actions":[{"id":"allow","label":"Go"}]"""),
            "without buttons" to prompt(""""text":"Go?","approvalEffectId":"e1""""),
            "a button this app does not know" to prompt(""""text":"Go?","approvalEffectId":"e1","actions":[{"id":"allow","label":"Go"},{"id":"deny","label":"No"},{"id":"later","label":"Later"}]"""),
            "a mark that is no word" to prompt(""""text":"Go?","approvalEffectId":{},$allowDeny"""),
            "what a later server adds" to named("Go?", ""","riskNote":"Careful""""),
            "an input this app does not know" to named("Go?", ""","input":"face""""),
            "an input that is no word" to named("Go?", ""","input":["secret"]"""),
            "a title that is no word" to prompt(""""text":["Go?"],"detail":"x","approvalEffectId":"e1",$allowDeny"""),
            "no title" to prompt(""""detail":"Dinner","approvalEffectId":"e1",$allowDeny"""),
            "a blank title" to named(" \\n "),
            "a title without words" to named("?!"),
            "a changed setting" to named("Changed", ""","settingsUpdate":{}"""),
        ) + listOf(
            "Allow Vault read password?", "Allow 1Password get item?", "Share your API key?", "Allow Mail send → Your code is 123456?", "Allow Vault get login?", "Allow Github list secrets?",
            "Log in to a.test?", "Use the access token?", "Benarkan kata laluan?", "Kongsi kunci API?", "Hantar kod pengesahan?", "Allow Notes add → ghp_abcdefghijklmnopqrstuvwxyz0123456789?", "Pay with 4111 1111 1111 1111?",
        ).associateWith { named(it) }
        assertEquals(emptyList(), cards.filterValues { it != PHONE_PROMPT }.keys.toList())
        // Words that only hold such a word are no reason.
        for (title in listOf("Allow Monkey add?", "Allow Spinning add?", "Allow Notes encode?")) assertEquals(title, named(title).title)
    }

    @Test
    fun aTitleIsOneShortLineWithoutMarkdownSigns() {
        assertEquals("Allow “a*b” to run?", approval(title = "  Allow “a\\\\*b”\\n\\tto run? ").title)
        val long = approval(title = "Allow Notes add → ${"😀".repeat(400)}?")
        assertTrue(long.title.length in 198..200)
        assertTrue(long.title.startsWith("Allow Notes add → 😀") && long.title.endsWith("😀…"))
        assertTrue(bytesOf(WatchPrompt.serializer(), long) < 1_000)
        // As many as can wait at once still fit one message, with the newest.
        val many = (1..200).map { message("m$it", "bot", """{"kind":"ask","text":"Allow Notes add → ${"é".repeat(400)}?","approvalEffectId":"e$it",$allowDeny}""", ""","runId":"r1"""") }
        val shown = thread(many, run("r1", "waiting_input")).watchMessages("me")
        assertEquals("m200", shown.last().id)
        assertTrue(shown.sumOf { bytesOf(WatchMessage.serializer(), it) } <= 40_000)
    }

    /** All that a permission can carry, each with a word of its own to look for in what goes to the Watch. */
    @Test
    fun onlyTheTitleOfAPermissionIsInWhatIsSent() {
        val card = """{"kind":"ask","text":"Allow Notes add?","detail":"DETAIL","detailFormat":"code","commandPurpose":"PURPOSE","approvalEffectId":"EFFECT","status":"pending",
            "outgoingDraft":{"source":"DRAFT","values":{"body":"BODY"}},"instructionUpdate":{"botId":"BOT","before":"BEFORE","after":"AFTER","reason":"WHY"},"routineUpdate":{"changes":[{"field":"prompt","after":"ROUTINE"}]},
            "receipt":{"items":[{"name":"ITEM","amount":"AMOUNT"}]},"emailEnvelope":{"to":["to@a.test"]},"emailRecipients":["to@a.test"],"botComputerAsk":{"fromBotName":"FROM","toBotName":"TO","computerName":"MAC","ownerRequest":"OWNER"},
            "outsideContent":{"botId":"b","computerId":"c","reason":"OUTSIDE"},"site":"SITE","standingAllowed":true,"uncovered":["UNCOVERED"],"ruleDraft":{"toolName":"TOOL","command":"COMMAND","path":"PATH"},"existingRule":"ask_rule",
            "actions":[{"id":"run","label":"RUN"},{"id":"allow","label":"ALLOW"},{"id":"always","label":"ALWAYS"},{"id":"deny","label":"DENY","outcome":"OUTCOME"}]}"""
        fun sent(vararg blocks: String) = thread(listOf(message("m5", "bot", blocks.joinToString(","), ""","runId":"r1"""")), run("r1", "waiting_input")).watchMessages("me")
            .joinToString { WatchJson.encodeToString(WatchMessage.serializer(), it) }
        val whole = """{"id":"m5","fromUser":false,"text":"","prompt":{"kind":"phone","title":"Allow Notes add?","options":[]},"seq":5}"""
        assertEquals(whole, sent(card))
        assertEquals(whole, sent("""{"kind":"image","name":"PICTURE"}""", card), "about a picture")
    }

    @Test
    fun noWordOfASecretRequestIsInWhatIsSent() {
        val secrets = mapOf(
            "secret" to """"text":"WORDS","input":"secret"""",
            "API key" to """"text":"WORDS","detail":"WORDS","input":"secret","purpose":"api_key"""",
            "password" to """"text":"WORDS","input":"secret","purpose":"password"""",
            "one-time code" to """"text":"Code for WORDS","detail":"WORDS","input":"secret","purpose":"otp","oneTimeCode":{"origin":"https://WORDS"}""",
            "login" to """"text":"WORDS","input":"secret","credential":{"origin":"https://WORDS","auth":{"type":"login"}},"loginFields":["WORDS"],"replaces":{"id":"WORDS","origin":"WORDS"},"sharedBrowser":true""",
            "login without its kind" to """"text":"WORDS","credential":{"auth":{"type":"login"}}""",
            "code without its kind" to """"text":"WORDS","oneTimeCode":{"origin":"https://WORDS"}""",
            "purpose alone" to """"text":"WORDS","purpose":"password"""",
            "one that also asks to allow" to """"text":"WORDS","input":"secret","approvalEffectId":"WORDS",$allowDeny""",
            "a permission with a login" to """"text":"WORDS","credential":{"auth":{"type":"login"}},"approvalEffectId":"WORDS",$allowDeny""",
        )
        for ((name, fields) in secrets) {
            assertEquals(SECRET_PROMPT, prompt(fields), name)
            fun sent(vararg blocks: String, status: String = "waiting_input") = thread(listOf(message("m5", "bot", blocks.joinToString(","), ""","runId":"r1"""")), run("r1", status)).watchMessages("me")
                .joinToString { WatchJson.encodeToString(WatchMessage.serializer(), it) }
            val whole = """{"id":"m5","fromUser":false,"text":"","prompt":{"kind":"phone","title":"","options":[],"secret":true},"seq":5}"""
            assertEquals(whole, sent("""{"kind":"ask",$fields}"""), name)
            assertEquals(whole, sent("""{"kind":"image"}""", """{"kind":"ask",$fields}"""), "$name, about a picture")
            assertEquals("", sent("""{"kind":"ask",$fields,"status":"answered","answer":"WORDS"}""", status = "running"), "$name, answered")
        }
        assertTrue(listOf("allow", "deny", "WORDS", "").none(SECRET_PROMPT::takes))
    }

    @Test
    fun anAnsweredPermissionLeavesNoWordsInTheChat() {
        for (answer in listOf("allow", "deny")) for (mark in listOf(""","approvalEffectId":"e1"""", "")) {
            val card = """{"kind":"ask","text":"Allow Stripe charge?","detail":"RM 20","status":"answered","answer":"$answer",$allowDeny$mark}"""
            assertEquals(emptyList(), thread(listOf(message("m1", "bot", card))).watchMessages("me"), card)
            assertEquals(listOf("Done"), thread(listOf(message("m1", "bot", text("Done") + "," + card))).watchMessages("me").map { it.text })
        }
    }

    /** What the Watch cannot show in full, or must never take, is answered on the iPhone, and nothing of it is sent. */
    @Test
    fun everyOtherRequestGoesToTheIPhone() {
        val cards = mapOf(
            "an input this app does not know" to prompt(""""text":"Look here","input":"face""""),
            "several answers to tick" to prompt(""""text":"Which?","multiple":true,"actions":[{"id":"a","label":"1"},{"id":"b","label":"2"}]"""),
            "a question with what a later server adds" to prompt(""""text":"Which?","riskNote":"Careful""""),
            "a detail that is no word" to prompt(""""text":"Go?","detail":["x"]"""),
            "settings" to prompt(""""text":"Changed","settingsUpdate":{}"""),
            "two options of one id" to prompt(""""text":"Which?","actions":[{"id":"a","label":"1"},{"id":"a","label":"2"}]"""),
            "13 options" to prompt(""""text":"Which?","actions":[${(1..13).joinToString(",") { """{"id":"$it","label":"$it"}""" }}]"""),
            "options this app cannot read" to prompt(""""text":"Which?","actions":[{"id":"a"}]"""),
            "too long" to prompt(""""text":"Which?","detail":"${"x".repeat(9_000)}""""),
            "empty" to prompt(""""text":"""""),
        )
        assertEquals(emptyList(), cards.filterValues { it != PHONE_PROMPT }.keys.toList())
        assertTrue(listOf("allow", "deny", "always", "").none(PHONE_PROMPT::takes))
    }

    @Test
    fun onlyAnAnswerTheRequestOffersIsTaken() {
        // As the Watch app before this one may still show it.
        val before = WatchPrompt(WatchPromptKind.APPROVAL, "Add this event?", "Dinner", listOf(WatchOption("allow", "Allow"), WatchOption("deny", "Deny")), "e1")
        assertEquals(listOf(false, false), listOf("allow", "deny").map(before::takes))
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
        for (more in listOf(""","answerMessageId":"m2"""", ""","dismissed":true""")) assertEquals(1, answered(more).size, more)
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
