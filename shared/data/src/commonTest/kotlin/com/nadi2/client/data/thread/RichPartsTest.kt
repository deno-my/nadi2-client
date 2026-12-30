package com.nadi2.client.data.thread

import com.nadi2.client.api.Nadi2Json
import kotlinx.serialization.json.JsonArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** The rich blocks the web shows, in the shapes the server's own tests send them. */
class RichPartsTest {
    private fun parts(json: String) = (Nadi2Json.parseToJsonElement(json) as JsonArray).map { ChatMessage.partOf(it) }

    @Test
    fun chartsKeepTheirSpecAndRows() {
        val chart = assertIs<MessagePart.Chart>(
            parts("""[{"kind":"chart","name":"Visitors","spec":{"title":"Visitors to George Town","marks":[{"type":"barY","options":{"x":"month","y":"visitors"}}]},"data":[{"month":"Jan","visitors":42}]}]""").single(),
        )
        assertEquals("Visitors", chart.name)
        assertEquals(1, chart.data.size)
        assertEquals(1, (chart.spec["marks"] as JsonArray).size)
    }

    @Test
    fun productsTakeTheirFirstPicture() {
        val products = assertIs<MessagePart.Products>(
            parts(
                """[{"kind":"products","items":[
                  {"title":"Packable rain jacket","href":"https://shop.test/j","images":["https://img.test/1.jpg","https://img.test/2.jpg"],"price":"RM 189","badge":"Best seller","store":"Decathlon","rating":4.6,"reviews":812},
                  {"title":"  ","images":["https://img.test/3.jpg"]}
                ]}]""",
            ).single(),
        )
        assertEquals(listOf(Product("Packable rain jacket", "https://shop.test/j", "https://img.test/1.jpg", "RM 189", "Best seller", "Decathlon", 4.6, 812)), products.items)
    }

    @Test
    fun helpersSayHowTheyStand() {
        val got = parts(
            """[
              {"kind":"subagent","agentId":"a","name":"Hotel prices","task":"Compare three hotels","activity":[{"label":"Web search","count":2}],"filesMessageId":"m9","status":"running","progress":"Two of three"},
              {"kind":"subagent","agentId":"b","name":"B","task":"t","status":"completed","result":"Found it","progress":"old"},
              {"kind":"subagent","agentId":"c","name":"C","task":"t","status":"failed","result":"stopped"},
              {"kind":"subagent","agentId":"d","name":"D","task":"t","status":"failed","result":"No network"}
            ]""",
        )
        assertEquals(
            listOf(
                MessagePart.Helper("Hotel prices", "Compare three hotels", HelperStatus.RUNNING, "Two of three", "a", listOf(ToolStep("Web search", 2)), "m9"),
                MessagePart.Helper("B", "t", HelperStatus.COMPLETED, "Found it", "b"),
                MessagePart.Helper("C", "t", HelperStatus.STOPPED, "", "c"),
                MessagePart.Helper("D", "t", HelperStatus.FAILED, "No network", "d"),
            ),
            got,
        )
    }

    @Test
    fun theOtherCards() {
        val got = parts(
            """[
              {"kind":"cloud_agent","agentId":"x","title":"Fix the dates","status":"finished","url":"https://agent.test/x","branch":"fix/dates","prUrl":"https://git.test/pr/4"},
              {"kind":"routine_event","change":"created","name":"Price check every morning","webhook":true},
              {"kind":"feedback_receipt","reportId":"FB-2041","reportKind":"bug","description":"The dates were a day off."},
              {"kind":"child_bot","botId":"b9","name":"Scout","status":"created"},
              {"kind":"import_setup","items":[{"kind":"model","title":"DeepSeek V4","provider":"deepseek"},{"kind":"routine","routineId":"r","name":"Daily digest"}]},
              {"kind":"import_setup","items":[],"undone":true},
              {"kind":"mcp_approval","name":"Linear","serverId":"s","transport":"http","endpoint":null,"needsOAuth":true,"status":"pending"},
              {"kind":"voice_call","callId":"c","title":" Trip check ","farewell":"Bye","durationSeconds":252},
              {"kind":"voice_call","title":"","farewell":""},
              {"kind":"call_request","callId":"c","reason":"r","opening":"o","status":"missed","expiresAt":"2026-12-30T08:00:00Z"}
            ]""",
        )
        assertEquals(
            listOf(
                MessagePart.CloudAgent("Fix the dates", "finished", "https://agent.test/x", "fix/dates", "https://git.test/pr/4"),
                MessagePart.RoutineEvent("created", "Price check every morning", webhook = true),
                MessagePart.FeedbackReceipt(bug = true, "The dates were a day off.", "FB-2041"),
                MessagePart.ChildBot("b9", "Scout", "created"),
                MessagePart.ImportSetup(
                    listOf(
                        SetupItem("DeepSeek V4", listOf(SetupNeed("api_key", "deepseek")), SetupPlace.Models),
                        SetupItem("Daily digest", listOf(SetupNeed("turn_on")), SetupPlace.Routine("r")),
                    ),
                ),
                null,
                MessagePart.ServerApproval("s", "Linear", "stdio (http)", signIn = true, ServerCardStatus.PENDING),
                MessagePart.VoiceCall("c", "Trip check", 252, farewell = "Bye"),
                MessagePart.VoiceCall(null, "", null),
                MessagePart.WebOnly("call_request"),
            ),
            got,
        )
    }

    @Test
    fun aNoteOfAChangeToABotKnowsHowToUndoIt() {
        val got = parts(
            """[
              {"kind":"ask","text":"Instructions updated","instructionUpdate":{"botId":"b1","before":"Old","after":"New","undoVersionId":"v3"}},
              {"kind":"ask","text":"Settings updated","settingsUpdate":{"botId":"b1","before":{"thinkingLevel":"low"},"after":{"thinkingLevel":"high"}}},
              {"kind":"ask","text":"Settings updated","settingsUpdate":{"before":{"modelId":"a"},"after":{"modelId":"b"}}},
              {"kind":"ask","text":"Voice updated","settingsUpdate":{"botId":"b1","before":{"modelId":"a","autoSpeak":false},"after":{"modelId":"b","autoSpeak":true}}}
            ]""",
        )
        assertEquals(MessagePart.BotChange("b1", BotUndo.Instructions("v3", "New")), got[0])
        val settings = assertIs<BotUndo.Settings>(assertIs<MessagePart.BotChange>(got[1]).undo)
        assertEquals("""{"thinkingLevel":"low"} {"thinkingLevel":"high"}""", "${settings.before} ${settings.expected}")
        assertEquals(MessagePart.Notice("Settings updated"), got[2], "a note without its bot is only words")
        assertEquals(MessagePart.Notice("Voice updated"), got[3], "the server would drop the voice and undo only half")
    }

    @Test
    fun aMessageFromAChatAppNamesTheApp() {
        assertEquals(
            listOf(
                MessagePart.ChannelMessage("Telegram (ops)", "Mei", "Is it done?"),
                MessagePart.ChannelMessage("SMS", "Ravi", "Hello"),
                MessagePart.ChannelMessage("Microsoft Teams", "", "Hi"),
                null,
            ),
            parts(
                """[
                  {"kind":"channel_message","provider":"telegram-ops","fromLabel":"Mei","text":"Is it done?"},
                  {"kind":"channel_message","provider":"photon","transport":"SMS","fromLabel":"Ravi","text":"Hello"},
                  {"kind":"channel_message","provider":"teams","text":"Hi"},
                  {"kind":"channel_message","provider":"slack","fromLabel":"Mei","text":" "}
                ]""",
            ),
        )
    }

    @Test
    fun whatThePersonPointedAtKeepsItsDetails() = assertEquals(
        listOf(MessagePart.PointedAt("Safari", "Button", listOf("Pay now", "Checkout", "https://shop.test/pay")), null),
        parts("""[{"kind":"point_source","app":"Safari","label":"Button","text":"Pay now","pageTitle":"Checkout","pageUrl":"https://shop.test/pay"},{"kind":"point_source","label":"Button"}]"""),
    )

    @Test
    fun aPictureTheSenderKeepsFromTheBotSaysSo() = assertEquals(
        listOf(true, false),
        parts("""[{"kind":"image","artifactId":"a","name":"a.png","mimeType":"image/png","skipModel":true},{"kind":"image","artifactId":"b","name":"b.png","mimeType":"image/png"}]""").map { (it as MessagePart.Image).skipped },
    )

    @Test
    fun aToolServerToFinishNamesWhatItNeeds() = assertEquals(
        MessagePart.ImportSetup(
            listOf(
                SetupItem("Linear", listOf(SetupNeed("env", "LINEAR_KEY, TEAM")), SetupPlace.Server("s1")),
                SetupItem("Files", listOf(SetupNeed("program", "uvx")), SetupPlace.Server("s2"), checkYourself = true),
            ),
        ),
        parts(
            """[{"kind":"import_setup","items":[
              {"kind":"mcp","name":"Linear","serverId":"s1","needs":[{"kind":"env","names":["LINEAR_KEY","TEAM"]}]},
              {"kind":"mcp","name":"Files","serverId":"s2","needs":[{"kind":"program","name":"uvx"}]}
            ]}]""",
        ).single(),
    )

    @Test
    fun readsTheCardsOfSkillsAndTheBotsComputer() {
        val playbook = """{"whenToUse":"Mondays","inputs":["Week"],"steps":["Open the sheet","Send it"],"howToCheck":"Totals match","whatToReturn":"A link","approvalBoundaries":"Before sending","failureHandling":"Tell me"}"""
        val got = parts(
            """[
              {"kind":"skill_install","name":"xlsx"},
              {"kind":"skill_draft","skillId":"k","name":"Weekly report","goal":"Send the report","playbook":$playbook,"status":"saved"},
              {"kind":"computer","state":"Needs you","text":"Sign in"},
              {"kind":"computer","state":"Skipped","text":"Sign in"},
              {"kind":"mcp_approval","name":"Docs","serverId":"d","transport":"http","endpoint":"https://docs.test/mcp","needsOAuth":false,"status":"dismissed"}
            ]""",
        )
        val skill = SkillPlaybook("Mondays", listOf("Week"), listOf("Open the sheet", "Send it"), "Totals match", "A link", "Before sending", "Tell me")
        assertEquals(
            listOf(
                MessagePart.SkillInstall("xlsx"),
                MessagePart.SkillDraft("k", "Weekly report", "Send the report", skill, saved = true),
                MessagePart.Computer(ComputerRequest.WAITING, "Needs you", "Sign in"),
                MessagePart.Computer(ComputerRequest.SKIPPED, "Skipped", "Sign in"),
                MessagePart.ServerApproval("d", "Docs", "https://docs.test/mcp", signIn = false, ServerCardStatus.DISMISSED),
            ),
            got,
        )
        assertEquals(
            "Run taught skill: Weekly report\nWhen to use: Mondays\nInputs: Week\nSteps:\n1. Open the sheet\n2. Send it\n" +
                "How to check: Totals match\nReturn: A link\nApproval boundaries: Before sending\nFailure handling: Tell me",
            skillRunPrompt("Weekly report", skill),
        )
    }

    @Test
    fun aVoiceReadsWhatAMessageSaysAndNotItsTools() {
        fun said(blocks: String, role: MessageRole = MessageRole.BOT) = ChatMessage("m", 1, role, parts(blocks).filterNotNull(), createdAt = null).speech
        val blocks = """[
          {"kind":"steps","steps":[{"label":"Searching","count":2}]},
          {"kind":"text","text":"Here it is."},
          {"kind":"card","lines":[{"k":"Total","v":"RM 20"},{"k":"Tax","v":"RM 1"}]},
          {"kind":"subagent","agentId":"a","name":"Prices","task":"Compare","status":"completed","result":""}
        ]"""
        assertEquals("Here it is.\nTotal: RM 20. Tax: RM 1\nPrices finished", said(blocks))
        assertEquals("", said(blocks, MessageRole.USER))
        assertEquals("", said("""[{"kind":"image","artifactId":"a","name":"x.png","mimeType":"image/png"}]"""))
    }

    @Test
    fun creditNoticesAreTheServersExactSentences() {
        val got = parts(
            """[
              {"kind":"meta","text":"Credit runs out in about 12 minutes (${'$'}0.21 left). The computer will save and pause then."},
              {"kind":"meta","text":"Credit runs out in about 1 minute (${'$'}0.02 left). The computer will save and pause then."},
              {"kind":"meta","text":"Out of credit. Your computer was saved and paused."},
              {"kind":"meta","text":"Some other note"}
            ]""",
        )
        assertEquals(listOf(true, true, false), got.take(3).map { assertIs<MessagePart.CreditNotice>(it).low })
        assertEquals(MessagePart.Notice("Some other note"), got[3])
    }
}
