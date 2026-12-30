package com.nadi2.client.desktop.screenshots

import androidx.compose.ui.ImageComposeScene
import com.nadi2.client.desktop.fake.FakeBots
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlinx.serialization.json.JsonPrimitive

/** A picture of a finished call in the travel bot's chat, which answers with [thread]. */
internal class CallCardShot(val name: String, val thread: String, val malay: Boolean, val interact: (ImageComposeScene) -> Unit)

/** The card of a call the person made: closed, open, in Malay, and with a page and a permission that came of it under it. */
internal fun callCardShots(press: (ImageComposeScene, String) -> Unit): List<CallCardShot> = listOf(false, true).flatMap { malay ->
    val tail = if (malay) "-malay" else ""
    listOf(
        CallCardShot("call-card-closed$tail", callThread(malay), malay) {},
        CallCardShot("call-card-open$tail", callThread(malay, before = 1), malay) { press(it, if (malay) "Panggilan telefon" else "Phone call") },
    )
} + CallCardShot("call-card-made", callThread(malay = false, before = 1, made = true), malay = false) { it.settle(millis = 2_000) }

internal fun callThread(malay: Boolean, before: Int = 3, made: Boolean = false): String {
    fun say(en: String, ms: String) = """{"kind":"text","text":${JsonPrimitive(if (malay) ms else en)}}"""
    val now = Clock.System.now()
    val typed = listOf(
        "user" to say("Put the plan on a page.", "Letakkan rancangan itu pada satu halaman."),
        "bot" to say("The page is ready. I can change the times if you like.", "Halaman sudah siap. Saya boleh ubah masanya jika anda mahu."),
        "user" to say("I will call you to talk about Sunday.", "Saya telefon sekejap untuk bincang hari Ahad."),
    ).takeLast(before)
    val page = if (made) """,{"kind":"page","pageId":"page-penang","title":"Penang weekend","version":1}""" else ""
    val ask = if (made) """,{"kind":"ask","approvalEffectId":"e","text":"Allow Gmail send email → aina@example.com?","detail":"Hi Aina, the bus is now at 9:30.","status":"answered","answer":"allow","actions":[{"id":"allow","label":"Allow once"},{"id":"deny","label":"Deny"}]}""" else ""
    val call = listOf(
        "user" to say("Can we leave the hotel later on Sunday?", "Boleh kita keluar dari hotel lewat sikit hari Ahad?"),
        "bot" to say("Yes. Check out is at noon, so the beach still fits. I will move the bus to 9:30.", "Boleh. Daftar keluar pukul 12, jadi pantai masih sempat. Saya alihkan bas ke 9:30.") + page,
        "user" to say("Good. Tell Aina about the new time.", "Bagus. Beritahu Aina tentang masa baharu itu."),
        "bot" to say("Done. I sent Aina the new time.", "Siap. Saya sudah hantar masa baharu kepada Aina.") + ask,
        "bot" to """{"kind":"voice_call","callId":"c1","title":"","farewell":"","durationSeconds":252}""",
    )
    val all = typed.map { it to "" } + call.map { it to "\"callId\":\"c1\"," }
    val messages = all.mapIndexed { i, (said, extra) ->
        """{"id":"r$i","threadId":"t","seq":${i + 1},"role":"${said.first}",$extra"blocks":[${said.second}],""" +
            (if (said.first == "bot") "\"botId\":\"${FakeBots.TRAVEL}\"," else "") + """"createdAt":"${now - (all.size - i).minutes}"}"""
    }
    return """{"threadId":"t","botId":"${FakeBots.TRAVEL}","cursor":${messages.size},"olderCursor":null,"messages":[${messages.joinToString(",")}]}"""
}
