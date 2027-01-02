package com.nadi2.client.desktop.screenshots

import com.nadi2.client.desktop.fake.FakeBots
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

/** A chat whose last reply waits on a card, as the server sends it. */
internal class CardScreen(val bot: String, val asked: String?, val blocks: List<String>, val status: String? = "waiting_input", val error: String? = null, val after: String? = null) {
    fun json(): String {
        val now = Clock.System.now()
        fun message(seq: Int, role: String, block: String, run: String) =
            """{"id":"c$seq","threadId":"t","seq":$seq,"role":"$role","botId":"$bot","runId":"$run","createdAt":"$now",""" +
                """"blocks":[${block.replace("EXPIRES", (now + 10.minutes).toString())}]}"""
        val messages = listOfNotNull(asked?.let { message(1, "user", """{"kind":"text","text":${JsonPrimitive(it)}}""", "r") }) +
            blocks.mapIndexed { i, block -> message(i + 2, "bot", block, "r") } +
            listOfNotNull(after?.let { """{"id":"after","threadId":"t","seq":${blocks.size + 2},"role":"user","botId":"$bot","runId":"r2","createdAt":"$now",$it}""" })
        val run = status?.let {
            """{"id":"r","userId":"u1","botId":"$bot","threadId":"t","taskId":"k","status":"$it","trigger":"user","createdAt":"$now"${error?.let { ",\"retryable\":true,\"error\":${JsonPrimitive(it)}" }.orEmpty()}}"""
        }.orEmpty()
        return """{"threadId":"t","botId":"$bot","cursor":9,"olderCursor":null,"messages":[${messages.joinToString(",")}],${if (error == null) "\"activeRuns\":[$run]" else "\"activeRuns\":[],\"run\":$run"}}"""
    }
}

private const val HOTEL = """{"kind":"ask","text":"Which hotel should I book?","detail":"2 adults, 2 nights from Saturday.","actions":[""" +
    """{"id":"a","label":"Areca Hotel, RM 320 a night"},{"id":"b","label":"Seven Terraces, RM 540 a night"},{"id":"c","label":"Show me more options"}]"""
private const val ACTIONS = """"actions":[{"id":"allow","label":"Allow once"},{"id":"always","label":"Always allow this tool"},{"id":"deny","label":"Deny"}]"""
private const val EMAIL = """{"kind":"ask","text":"Allow Gmail send email → team@example.com?","approvalEffectId":"e",$ACTIONS,""" +
    """"detail":"To: team@example.com\nSubject: Penang trip plan\nBody: Hi all, here is the plan for Saturday...""""

private const val LOGIN = """{"kind":"ask","text":"Sign in to Penang Hotels","input":"secret","purpose":"password",""" +
    """"credential":{"name":"hotel","origin":"https://penanghotels.example","auth":{"type":"login"}}"""
private const val API_KEY = """{"kind":"ask","text":"API key for Weather Data","input":"secret","purpose":"api_key",""" +
    """"credential":{"name":"weather","origin":"https://api.weatherdata.example","auth":{"type":"bearer"}}"""
private const val CODE = """{"kind":"ask","text":"Code for penanghotels.example","input":"secret","purpose":"otp","detail":"Sent by text to your phone.",""" +
    """"oneTimeCode":{"origin":"https://penanghotels.example"}"""
private const val DEPLOY_KEY = """{"kind":"ask","text":"Deploy key for the bakery website","input":"secret","purpose":"api_key",""" +
    """"credential":{"name":"bakery-deploy-key","origin":"","auth":{"type":"command"}}"""
private const val PAYMENT_CARD = """{"kind":"ask","text":"Payment card for Penang Hotels","input":"secret","purpose":"password",""" +
    """"credential":{"name":"card","origin":"","auth":{"type":"card"}}"""
private const val CONTACT = """{"kind":"ask","text":"Contact details for the booking","input":"secret","purpose":"password",""" +
    """"credential":{"name":"contact","origin":"","auth":{"type":"contact"}}"""
private const val ANSWERED = """"status":"answered","answer":"""""

internal fun said(text: String) = """{"kind":"text","text":${JsonPrimitive(text)}}"""

/** A message that names another bot, and one that names two. */
internal val TAGGED_BOT = CardScreen(
    FakeBots.TRAVEL, "Plan a day in Penang, and use what @Researcher found about the ferries.",
    listOf(said("The day starts at the jetty at eight. Lunch is in George Town, and the last ferry back is at nine.")),
    status = null,
    after = """"blocks":[${said("Good. @Writer and @Travel planner, make it an invitation for the family")}]""",
)

/** A long question with an option that wraps, then a permission with a command, both waiting. */
internal val LONG_QUESTION = CardScreen(
    FakeBots.TRAVEL, "Sort out the Penang weekend for the team.",
    listOf(
        said("Two things need you before I go on."),
        """{"kind":"ask","text":"Book the Penang weekend for all 7 of us, in one go?","detail":${JsonPrimitive(
            "The hotel holds the rooms until six this evening. Booking now pays the deposit only, and it can be cancelled free of charge until Thursday.\n\nWhat is in it:\n- Seven rooms for two nights, breakfast included\n- The ferry on Saturday morning, and the late one back on Sunday\n- A table by the jetty on Saturday evening, for seven at eight",
        )},"actions":[""" +
            """{"id":"a","label":"Book all of it now, and send everyone the plan with the times and the address (recommended)"},{"id":"b","label":"Book the rooms only"},{"id":"c","label":"Wait until everyone has answered"},{"id":"d","label":"Not now"}]}""",
        """{"kind":"ask","text":"Run on your computer?","detailFormat":"code","detail":${JsonPrimitive("python3 plan.py --people 7 --nights 2 --out ~/Documents/penang-weekend.html")},"approvalEffectId":"e",$ACTIONS}""",
    ),
)

/** What takes the most room in a chat: long messages, tools, a table, pictures, a chart, products, a page and a file. */
internal val RICH_CHAT = CardScreen(
    FakeBots.TRAVEL, "Compare the three hotels for the Penang weekend, for seven people and two nights, with breakfast, and tell me which one is the easiest to reach from the ferry when we come in late on Saturday evening.",
    listOf(
        """{"kind":"steps","durationMs":12040,"steps":[{"label":"Web search","count":1,"outcomes":{"succeeded":1}},{"label":"Web fetch","count":2,"outcomes":{"succeeded":2}},{"label":"Save page","count":1,"outcomes":{"succeeded":1}}]},""" +
            said("All three have room for seven. The first is the easiest: it is a short walk from the jetty, the desk is open all night, and breakfast starts early enough for the first ferry back on Monday if you decide to stay longer."),
        said("| Hotel | Price a night | Walk from the ferry | Breakfast | Rooms free | Desk open | Cancel free until |\n|---|---|---|---|---|---|---|\n| Areca Hotel | RM 320 | 6 minutes | Included | 9 | All night | Thursday |\n| Seven Terraces | RM 540 | 14 minutes | Included | 7 | Until 23:00 | Wednesday |\n| Straits House | RM 280 | 21 minutes | RM 25 each | 12 | Until 22:00 | Friday |"),
        """{"kind":"image","artifactId":"art_1","name":"Esplanade.jpg","mimeType":"image/jpeg"},{"kind":"image","artifactId":"art_2","name":"Batu Ferringhi.jpg","mimeType":"image/jpeg"}""",
        """{"kind":"chart","name":"Price a night in RM","spec":{"marks":[{"type":"barY","options":{"x":"hotel","y":"price"}}]},"data":[{"hotel":"Areca","price":320},{"hotel":"Terraces","price":540},{"hotel":"Straits","price":280}]}""",
        """{"kind":"products","items":[{"title":"Areca Hotel","price":"RM 320"},{"title":"Seven Terraces","price":"RM 540"},{"title":"Straits House","price":"RM 280"},{"title":"Jetty Rooms","price":"RM 190"},{"title":"Garden Stay","price":"RM 210"}]}""",
        """{"kind":"page","pageId":"page-penang","version":1,"title":"Penang weekend"},{"kind":"file","artifactId":"art_1","name":"hotel-notes.md","mimeType":"text/markdown","size":4096}""",
        """{"kind":"ask","text":"Which hotel should I book?","detail":"2 nights from Saturday, for seven.","actions":[{"id":"a","label":"Areca Hotel, RM 320 a night"},{"id":"b","label":"Seven Terraces, RM 540 a night"}]}""",
    ),
)

/** How a new account's first bot opens its chat. */
internal val FIRST_QUESTION = CardScreen(
    FakeBots.NADI, null,
    listOf(
        """{"kind":"choice","question":"What do you want me on first?","options":[{"id":"day","letter":"A","label":"Day-to-day work"},""" +
            """{"id":"inbox","letter":"B","label":"Inbox & email"},{"id":"research","letter":"C","label":"Research & writing"},""" +
            """{"id":"everything","letter":"D","label":"A bit of everything"}]}""",
    ),
)

private val ASKS_CARD = CardScreen(FakeBots.TRAVEL, "Book the Penang hotel for Saturday.", listOf(said("I need a card to hold the room."), "$PAYMENT_CARD}"))
private val ASKS_CONTACT = CardScreen(FakeBots.TRAVEL, "Book the Penang hotel for Saturday.", listOf(said("The hotel asks who is staying."), "$CONTACT}"))

/** The secret cards, by the names of their mockups where they have one. What is typed in them is made up. */
internal val SECRET_SCREENS = linkedMapOf(
    "payment-card" to ASKS_CARD,
    "payment-card-form" to ASKS_CARD,
    "contact" to ASKS_CONTACT,
    "contact-form" to ASKS_CONTACT,
    "login-card" to CardScreen(FakeBots.TRAVEL, "Check my booking on Penang Hotels.", listOf(said("I need to sign in to Penang Hotels to see your booking."), "$LOGIN}")),
    "login-form" to CardScreen(FakeBots.TRAVEL, "Check my booking on Penang Hotels.", listOf(said("I need to sign in to Penang Hotels to see your booking."), "$LOGIN}")),
    "apikey" to CardScreen(FakeBots.NADI, "Get the weather for Penang this weekend.", listOf(said("The weather service needs an API key. You can get one from your account page on their site."), "$API_KEY}")),
    "code" to CardScreen(FakeBots.TRAVEL, "Check my booking on Penang Hotels.", listOf(said("I signed in. The site sent a code to finish."), "$CODE}")),
    "command" to CardScreen(FakeBots.NADI, "Put the new opening hours on the bakery website.", listOf(said("The page is ready. I need the website's deploy key to publish it."), "$DEPLOY_KEY}")),
    "command-lines" to CardScreen(FakeBots.NADI, "Put the new opening hours on the bakery website.", listOf(said("The page is ready. I need the website's deploy key to publish it."), "$DEPLOY_KEY}")),
    "key-blank" to CardScreen(FakeBots.NADI, "Get the weather for Penang this weekend.", listOf(said("The weather service needs an API key. You can get one from your account page on their site."), "$API_KEY}")),
    "answered" to CardScreen(
        FakeBots.TRAVEL, "Check my booking on Penang Hotels.",
        listOf("$LOGIN,$ANSWERED}", "$API_KEY,$ANSWERED}", "$CODE,$ANSWERED}", "$LOGIN,$ANSWERED,\"dismissed\":true}"), status = null,
    ),
    "answered-forms" to CardScreen(
        FakeBots.TRAVEL, "Book the Penang hotel for Saturday.", listOf("$PAYMENT_CARD,$ANSWERED}", "$CONTACT,$ANSWERED}", "$CONTACT,$ANSWERED,\"dismissed\":true}"), status = null,
    ),
)

private const val DRAFT = """{"kind":"ask","text":"Send this email?","approvalEffectId":"e",$ACTIONS,"outgoingDraft":{"source":"Gmail","keys":{"to":"to","body":"body"},"""

/** Drafts a bot wants to send: an email, a reply to several people, one that went out, and a post. */
internal val DRAFT_SCREENS = mapOf(
    "draft-email" to CardScreen(
        FakeBots.NADI, "Email the Penang plan to the team.",
        listOf("""$DRAFT"values":{"kind":"email","to":"team@example.com","subject":"Penang trip plan","body":"Hi all,\n\nHere is the plan for Saturday: the jetties at 8, then lunch on Penang Road.\n\nAina"},"allowable":["team@example.com"]}}"""),
    ),
    "draft-reply" to CardScreen(
        FakeBots.NADI, "Answer Farid about lunch.",
        listOf(
            """$DRAFT"values":{"kind":"email","to":"farid@example.com","subject":"Re: Lunch","body":"One o'clock works for us."},""" +
                """"fixed":[{"key":"to","role":"to","values":["farid@example.com","mei@example.com"]},{"key":"cc","role":"cc","values":["team@example.com"]},{"key":"id","role":"original","values":["1"],"shown":"Lunch (farid@example.com)"}]}}""",
        ),
    ),
    "draft-sent" to CardScreen(
        FakeBots.NADI, "Email the Penang plan to the team.",
        listOf("""$DRAFT"values":{"kind":"email","to":"team@example.com","subject":"Penang trip plan","body":"Hi all, here is the plan for Saturday."}},"status":"answered","answer":"allow"}"""), status = null,
    ),
    "draft-post" to CardScreen(
        FakeBots.NADI, "Tell the channel we are late.",
        listOf("""$DRAFT"values":{"kind":"post","body":"We are 20 minutes behind. See you at 9."},"allowDestination":{"service":"slack","id":"C1","label":"#trips","wholeChannel":true}}}""".replace("Gmail", "Slack")),
    ),
)

private const val REPORT = """{"kind":"skill_draft","skillId":"k","name":"Weekly sales report","goal":"Send the team last week's sales every Monday.","playbook":{"whenToUse":"Every Monday morning, before the 9 am call.",""" +
    """"inputs":["The week to report"],"steps":["Open the sales sheet","Filter it to last week","Add up each region","Compare with the week before","Write three short lines","Email the team","Save a copy in Drive"],""" +
    """"howToCheck":"The totals match the sheet.","whatToReturn":"A link to the sheet and the three lines.","approvalBoundaries":"Sending the email.","failureHandling":"Tell me which step failed."},"status":"STATUS"}"""
private const val SERVER = """{"kind":"mcp_approval","serverId":"s1","name":"Trip docs","transport":"streamable_http","endpoint":"https://docs.example.com/mcp","needsOAuth":true,"status":"""
private const val COMPUTER = """{"kind":"computer","text":"Sign in to Penang Hotels so I can change the booking.","state":"""

/** Cards about skills, tool servers and the bot's computer. */
internal val WORK_CARDS = mapOf(
    "card-skill" to CardScreen(FakeBots.NADI, "That is how I do the weekly report.", listOf(REPORT.replace("STATUS", "draft")), status = null),
    "card-skill-install" to CardScreen(FakeBots.NADI, "Can you work with spreadsheets?", listOf("""{"kind":"skill_install","name":"xlsx"}""", """{"kind":"skill_install","name":"pdf"}"""), status = null),
    "card-server" to CardScreen(
        FakeBots.NADI, "Connect our trip docs.",
        listOf("""$SERVER"pending"}""", """$SERVER"connected"}""", """$SERVER"dismissed"}""".replace("true", "false")), status = null,
    ),
    "card-computer" to CardScreen(FakeBots.TRAVEL, "Move our booking to Sunday.", listOf("""$COMPUTER"Needs you"}"""), status = "waiting_takeover"),
    "card-computer-done" to CardScreen(FakeBots.TRAVEL, "Move our booking to Sunday.", listOf("""$COMPUTER"Done"}""", """$COMPUTER"Skipped"}""", said("The booking is now for Sunday.")), status = null),
)

private const val ASK = """{"kind":"ask","approvalEffectId":"e",$ACTIONS,"text":"""

/** What a permission says beyond its question, and the small cards around a chat's messages. */
internal val DETAIL_CARDS = linkedMapOf(
    "card-command" to CardScreen(
        FakeBots.NADI, "Clean up the old exports.",
        listOf("""$ASK"Run on your computer?","detailFormat":"code","detail":"find ~/exports -mtime +30 -delete && ls ~/exports","commandPurpose":"Deletes exports older than 30 days, then lists what is left.","rulesCannotApprove":true,"uncovered":["find","ls"]}"""),
    ),
    "card-purchase" to CardScreen(
        FakeBots.TRAVEL, "Buy the ferry tickets.",
        listOf(
            """$ASK"Allow this purchase on ferry.example?","anySite":true,"receipt":{"button":"Pay now","amount":"RM 98.00","amountSource":"button","total":"RM 105.00",""" +
                """"items":[{"name":"Ferry, Saturday 9:00, 7 seats","amount":"RM 49.00"},{"name":"Ferry, Sunday 18:30, 7 seats","amount":"RM 49.00"}],"more":{"count":2,"atLeast":true}},""" +
                """"outsideContent":{"reason":"The price was read on a page the bot opened."}}""",
        ),
    ),
    "card-quote" to CardScreen(
        FakeBots.NADI, "Make a short video of the jetties.",
        listOf(
            """$ASK"Allow Video Lab to make a video?","receipt":{"amountSource":"quote","quotedBy":"Video Lab","credits":1200,"items":[""" +
                """{"name":"model","key":"model","amount":"Fast","cheapest":true},{"name":"length","key":"length","amount":"8 s"},{"name":"resolution","key":"resolution","amount":"1080p"}]}}""",
        ),
    ),
    "card-routine-approval" to CardScreen(
        FakeBots.NADI, null,
        listOf("""$ASK"Allow Gmail send email?","detail":"To: team@example.com","unapprovedRoutine":{"approval":"outside","routines":[{"id":"r1","name":"Monday sales"}]}}"""),
    ),
    "card-instructions" to CardScreen(
        FakeBots.NADI, "Always answer in short sentences.",
        listOf(
            """$ASK"Update instructions?","detailMarkdown":true,"detail":"Answer in short sentences. Give the result first, then the steps.",""" +
                """"instructionUpdate":{"botId":"${FakeBots.NADI}","before":"Be helpful.","after":"Answer in short sentences. Give the result first, then the steps.","reason":"You asked for it"}}""",
        ),
    ),
    "card-small" to CardScreen(
        FakeBots.NADI, "Set yourself up.",
        listOf(
            """{"kind":"ask","text":"Instructions updated","instructionUpdate":{"botId":"${FakeBots.NADI}","before":"a","after":"b","reason":"","undoVersionId":"v1"}}""",
            """{"kind":"routine_event","change":"created","name":"New orders","webhook":true,"needsApproval":true}""",
            """{"kind":"channel_message","provider":"telegram","fromLabel":"Mei","text":"Is the plan ready?"}""",
            """{"kind":"import_setup","items":[{"kind":"model","title":"DeepSeek V4","provider":"deepseek","providerName":"DeepSeek"},""" +
                """{"kind":"mcp","serverId":"s1","name":"Trip docs","needs":[{"kind":"credentials","names":["Authorization"]}]},""" +
                """{"kind":"routine","routineId":"r1","name":"Monday sales"},{"kind":"skill","name":"pdf","needs":[{"kind":"requires","names":["qpdf"]}]}]}""",
        ),
        status = null,
        after = """"blocks":[{"kind":"point_source","app":"Safari","label":"Button","text":"Book now","pageTitle":"Areca Hotel"},{"kind":"text","text":"What does this one do?"}]""",
    ),
)

/** A helper at work beside its bot's chat. */
internal val HELPER = CardScreen(
    FakeBots.TRAVEL, "Find us a hotel in George Town.",
    listOf(
        """{"kind":"subagent","agentId":"a","name":"Hotel prices","task":"Compare the price of three hotels in George Town for 2 adults, 19 to 21 December.","status":"running",""" +
            """"activity":[{"label":"Web search","count":3},{"label":"Read page","count":2}],"filesMessageId":"m1",""" +
            """"progress":"Two of three are done.\n\n- **Areca Hotel**: RM 310 a night\n- **Seven Terraces**: RM 890 a night\n\nI am reading the page of the third."}""",
    ),
    status = null,
)

/** The mockups' card screens, by mockup name. */
internal val CARD_SCREENS = linkedMapOf(
    "ask-approval" to CardScreen(FakeBots.NADI, "Email the Penang plan to the team.", listOf("$EMAIL}")),
    "ask-choice" to CardScreen(FakeBots.TRAVEL, "Find us a hotel in George Town.", listOf("$HOTEL}")),
    "ask-text" to CardScreen(FakeBots.TRAVEL, "Book the Areca Hotel for us.", listOf("""{"kind":"ask","text":"What name should the booking be under?"}""")),
    "ask-toolquestion" to CardScreen(
        FakeBots.NADI, "Put dinner with the family on my calendar for Saturday.",
        listOf(
            """{"kind":"tool_question","status":"pending","publicKey":"k","expiresAt":"EXPIRES","question":{"source":"Google Calendar",""" +
                """"message":"Fill in the details for the new event.","fields":[""" +
                """{"name":"title","label":"Title","required":true,"type":"text","maxLength":200,"default":"Dinner with the family"},""" +
                """{"name":"start","label":"Date","required":true,"type":"text","format":"date-time","maxLength":60,"default":"2026-12-12T19:30:00"},""" +
                """{"name":"remind","label":"Reminder","required":true,"type":"choice","options":[{"value":"30","label":"30 minutes before"},{"value":"60","label":"1 hour before"}]},""" +
                """{"name":"call","label":"Add a video call","description":"For family members who cannot come.","required":true,"type":"boolean","default":true}]}}""",
        ),
        status = "running",
    ),
    "ask-answered" to CardScreen(
        FakeBots.TRAVEL, "Find us a hotel in George Town.",
        listOf("""$HOTEL,"status":"answered","answer":"a"}""", """$EMAIL,"status":"answered","answer":"allow"}""", """{"kind":"ask","text":"Run on your computer?","approvalEffectId":"e",$ACTIONS,"detail":"hostname"}"""),
        status = null,
    ),
)

private const val PLAN = """{"kind":"ask","text":"What should I plan for Saturday?","multiple":true,"actions":[{"id":"a","label":"A walk in the old town"},""" +
    """{"id":"b","label":"Penang Hill by train"},{"id":"c","label":"Lunch at the hawker centre"},{"id":"d","label":"A batik class"}]"""
private const val FERRY = """{"kind":"ask","text":"Which ferry should I book on Saturday?","actions":[{"id":"a","label":"8:00 AM, the first one"},""" +
    """{"id":"b","label":"9:20 AM, the quietest"},{"id":"c","label":"11:00 AM, after breakfast"}]"""

private fun question(block: String, then: String? = null) = CardScreen(
    FakeBots.TRAVEL, "We arrive in Penang on Friday night. Can you plan the next day?",
    listOfNotNull(said("Happy to. One question first."), block, then?.let(::said)), status = if (then == null) "waiting_input" else null,
)

/** Questions that take several answers or one, each with "Something else", by the names of their mockups. */
internal val QUESTION_SCREENS = linkedMapOf(
    "1a-several-nothing-picked" to question("$PLAN}"),
    "1b-several-some-picked" to question("$PLAN}"),
    "1c-several-something-else" to question("$PLAN}"),
    "1d-several-answered" to question(
        """$PLAN,"status":"answered","answer":"A walk in the old town, Lunch at the hawker centre, Kite flying by the beach","selectedIds":["a","c"],"otherAnswer":"Kite flying by the beach"}""",
        "Good. I will plan those three around the heat.",
    ),
    "1e-single-closed" to question("$FERRY}"),
    "1f-single-open-empty" to question("$FERRY}"),
    "1g-single-open-text" to question("$FERRY}"),
    "1h-single-answered" to question("""$FERRY,"status":"answered","answer":"The 3:00 PM one"}""", "Done. I will look for two seats."),
)
