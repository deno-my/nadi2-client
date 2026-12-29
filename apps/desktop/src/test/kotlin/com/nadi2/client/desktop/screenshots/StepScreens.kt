package com.nadi2.client.desktop.screenshots

import com.nadi2.client.desktop.fake.FakeBots
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Clock

/**
 * A chat whose reply used tools, as the server sends it: saved with its results, or ([running])
 * still being written, where the steps so far come in a stand-in message, with how they ended when the
 * server says [results]. [open] presses the folded line.
 */
internal class StepScreen(val running: Boolean, val open: Boolean, val results: Boolean = false) {
    /** The start of the folded line, to press. */
    val line: String get() = if (running && !results) "4 steps" else "5 steps"

    fun json(): String {
        val now = Clock.System.now()
        fun message(id: String, seq: Int, role: String, blocks: String) =
            """{"id":"$id","threadId":"t","seq":$seq,"role":"$role","botId":"${FakeBots.TRAVEL}","runId":"r","createdAt":"$now","blocks":[$blocks]}"""
        val asked = message("s1", 1, "user", """{"kind":"text","text":"Find a quiet hotel in Penang for two nights, and save a shortlist."}""")
        val reply = if (running) {
            message("progress:r", 8, "bot", """{"kind":"steps","steps":[${if (results) ENDED_STEPS else LIVE_STEPS}]},{"kind":"progress","shown":true,"text":${JsonPrimitive(LIVE_TEXT)}}""")
        } else {
            message("s2", 2, "bot", """{"kind":"steps","durationMs":12040,"steps":[$DONE_STEPS]},{"kind":"text","text":${JsonPrimitive(DONE_TEXT)}}""")
        }
        val run = if (running) {
            """{"id":"r","userId":"u1","botId":"${FakeBots.TRAVEL}","threadId":"t","taskId":"k","status":"running","trigger":"user","createdAt":"$now"}"""
        } else {
            ""
        }
        return """{"threadId":"t","botId":"${FakeBots.TRAVEL}","cursor":9,"olderCursor":null,"messages":[$asked,$reply],"activeRuns":[$run]}"""
    }
}

private const val LIVE_STEPS = """{"label":"Web search","count":1},{"label":"Web fetch","count":2},{"label":"Browser navigate","count":1}"""
private const val ENDED_STEPS = """{"label":"Web search","count":1,"outcomes":{"succeeded":1}},{"label":"Web fetch","count":2,"outcomes":{"succeeded":2}},""" +
    """{"label":"Browser navigate","count":1,"outcomes":{"failed":1}},{"label":"Save page","count":1}"""
private const val DONE_STEPS = """{"label":"Web search","count":1,"outcomes":{"succeeded":1}},{"label":"Web fetch","count":2,"outcomes":{"succeeded":2}},""" +
    """{"label":"Browser navigate","count":1,"outcomes":{"failed":1}},{"label":"Save page","count":1,"outcomes":{"succeeded":1}}"""
private const val LIVE_TEXT = "I found three quiet places so far. Two are in George Town and one is by the sea. I am checking one more booking site, then I will"
private val DONE_TEXT = """I found three quiet places:

- **Hotel A**, RM 280 a night, near the gardens
- **Hotel B**, RM 320 a night, on a side street
- **Hotel C**, RM 350 a night, by the sea

One booking site did not open, so I left it out. The shortlist is saved as a page."""

/** Named as the mockups are, after "steps-". */
internal val STEP_SCREENS = mapOf(
    "steps-1-folded" to StepScreen(running = false, open = false),
    "steps-2-open" to StepScreen(running = false, open = true),
    "steps-3-running-folded" to StepScreen(running = true, open = false),
    "steps-4-running-open" to StepScreen(running = true, open = true),
    "steps-5-opened-mid-run-folded" to StepScreen(running = true, open = false, results = true),
    "steps-6-opened-mid-run-open" to StepScreen(running = true, open = true, results = true),
)
