package com.nadi2.client.desktop.fake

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

    val threads = setOf(PLANNER, FakeBots.TRAVEL)

    private fun ago(time: Duration) = (Clock.System.now() - time).toString()

    private fun bot(id: String, name: String, color: String, preview: String, time: Duration, status: String = "idle", extra: String = "") =
        """{"id":"$id","spaceId":"personal","name":"$name","title":"","color":"$color","notifyOnFinish":false,"pinned":false,"sectionId":null,
            "unread":false,"parentBotId":null,"preview":"$preview","status":"$status",$extra"updatedAt":"${ago(time)}"}"""

    fun bots() = listOf(
        bot(PLANNER, "Planner", "#00C972::shape_3", "", 2.minutes, status = "running"),
        bot(SCOUT, "Scout", "#FF2D55::shape_6", "Two flats match your list.", 3.hours),
        bot(GUIDE, "Guide", "#2A92FE", "Ask me how anything works.", 40.days, extra = "\"avatarSet\":\"nadi2\","),
    )

    fun thread(botId: String): String {
        var seq = 0
        fun message(role: String, time: Duration, vararg blocks: String) =
            """{"id":"s${++seq}","threadId":"t","seq":$seq,"role":"$role","blocks":[${blocks.joinToString(",")}],""" +
                (if (role == "bot") "\"botId\":\"$botId\"," else "") + """"createdAt":"${ago(time)}"}"""

        fun text(value: String) = """{"kind":"text","text":${JsonPrimitive(value)}}"""
        fun photo(n: Int, name: String) = """{"kind":"image","artifactId":"art_$n","name":"$name","mimeType":"image/jpeg"}"""
        val messages = if (botId == PLANNER) {
            listOf(message("user", 4.minutes, text("Plan my week around the two deadlines, please.")))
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
        }
        val runs = if (botId == PLANNER) ""","activeRuns":[{"id":"run-planner","botId":"$PLANNER","threadId":"t","taskId":"k","status":"running","trigger":"user","createdAt":"${ago(3.minutes)}","updatedAt":"${ago(3.minutes)}"}]""" else ""
        return """{"threadId":"t","botId":"$botId","cursor":$seq,"olderCursor":null,"messages":[${messages.joinToString(",")}]$runs}"""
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
