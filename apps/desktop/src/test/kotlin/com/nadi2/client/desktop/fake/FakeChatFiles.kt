package com.nadi2.client.desktop.fake

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/**
 * What the chat and file screens ask for beyond the demo's own answers: pinned pages, a poster to
 * mark, more files, team chats with what waits in them, and what a bot suggests to remember. The
 * plain answers of [FakeNadi2Server] stay until [shown] is on. Every name in it is made up.
 */
class FakeChatFiles {
    @Volatile
    var shown = false

    /** Two Slack channels a bot takes part in, one with something waiting. */
    @Volatile
    var teamChats = false

    /** In Malay, where a person or a bot wrote the words. */
    @Volatile
    var malay = false

    fun reset() {
        shown = false
        teamChats = false
        malay = false
    }

    private fun say(en: String, ms: String) = if (malay) ms else en

    /** The JSON answer below `/api/app/`, or null for a path that is not one of these. */
    fun answer(path: String, post: Boolean): String? = if (!shown) null else when {
        path == "sidebar-pins" -> PINS.joinToString(",", "[", "]") { (id, title) -> """{"id":"pin-$id","kind":"page","page":{"id":"$id","title":"$title","botId":"${FakeBots.TRAVEL}","groupId":null}}""" }
        path == "artifacts" -> artifacts()
        path == "apps/catalog" && teamChats -> """{"categories":[{"id":"productivity","name":"${say("Productivity", "Produktiviti")}"}],"apps":[{"id":"notion","name":"Notion","category":"productivity","line":"${say("Docs, wikis and databases", "Dokumen, wiki dan pangkalan data")}","about":"","abilities":[],"keywords":[],"connect":"sign_in"}]}"""
        path == "channels" -> """{"channels":[{"provider":"slack","name":"Slack","logo":null,"linked":true,"connect":"workspace","directMessages":false}],
            "workspaces":[{"id":"w1","provider":"slack","name":"Example Bakery","botId":"${FakeBots.WRITER}","botName":"Writer","bots":[$BOTS],"directMessages":false}],"links":[],"linkableBots":[],"workspaceBots":[]}"""
        path.endsWith("/bots") && path.startsWith("channels/conversations/") -> "[$BOTS]"
        path == "channels/conversations/launch/asks" -> asks("#launch", """{"kind":"ask","text":"${say("Post the opening hours for Deepavali now?", "Siarkan waktu buka untuk Deepavali sekarang?")}","detail":"${say("Open 8 AM to 2 PM on Sunday.", "Buka 8 PG hingga 2 PTG pada hari Ahad.")}","status":"pending",
            "actions":[{"id":"a","label":"${say("Yes, post it", "Ya, siarkan")}"},{"id":"b","label":"${say("Wait until tomorrow", "Tunggu hingga esok")}"}]}""",
            """{"kind":"ask","text":"Allow Gmail send email \u2192 orders@example.com?","approvalEffectId":"e","status":"pending","detail":"To: orders@example.com\nSubject: Flour for next week\nBody: Hi, please add 20 kg of bread flour.",
            "actions":[{"id":"allow","label":"Allow once"},{"id":"always","label":"Always allow this tool"},{"id":"deny","label":"Deny"}]}""")
        path.startsWith("channels/conversations/") && path.endsWith("/asks") -> asks("#orders")
        path.endsWith("/memory-suggestions") -> """{"canReview":true,"suggestions":[
            {"id":"s1","content":"${say("The bakery closes at 2 PM on public holidays.", "Kedai roti tutup pada 2 PTG semasa cuti umum.")}","mine":true,"createdAt":"2026-12-24T01:00:00.000Z"},
            {"id":"s2","content":"${say("Farid orders the flour, always on a Thursday.", "Farid memesan tepung, sentiasa pada hari Khamis.")}","mine":false,"createdAt":"2026-12-24T02:00:00.000Z"}]}"""
        post && (path == "thread/skip-image" || path == "artifacts/remove") -> """{"ok":true,"readOnlyIds":[]}"""
        else -> null
    }

    /** The poster or the photo below `/api/app/files/`. */
    fun picture(id: String): ByteArray? = if (!shown) null else when (id) {
        POSTER -> poster
        PHOTO -> photo
        ICON -> icon
        BANNER -> banner
        LARGE -> large
        else -> null
    }

    /** [spaces] with the team chats of the Space that shows, and how its bots answer them. */
    fun spaces(spaces: String): String = if (!shown) spaces else if (!teamChats) spaces.replaceFirst(""""isDefault":true""", """"isDefault":true,"hasGuests":true""") else spaces.replaceFirst(
        """"bots":[],"groups":[],"externalConversations":[]""",
        """"bots":[],"groups":[],"externalConversations":[${conversation("launch", "#launch", """[{"id":"u1","name":"Deploys"},{"id":"u2","name":"Order form"}]""", """{"u2":{"name":"Order form","mode":"rollup","rollupHours":6}}""")},${conversation("orders", "#orders", "[]", "{}")}]""",
    ).replaceFirst(""""isDefault":true""", """"isDefault":true,"hasGuests":true""")

    private fun conversation(id: String, name: String, senders: String, policies: String) =
        """{"id":"$id","spaceId":"personal","botId":"${FakeBots.WRITER}","provider":"slack","connected":${id == "launch"},"owned":true,"displayName":"$name","participantNames":["Aina","Farid","Mei Ling"],
            "teamChatAmbientEnabled":false,"teamChatRules":null,"automatedSenderPolicies":$policies,"automatedSenders":$senders,"threadId":"t-$id","preview":"","unread":false,"updatedAt":"2026-12-20T10:00:00.000Z"}"""

    private fun asks(title: String, vararg blocks: String) = """{"title":"$title","messages":[${blocks.withIndex().joinToString(",") { (n, block) ->
        """{"id":"q$n","threadId":"t-launch","seq":${n + 1},"role":"bot","botId":"${FakeBots.WRITER}","runId":"r$n","createdAt":"2026-12-24T0$n:10:00.000Z","blocks":[$block]}"""
    }}]}"""

    private fun artifacts(): String {
        val made = java.time.Instant.now()
        return FILES.mapIndexed { n, (id, name, type) ->
            """{"id":"$id","botId":"${if (n % 2 == 0) FakeBots.TRAVEL else FakeBots.WRITER}","name":"$name","mimeType":"$type","size":${84_000 + n * 23_500},"version":1,"createdAt":"${made.minusSeconds(900L + n * 5_400)}","versionCount":1,"latestId":"$id"}"""
        }.joinToString(",", """{"items":[""", """],"nextCursor":null}""")
    }

    companion object {
        const val POSTER = "poster-penang"
        const val PHOTO = "photo-jetty"

        /** 64 by 64 and partly see-through, 300 by 120, and 2400 by 1600. */
        const val ICON = "small-icon"
        const val BANNER = "small-banner"
        const val LARGE = "large-photo"

        private const val BOTS = """{"id":"${FakeBots.WRITER}","name":"Writer"},{"id":"${FakeBots.RESEARCHER}","name":"Researcher"}"""
        private val PINS = listOf("page-penang" to "Penang weekend", "page-week" to "Weekly plan", "page-kitchen" to "Kitchen plan and costs")
        private val FILES = listOf(
            Triple(POSTER, "Penang poster.png", "image/png"), Triple("f2", "Meeting notes.txt", "text/plain"), Triple(PHOTO, "Jetty.png", "image/png"),
            Triple("f4", "Trip budget.pdf", "application/pdf"), Triple("f5", "Ferry times.csv", "text/csv"), Triple("f6", "Price list.pdf", "application/pdf"),
        )

        private fun png(width: Int, height: Int, type: Int = BufferedImage.TYPE_INT_RGB, draw: Graphics2D.() -> Unit): ByteArray {
            val image = BufferedImage(width, height, type)
            image.createGraphics().apply {
                setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
                draw()
                dispose()
            }
            return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
        }

        /** A jetty at sunset, filling [width] by [height]. */
        private fun Graphics2D.jetty(width: Int, height: Int) {
            val scale = maxOf(width / 960.0, height / 540.0)
            val before = transform
            translate((width - 960 * scale) / 2, (height - 540 * scale) / 2)
            scale(scale, scale)
            paint = GradientPaint(0f, 0f, Color(0x3D5A8A), 0f, 324f, Color(0xF0B27E))
            fillRect(0, 0, 960, 540)
            color = Color(0xFFE7BD)
            fill(Ellipse2D.Double(596.0, 246.0, 88.0, 88.0))
            color = Color(0x41576B)
            fill(Path2D.Double().apply { moveTo(0.0, 310.0); quadTo(180.0, 240.0, 360.0, 300.0); quadTo(540.0, 360.0, 720.0, 290.0); quadTo(860.0, 250.0, 960.0, 300.0); lineTo(960.0, 360.0); lineTo(0.0, 360.0); closePath() })
            paint = GradientPaint(0f, 340f, Color(0x5D7F97), 0f, 540f, Color(0x1B3645))
            fillRect(0, 340, 960, 200)
            color = Color(0x132530)
            fillRect(140, 352, 300, 10)
            for (x in listOf(160, 240, 320, 400)) fillRect(x, 362, 8, 70)
            fillRect(180, 308, 90, 44)
            fillPolygon(intArrayOf(172, 225, 278), intArrayOf(308, 280, 308), 3)
            color = Color(0x6B2A22)
            fillPolygon(intArrayOf(600, 710, 692, 618), intArrayOf(420, 420, 446, 446), 4)
            transform = before
        }

        private val photo by lazy { png(960, 540) { jetty(960, 540) } }

        private val large by lazy { png(2400, 1600) { jetty(2400, 1600) } }

        private val icon by lazy {
            png(64, 64, BufferedImage.TYPE_INT_ARGB) {
                color = Color(0x2A92FE)
                fill(Ellipse2D.Double(2.0, 2.0, 60.0, 60.0))
                color = Color.WHITE
                fillPolygon(intArrayOf(14, 50, 44, 20), intArrayOf(36, 36, 46, 46), 4)
                fillPolygon(intArrayOf(31, 31, 46), intArrayOf(14, 32, 32), 3)
            }
        }

        private val banner by lazy {
            png(300, 120) {
                color = Color(0xFFF4DC)
                fillRect(0, 0, 300, 120)
                color = Color(0x15803D)
                fillRect(0, 0, 8, 120)
                color = Color(0x1F2937)
                font = Font(Font.SANS_SERIF, Font.BOLD, 26)
                drawString("Ferry at 8:00 AM", 28, 56)
                font = Font(Font.SANS_SERIF, Font.PLAIN, 16)
                drawString("Butterworth to Penang", 28, 86)
            }
        }

        private val poster by lazy {
            png(900, 1200) {
                jetty(900, 1200)
                paint = GradientPaint(0f, 0f, Color(0x15, 0x2A, 0x40, 0x99), 0f, 540f, Color(0, 0, 0, 0))
                fillRect(0, 0, 900, 540)
                paint = GradientPaint(0f, 540f, Color(0, 0, 0, 0), 0f, 900f, Color(0x10, 0x1E, 0x2A, 0xB3))
                fillRect(0, 540, 900, 360)
                color = Color(0x10, 0x1E, 0x2A, 0xB3)
                fillRect(0, 900, 900, 300)
                stroke = BasicStroke(1f)
                color = Color.WHITE
                fun line(text: String, size: Int, y: Int, style: Int = Font.BOLD) {
                    font = Font(Font.SANS_SERIF, style, size)
                    drawString(text, 66, y)
                }
                line("Penang", 96, 160)
                line("weekend", 96, 265)
                line("19 and 20 December", 48, 1040)
                line("Ferry at 8:00 AM from Butterworth", 36, 1115, Font.PLAIN)
            }
        }
    }
}
