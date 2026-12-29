package com.nadi2.client.desktop.screenshots

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.PointChat
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.thread.ThreadStores
import com.nadi2.client.ui.pointask.AnswerPanel
import com.nadi2.client.ui.pointask.AnswerView
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.writeStringUtf8
import java.io.IOException
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/** The answer panel of Point and Ask beside what was asked about, over a made-up desktop. Its chat is the app's own, on a made-up server. */
internal fun pointAnswerShots(shot: (screen: String, malay: Boolean, interact: (ImageComposeScene) -> Unit, content: @Composable () -> Unit) -> Unit) {
    /** [comes] are the events after the question, and [more] is asked after them. */
    fun panel(name: String, comes: Talk.() -> Unit, more: String? = null, moreMalay: String? = more, then: (Talk.() -> Unit)? = null) {
        for (malay in listOf(false, true)) {
            var ask: () -> Unit = {}
            shot("point-answer-$name${if (malay) "-malay" else ""}", malay, { scene ->
                scene.settle(millis = 1_200)
                ask()
                scene.settle(millis = 1_200)
            }) {
                Desktop()
                val scope = rememberCoroutineScope()
                val panel = remember {
                    val bot = PointBot("shop", "Shop helper", "s", "#A97EFE")
                    val stores = ThreadStores(scope)
                    val talk = Talk(scope, malay, comes, then)
                    val chat = PointChat.of(stores, bot.id, MutableStateFlow(false)) { ThreadStore(talk.api, ChatTarget(botId = bot.id), it) }
                    chat.message().send(if (malay) "Kenapa ini naik begitu banyak?" else "Why did this go up so much?", listOf(row(3)))
                    AnswerPanel(scope, bot, chat, MutableStateFlow(listOf(bot, PointBot("b", "Accounts", "s"))), { null }, { null }, {}, {})
                }
                ask = {
                    (if (malay) moreMalay else more)?.let {
                        panel.writing.text.setTextAndPlaceCursorAtEnd(it)
                        panel.send()
                    }
                }
                AnswerView(panel, Modifier.offset(622.dp, 388.dp))
            }
        }
    }
    val answer: Talk.() -> Unit = {
        says(
            "It went from RM 640 to RM 1,310, so it more than doubled. Nothing else in the table moved like this. Two bills paid in one month would explain it. Check the dates on the last two bills.",
            "Ia naik dari RM 640 kepada RM 1,310, lebih dua kali ganda. Tiada yang lain dalam jadual berubah begini. Dua bil yang dibayar dalam sebulan boleh jadi sebabnya. Semak tarikh dua bil terakhir.",
        )
    }
    panel("working", { begins() })
    panel("writing", { begins(); writes("It went from RM 640 to RM 1,310, so it more than", "Ia naik dari RM 640 kepada RM 1,310, lebih") })
    panel("answered", answer)
    panel("long", {
        says(
            "It more than doubled. Here is what could explain it:\\n\\n1. **Two bills in one month.** November's bill was paid late.\\n2. **A new rate.** The power company raised it in December.\\n3. **More use.** The new oven runs all day.\\n\\n| Month | Cost |\\n|---|---|\\n| October | RM 655 |\\n| November | RM 640 |\\n| December | RM 1,310 |\\n\\nThe first is the most likely, as half of RM 1,310 is RM 655, the same as in October. Look at the dates on the last two bills to be sure.",
            "Ia naik lebih dua kali ganda. Ini yang mungkin sebabnya:\\n\\n1. **Dua bil dalam sebulan.** Bil November lewat dibayar.\\n2. **Kadar baharu.** Syarikat elektrik menaikkannya pada Disember.\\n3. **Lebih banyak guna.** Ketuhar baharu hidup sepanjang hari.\\n\\n| Bulan | Kos |\\n|---|---|\\n| Oktober | RM 655 |\\n| November | RM 640 |\\n| Disember | RM 1,310 |\\n\\nYang pertama paling mungkin, kerana separuh RM 1,310 ialah RM 655, sama seperti Oktober. Lihat tarikh dua bil terakhir untuk pastikan.",
        )
    })
    panel("follow-up", { says("It more than doubled, from RM 640 to RM 1,310.", "Ia naik lebih dua kali ganda, dari RM 640 kepada RM 1,310.") }, "And the rent?", "Sewa pula?") { says("The rent stayed the same, RM 3,500.", "Sewa tidak berubah, RM 3,500.") }
    panel("follow-up-failed", answer, "And the rent?", "Sewa pula?")
    panel("needs-permission", { begins(); needs("""{"kind":"ask","text":"${say("Open the electricity bill?", "Buka bil elektrik?")}","detail":"december-bill.pdf","approvalEffectId":"e","status":"pending","actions":[{"id":"allow","label":"Allow"},{"id":"deny","label":"Deny"}]}""") })
    panel("needs-secret", { begins(); needs("""{"kind":"ask","text":"${say("Password of the power company's site", "Kata laluan laman syarikat elektrik")}","input":"secret","purpose":"password","status":"pending"}""") })
    panel("needs-unknown", { begins(); waits() })
    panel("reply-failed", { begins(); fails() })
}

/** A made-up server with one chat. A message after the first is refused, unless there is [then] to answer it. */
internal class Talk(scope: CoroutineScope, private val malay: Boolean, comes: Talk.() -> Unit, then: (Talk.() -> Unit)?) {
    private val events = StringBuilder()
    private val stream = ByteChannel()
    private var seq = 10
    private var run = 0

    fun say(en: String, ms: String) = if (malay) ms else en

    private fun event(type: String, payload: String) {
        seq++
        events.append("event: message\ndata: {\"id\":\"e$seq\",\"spaceId\":\"s\",\"threadId\":\"t\",\"botId\":\"shop\",\"seq\":$seq,\"type\":\"$type\",\"runId\":\"r$run\",\"createdAt\":\"${Clock.System.now()}\",\"payload\":$payload}\n\n")
    }

    private fun message(block: String) = event("thread.message.created", """{"messageId":"m$seq","seq":${seq + 1},"role":"bot","blocks":[$block]}""")
    fun begins() = event("run.started", """{"trigger":"user"}""")
    fun writes(en: String, ms: String) = event("thread.progress", """{"delta":"${say(en, ms)}","streaming":true}""")
    fun waits() = event("run.waiting_input", "{}")
    fun fails() = event("run.failed", """{"error":"The model did not answer.","retryable":true}""")
    fun needs(card: String) {
        message(card)
        waits()
    }

    fun says(en: String, ms: String) {
        begins()
        message("""{"kind":"text","text":"${say(en, ms)}"}""")
        event("run.completed", "{}")
    }

    private val answers = ArrayDeque(listOfNotNull(comes, then))
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    val transport = AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = MockEngine { request ->
        when (request.url.encodedPath) {
            "/api/app/thread" -> respond("""{"threadId":"t","botId":"shop","cursor":1,"olderCursor":null,"messages":[],"activeRuns":[]}""", HttpStatusCode.OK, json)
            "/api/app/thread/events" -> respond(stream, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
            "/api/app/thread/send" -> {
                val answer = answers.removeFirstOrNull() ?: throw IOException("offline")
                val sent = Json.parseToJsonElement((request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()).jsonObject
                run++
                val at = seq + 1
                val picks = sent["pointSources"]?.jsonArray.orEmpty().map { JsonObject(it.jsonObject + ("kind" to JsonPrimitive("point_source"))) }
                val pictures = sent["artifactIds"]?.jsonArray.orEmpty().map { JsonObject(mapOf("kind" to JsonPrimitive("image"), "artifactId" to it, "name" to JsonPrimitive("screen-region.png"), "mimeType" to JsonPrimitive("image/png"))) }
                event("thread.message.created", """{"messageId":"m$at","seq":$at,"role":"user","blocks":${JsonArray(picks + pictures + JsonObject(mapOf("kind" to JsonPrimitive("text"), "text" to sent.getValue("text"))))}}""")
                answer()
                val news = events.toString()
                events.clear()
                scope.launch {
                    delay(100)
                    stream.writeStringUtf8(news)
                    stream.flush()
                }
                respond("""{"taskId":"t$run","runId":"r$run","seq":$at}""", HttpStatusCode.OK, json)
            }
            "/api/app/files" -> respond("""{"id":"art_1","name":"screen-region.png","mimeType":"image/png","size":3}""", HttpStatusCode.OK, json)
            else -> respond("""{"ok":true}""", HttpStatusCode.OK, json)
        }
    })
    val api = Nadi2AppApi(transport)
}
