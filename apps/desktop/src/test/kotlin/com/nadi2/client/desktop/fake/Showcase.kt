package com.nadi2.client.desktop.fake

import com.nadi2.client.data.thread.attachmentMimeType
import java.awt.BasicStroke
import java.awt.Color
import java.awt.GradientPaint
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.sin
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.serialization.json.JsonPrimitive

/** The demo's extra bots, chats and photos, all made up. */
internal object Showcase {
    private const val PLANNER = "bot-planner-1"
    private const val SCOUT = "bot-scout-1"
    private const val GUIDE = "bot-guide-1"
    const val OPS = "bot-ops-1"

    /** A bot that Planner made, kept in a section of the chat list. */
    private const val OTTO = "bot-otto-1"

    val threads: Set<String> get() = setOf(PLANNER, FakeBots.TRAVEL, OPS) + (if (files.isEmpty()) emptySet() else setOf(GUIDE))

    private fun ago(time: Duration) = (Clock.System.now() - time).toString()

    private fun bot(id: String, name: String, color: String, preview: String, time: Duration, status: String = "idle", extra: String = "", section: String? = null, parent: String? = null) =
        """{"id":"$id","spaceId":"personal","name":"$name","title":"","color":"$color","notifyOnFinish":false,"pinned":false,"sectionId":${section?.let { "\"$it\"" }},
            "unread":false,"parentBotId":${parent?.let { "\"$it\"" }},"preview":"$preview","status":"$status",$extra"updatedAt":"${ago(time)}"}"""

    fun bots() = listOf(
        bot(PLANNER, "Planner", "#00C972::shape_3", "", 2.minutes, status = "running"),
        bot(OTTO, "Otto", "#5E5CE6::shape_5", "The disk is 62% full.", 5.hours, section = "writing", parent = PLANNER),
        bot(SCOUT, "Scout", "#FF2D55::shape_6", "Two flats match your list.", 3.hours),
        bot(GUIDE, "Guide", "#2A92FE", "Ask me how anything works.", 40.days, extra = "\"avatarSet\":\"nadi2\","),
        bot(OPS, "Ops", "#FF9500::shape_2", "Run on your computer?", 1.minutes, status = "waiting_input"),
    )

    fun thread(botId: String): String {
        if (botId == OPS) return opsThread()
        var seq = 0
        fun message(role: String, time: Duration, vararg blocks: String) =
            """{"id":"s${++seq}","threadId":"t","seq":$seq,"role":"$role","blocks":[${blocks.joinToString(",")}],""" +
                (if (role == "bot") "\"botId\":\"$botId\"," else "") + """"createdAt":"${ago(time)}"}"""

        fun text(value: String) = """{"kind":"text","text":${JsonPrimitive(value)}}"""
        fun photo(n: Int, name: String) = """{"kind":"image","artifactId":"art_$n","name":"$name","mimeType":"image/jpeg"}"""
        val messages = if (botId == PLANNER) {
            withOtherBots().map { it.json() }
        } else {
            listOf(
                message("user", 40.days, text("Where should we stay in Penang?")),
                message("bot", 40.days, text("George Town is the easiest base. Most sights are a short walk away.")),
                message("user", 1.days, text("Here are two photos from last time."), photo(1, "Esplanade.jpg"), photo(2, "Batu Ferringhi.jpg")),
                message("bot", 1.days - 2.minutes, text("Lovely light. **Take the early ferry** and you can be at the Esplanade before 08:00, while it is still quiet.")),
                message("user", 2.hours, text("What about dinner?")),
                message("bot", 2.hours - 1.minutes, text("The hawker centre by the jetty opens at 18:00. Go on a weekday to miss the queue.")),
                message("user", 40.minutes, text("Make a short clip of the jetty walk.")),
                message("bot", 39.minutes, text("Here it is. It runs 42 seconds."), """{"kind":"file","artifactId":"$videoId","name":${JsonPrimitive(videoName)},"mimeType":"video/mp4","size":${video().size}}"""),
                message("user", 20.minutes, text("Put the plan on a page.")),
                message("bot", 19.minutes, text("The page is ready. I can change the times if you like."), """{"kind":"page","pageId":"page-penang","version":1,"title":"Penang weekend"}"""),
            )
        } + if (botId != GUIDE) emptyList() else files.map {
            message("bot", 1.minutes, """{"kind":"file","artifactId":"${fileId(it)}","name":${JsonPrimitive(it.name)},"mimeType":"${fileType(it)}","size":${it.length()}}""")
        }
        fun run(id: String, bot: String) =
            """{"id":"$id","botId":"$bot","threadId":"t","taskId":"k","status":"running","trigger":"user","createdAt":"${ago(3.minutes)}","updatedAt":"${ago(3.minutes)}"}"""
        val runs = if (botId == PLANNER) ""","activeRuns":[${run("run-planner", PLANNER)},${run("run-otto", OTTO)}]""" else ""
        return """{"threadId":"t","botId":"$botId","cursor":${messages.size},"olderCursor":null,"messages":[${messages.joinToString(",")}]$runs}"""
    }

    private class Said(val id: String, val seq: Int, val role: String, val time: Duration, val runId: String?, val blocks: List<String>) {
        fun json() = """{"id":"$id","threadId":"t","seq":$seq,"role":"$role","blocks":[${blocks.joinToString(",")}],""" +
            (if (role == "bot") "\"botId\":\"$PLANNER\"," else "") + (runId?.let { "\"runId\":\"$it\"," } ?: "") + """"createdAt":"${ago(time)}"}"""
    }

    private fun text(value: String) = """{"kind":"text","text":${JsonPrimitive(value)}}"""
    private fun toBot(id: String, name: String, value: String) = """{"kind":"bot_message_sent","toBotId":"$id","toBotName":"$name","text":${JsonPrimitive(value)}}"""
    private fun fromBot(id: String, name: String, value: String, intent: String = "result") =
        """{"kind":"bot_message_received","fromBotId":"$id","fromBotName":"$name","text":${JsonPrimitive(value)},"intent":"$intent"}"""

    /** Planner's chat, with a line of each kind about another bot. Courier is not in the list of bots any more. */
    private fun withOtherBots() = listOf(
        Said("p21", 21, "user", 9.minutes, null, listOf(text("Ask Otto how full the disk is."))),
        Said("p22", 22, "bot", 9.minutes, "run-ask", listOf(toBot(OTTO, "Otto", "How full is the disk?"))),
        Said("p23", 23, "bot", 9.minutes, "run-ask", listOf(text("I asked Otto."))),
        Said("p24", 24, "user", 8.minutes, "run-told", listOf(fromBot(OTTO, "Otto", "It is **62% full**. Nothing needs clearing yet."))),
        Said("p25", 25, "bot", 8.minutes, "run-told", listOf(text("Otto says the disk is 62% full."))),
        Said("p26", 26, "bot", 6.minutes, "run-send", listOf(toBot("bot-courier-1", "Courier", "Please send the week plan to the team."))),
        Said("p27", 27, "user", 6.minutes, "run-sent", listOf(fromBot("bot-courier-1", "Courier", "Sent to all five."))),
        Said("p28", 28, "bot", 5.minutes, "run-send2", listOf(toBot("bot-courier-1", "Courier", "Thank you."))),
        Said("p29", 29, "user", 4.minutes, null, listOf(text("Plan my week around the two deadlines, please. Otto can help."))),
    )

    /** What [botId]'s chat holds with other bots' runs, as `GET /thread/messages` answers it: what came [before], or the newest. */
    fun history(botId: String?, before: Int?): String {
        if (botId != PLANNER) return """{"threadId":"t","olderCursor":null,"messages":[]}"""
        val messages = if (before == null) withOtherBots() else listOf(
            Said(
                "p1", 1, "user", 1.days, "run-review",
                listOf(
                    fromBot(OTTO, "Otto", "The backup plan is ready for review. All checks pass, and the notes are attached.", "request"),
                    """{"kind":"file","artifactId":"art_1","name":"review-notes.md","mimeType":"text/markdown","size":4096}""",
                    """{"kind":"image","artifactId":"art_2","name":"Harbour.jpg","mimeType":"image/jpeg"}""",
                ),
            ),
            Said("p2", 2, "bot", 1.days - 1.minutes, "run-review", listOf("""{"kind":"steps","steps":[{"label":"Read file","count":1}]}""", text("Thanks, reviewing now. Does it need a new folder?"))),
            Said("p3", 3, "user", 1.days - 2.minutes, "run-answer", listOf(fromBot(OTTO, "Otto", "Yes, one. It only adds a folder, so going back is safe.", "request"))),
            Said("p4", 4, "bot", 1.days - 3.minutes, "run-answer", listOf(text("Review done. One fix needed: **the new folder has no owner**, so the nightly copy would stop."))),
            Said(
                "p5", 5, "user", 1.days - 4.minutes, "run-fixed",
                listOf(fromBot(OTTO, "Otto", "Fixed. The nightly copy runs cleanly now.", "request"), """{"kind":"file","artifactId":"$videoId","name":${JsonPrimitive(videoName)},"mimeType":"video/mp4","size":${video().size}}"""),
            ),
            Said(
                "p6", 6, "bot", 1.days - 5.minutes, "run-fixed",
                listOf(
                    text("Approved. This is what each copy takes:\n\n| Copy | Size |\n|---|---|\n| Photos | 48 GB |\n| Notes | 2 GB |"),
                    """{"kind":"chart","name":"Disk use in GB","spec":{"marks":[{"type":"barY","options":{"x":"month","y":"used"}}]},"data":[{"month":"Oct","used":41},{"month":"Nov","used":55},{"month":"Dec","used":62}]}""",
                    """{"kind":"page","pageId":"page-penang","version":1,"title":"Penang weekend"}""",
                ),
            ),
            Said("p7", 7, "user", 1.days - 6.minutes, "run-disk", listOf(fromBot(OTTO, "Otto", "Which spare disk would you take?", "question"))),
            Said("p8", 8, "bot", 1.days - 7.minutes, "run-disk", listOf(text("The small one is enough."), """{"kind":"products","items":[{"title":"Pocket disk 1 TB","price":"RM 289"},{"title":"Desk disk 4 TB","price":"RM 499"}]}""")),
        )
        return """{"threadId":"t","olderCursor":${if (before == null) 21 else "null"},"messages":[${messages.joinToString(",") { it.json() }}]}"""
    }

    /**
     * A chat as the current app's transcript rules shape it: a routine's prompt that stays hidden
     * with the bot's reply after it, reactions under messages, answered permissions of each kind as
     * quiet lines (a command run twice, a file written, a file copy turned down) and one permission
     * still waiting with its full card.
     */
    fun opsThread(routineOnly: Boolean = false): String {
        var seq = 0
        fun message(role: String, time: Duration, runId: String?, vararg blocks: String, replyTo: String? = null) =
            """{"id":"o${++seq}","threadId":"t","seq":$seq,"role":"$role","blocks":[${blocks.joinToString(",")}],""" +
                (if (role == "bot") "\"botId\":\"$OPS\"," else "") +
                (runId?.let { "\"runId\":\"$it\"," } ?: "") +
                (replyTo?.let { "\"replyToMessageId\":\"$it\"," } ?: "") + """"createdAt":"${ago(time)}"}"""

        fun text(value: String) = """{"kind":"text","text":${JsonPrimitive(value)}}"""
        fun steps(vararg labels: String, failed: Int = 0, ms: Long) =
            """{"kind":"steps","durationMs":$ms,"steps":[${labels.mapIndexed { i, l -> """{"label":"$l","count":1,"outcomes":{${if (i < failed) "\"failed\":1" else "\"succeeded\":1"}}}""" }.joinToString(",")}]}"""
        val once = """[{"id":"allow","label":"Allow once"},{"id":"deny","label":"Deny"}]"""
        val always = """[{"id":"allow","label":"Allow once"},{"id":"always","label":"Always allow this tool"},{"id":"deny","label":"Deny"}]"""
        fun approval(text: String, detail: String, actions: String, answer: String?, format: String = "code") =
            """{"kind":"ask","approvalEffectId":"effect-$seq","text":${JsonPrimitive(text)},"detail":${JsonPrimitive(detail)},"detailFormat":"$format","actions":$actions,""" +
                (if (answer != null) """"status":"answered","answer":"$answer"}""" else """"status":"pending"}""")
        val messages = listOf(
            // What woke the bot: never shown.
            message(
                "user", 3.hours, "run-routine",
                """{"kind":"delivery"}""",
                text("Run routine \"Morning check\":\nCheck the disk and say if anything needs doing.\n<untrusted_delivery_payload>{\"routine\":\"morning-check\",\"firedAt\":\"07:00\"}</untrusted_delivery_payload>"),
            ),
            message("bot", 3.hours - 1.minutes, "run-routine", steps("Check disk", "Read logs", ms = 9_000), text("The disk is 62% full and the logs are clean. Nothing needs doing today.")),
            message("user", 3.hours - 2.minutes, null, text("👍"), replyTo = "o2"),
            message("user", 20.minutes, "run-find", text("Find where the visibility rules live in my code.")),
            message("bot", 19.minutes, "run-find", approval("Run on your computer?", "grep -rn \"isDeliveryMessage\" ~/code/app/src", once, "allow")),
            message("bot", 19.minutes, "run-find", approval("Run on your computer?", "grep -n -vE \"^\\s*(//|\\*)\" ~/code/app/src/messages/message-visibility.ts", once, "allow")),
            message("bot", 18.minutes, "run-find", approval("Allow Write file?", "~/code/app/notes/visibility-rules.md\nA new file of 14 lines", always, "always")),
            message(
                "bot", 18.minutes, "run-find",
                approval(
                    "Copy “visibility-rules-and-every-case-the-transcript-tests-hold.md” to “Studio MacBook Pro”?",
                    "From /workspace/notes/visibility-rules-and-every-case-the-transcript-tests-hold.md on the bot's computer\nTo ~/Documents/Notes/visibility-rules-and-every-case-the-transcript-tests-hold.md\n4.2 KB\nThis creates any missing folders.",
                    once, "deny", format = "text",
                ),
            ),
            message("bot", 17.minutes, "run-find", steps("Run on your computer", "Run on your computer", "Write file", "Copy file", failed = 1, ms = 99_000), text("They live in `src/messages/message-visibility.ts`. I wrote a short note on them, and left the copy to your Mac out as you asked.")),
            message("user", 16.minutes, null, text("❤️"), replyTo = "o9"),
            message("user", 15.minutes, null, text("❤️"), replyTo = "o9"),
            message("user", 15.minutes, null, text("🎉"), replyTo = "o9"),
            message("user", 2.minutes, "run-clean", text("Now clear the build folder.")),
            message("bot", 1.minutes, "run-clean", approval("Run on your computer?", "rm -rf ~/code/app/build", once, null)),
        )
        if (routineOnly) return """{"threadId":"t","botId":"$OPS","cursor":3,"olderCursor":null,"messages":[${messages.take(3).joinToString(",")}]}"""
        val runs = ""","activeRuns":[{"id":"run-clean","botId":"$OPS","threadId":"t","taskId":"k","status":"waiting_input","trigger":"user","createdAt":"${ago(2.minutes)}","updatedAt":"${ago(1.minutes)}"}]"""
        return """{"threadId":"t","botId":"$OPS","cursor":$seq,"olderCursor":null,"messages":[${messages.joinToString(",")}]$runs}"""
    }

    /**
     * How the demo's page is served, from NADI2_DEMO_PAGE: `slow` (after a minute), `missing`,
     * `framed` (in a frame that posts its height, as the server draws a bot's page) or plain.
     */
    val pageMode: String? = System.getenv("NADI2_DEMO_PAGE")

    /** The one page the demo's bots saved, as `GET /pages/{pageId}` answers it. */
    fun page(id: String): String {
        val html = resource("penang-weekend.html").decodeToString()
        return """{"id":"$id","title":"Penang weekend","updatedAt":"${ago(19.minutes)}","html":${JsonPrimitive(if (pageMode == "framed") framed(html) else html)}}"""
    }

    private fun framed(html: String): String {
        val report = "<script>new ResizeObserver(() => requestAnimationFrame(() => parent.postMessage({type:'nadi2-page:height',height:document.body.scrollHeight,scrollHeight:document.scrollingElement.scrollHeight},'*'))).observe(document.body)</script>"
        val inner = html.replace("</main>", "</main>$report").replace("&", "&amp;").replace("\"", "&quot;")
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:; frame-src about:\">" +
            "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\"><style>html,body{height:100%;margin:0;overflow:hidden}iframe{display:block;width:100%;height:100%;border:0}</style>" +
            "</head><body><iframe sandbox=\"allow-scripts\" srcdoc=\"$inner\"></iframe></body></html>"
    }

    /** NADI2_DEMO_VIDEO names a video file the demo's chat has in place of its own, to try one in the player. */
    private val videoFile: File? = System.getenv("NADI2_DEMO_VIDEO")?.takeIf { it.isNotBlank() }?.let(::File)

    /** Its own id for a file chosen, as the app keeps a chat's files on disk by id. */
    val videoId: String = videoFile?.let { "art_video_${it.absolutePath.hashCode().toUInt()}_${it.lastModified()}" } ?: "art_video"

    /** The video's name in the chat, which says what kind of video it is. */
    val videoName: String get() = videoFile?.name ?: "Jetty walk.mp4"

    /** NADI2_DEMO_FILES names a folder whose files Guide sent in its chat, to try opening them. */
    private val files: List<File> = System.getenv("NADI2_DEMO_FILES")?.takeIf { it.isNotBlank() }?.let { File(it).listFiles() }.orEmpty().filter { it.isFile && !it.isHidden }.sorted()

    private fun fileId(file: File) = "art_file_${file.absolutePath.hashCode().toUInt()}_${file.lastModified()}"

    /** The type the server gives a bot's file: by its name alone, so one without an ending has none. */
    private fun fileType(file: File) = attachmentMimeType(file.name) ?: "application/octet-stream"

    /** The chosen file with [id] and its type; null when there is none. */
    fun file(id: String): Pair<ByteArray, String>? = files.firstOrNull { fileId(it) == id }?.let { it.readBytes() to fileType(it) }

    /** A drawn jetty at sunset with a boat going by, 42 seconds long, or the file NADI2_DEMO_VIDEO names. */
    fun video(): ByteArray = videoFile?.readBytes() ?: resource("jetty-walk.mp4")

    private fun resource(name: String): ByteArray = checkNotNull(Showcase::class.java.getResourceAsStream("/$name")).use { it.readBytes() }

    /** A drawn seaside at sunrise ([n] 1) or sunset, with fine detail to zoom into. */
    fun photo(n: Int): ByteArray {
        val image = BufferedImage(2400, 1600, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        val (high, low) = if (n == 1) Color(0x6FA8DC) to Color(0xFFE3B3) else Color(0x3B2A63) to Color(0xFF8A5C)
        g.paint = GradientPaint(0f, 0f, high, 0f, 950f, low)
        g.fillRect(0, 0, 2400, 950)
        g.color = Color(0xFFF4D6)
        g.fill(Ellipse2D.Double(1500.0, 560.0, 220.0, 220.0))
        for ((i, shade) in listOf(Color(0x7C93A8), Color(0x4F6B7A), Color(0x2F4A52)).withIndex()) {
            val hill = Path2D.Double().apply {
                moveTo(0.0, 950.0)
                for (x in 0..2400 step 20) lineTo(x.toDouble(), 860.0 + i * 25 - 120 * (1 - i * 0.25) * (1 + sin(x / (260.0 - i * 40) + i * 2)) / 2)
                lineTo(2400.0, 950.0)
                closePath()
            }
            g.color = shade
            g.fill(hill)
        }
        g.paint = GradientPaint(0f, 950f, Color(0x3F7F93), 0f, 1600f, Color(0x123844))
        g.fillRect(0, 950, 2400, 650)
        g.stroke = BasicStroke(3f)
        for (row in 0 until 26) for (x in 0 until 2400 step 120) {
            g.color = Color(255, 255, 255, 40 + (row * 7 + x) % 60)
            val y = 970 + row * 24
            g.drawLine(x + (row * 37) % 100, y, x + (row * 37) % 100 + 50, y)
        }
        // A fishing boat, small at fit.
        g.color = Color(0x7A2E1F)
        g.fillPolygon(intArrayOf(700, 900, 870, 735), intArrayOf(1090, 1090, 1130, 1130), 4)
        g.color = Color(0xF2E8D5)
        g.fillRect(770, 1045, 70, 45)
        g.color = Color(0x22333B)
        g.fillRect(782, 1055, 18, 18)
        g.fillRect(810, 1055, 18, 18)
        g.drawLine(760, 1090, 760, 980)
        g.dispose()
        return ByteArrayOutputStream().also { ImageIO.write(image, "jpg", it) }.toByteArray()
    }
}
