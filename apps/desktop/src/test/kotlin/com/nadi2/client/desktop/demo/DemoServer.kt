package com.nadi2.client.desktop.demo

import com.nadi2.client.desktop.fake.FakeAccount
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.desktop.fake.FakeCredit
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.desktop.fake.FakePeers
import com.nadi2.client.desktop.fake.NO_MESSAGES
import com.nadi2.client.desktop.fake.Showcase
import com.nadi2.client.desktop.screenshots.FIRST_QUESTION
import com.nadi2.client.desktop.screenshots.LONG_CHAT
import com.nadi2.client.desktop.screenshots.LONG_QUESTION
import com.nadi2.client.desktop.screenshots.RICH_CHAT
import com.nadi2.client.desktop.screenshots.SECRET_SCREENS
import com.nadi2.client.desktop.screenshots.TWO_BOTS
import com.nadi2.client.desktop.screenshots.TWO_BOTS_PICTURE
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.parseQueryString
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.runBlocking
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.Executors

/**
 * [FakeNadi2Server] on a port of this computer, for an app that runs outside this process, such as
 * the one in the iPhone simulator. Any email and any password but "wrong" sign in.
 *
 * `curl -X POST '127.0.0.1:3199/demo?account=new'` changes the account: `account` is `new` or
 * `usual`, `verified`, `paid`, `verifyFirst` and `firstBotFails` are `true` or `false`, and `zone` is a time zone.
 *
 * `plan` is `paid`, `trial`, `free`, `ended` or `member` (who does not manage billing), each with credit, and
 * `thread=long` opens every chat with more than fits the screen and `thread=cards` with a long question and a permission that wait, and `thread=rich` with a table, pictures, a chart and other wide things, until `thread=usual`.
 * `thread=command`, `apikey`, `login-card`, `code`, `payment-card` or `contact` ends every chat with that request; the value sent is not kept or printed, only how long it was. `answers=fail` refuses it, until `answers=take`.
 *
 * `peers=none` leaves what two bots said to each other empty, `peers=fail` refuses it and `peers=slow` takes a minute. `peers=long` makes it several pages,
 * of which `peers=older-fail` refuses and `peers=older-slow` delays all but the newest, until `peers=usual`.
 * `peers=picture` opens every chat with a line to Researcher, who answered with a picture, until `peers=usual&thread=usual`.
 *
 * `ask=Hello&bot=<id>` has that bot answer in its chat, open in the app, `routine=<name>` as a routine's run, and `pace=2500` has each thing it does first take that many milliseconds.
 *
 * `writes=between` has a bot write the start of its reply between two of its tools, until `writes=last`.
 *
 * `quotes=drop` has the server find no quoted passage in its message, until `quotes=find`, and
 * `uploads=hold` keeps every upload from ending, until `uploads=take`.
 *
 * `alert=help&bot=<id>&space=<id>&title=Writer&body=Which%20one%3F` sends an alert about a chat, and
 * `organizations=true` puts the spaces in two organizations. `organization=true` has one with people, invitations and models.
 *
 * `phone=pictures` serves only the bots of the approved widget pictures, `phone=busy` puts one more of them to work, until `phone=usual`,
 * and `device=event`, `events` (a month), `day` (one day of events), `reminder` or `reminders` has the bot of the open chat ask that of the phone's Calendar or Reminders.
 *
 * NADI2_DEMO_FILES names a folder whose files Guide sent in its chat, to try opening them.
 *
 * Dev only, like [main] of the demo. Run: `./gradlew :apps:desktop:runDemoServer`
 */
fun main() {
    val port = System.getenv("NADI2_DEMO_PORT")?.toIntOrNull() ?: 3199
    val fake = FakeNadi2Server(showcase = true)
    fake.heartbeats = true
    val client = HttpClient(fake.engine()) { expectSuccess = false }
    // Nobody but this computer can reach it.
    val http = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0)
    http.executor = Executors.newCachedThreadPool()
    http.createContext("/") { exchange ->
        runCatching {
            exchange.use { if (it.requestURI.path == "/demo") change(fake, it) else runBlocking { pass(client, it) } }
        }
    }
    http.start()
    println("Nadi Bot demo server: http://127.0.0.1:$port, made-up data only.")
}

private fun change(fake: FakeNadi2Server, exchange: HttpExchange) {
    val asked = parseQueryString(exchange.requestURI.rawQuery.orEmpty())
    when (asked["account"]) {
        "new" -> {
            fake.account = FakeAccount.new()
            fake.thread = FIRST_QUESTION.json()
        }
        "usual" -> {
            fake.account = FakeAccount()
            fake.thread = null
        }
    }
    fun flag(name: String, set: (Boolean) -> Unit) = asked[name]?.toBooleanStrictOrNull()?.let(set)
    flag("verified") { fake.account.verified = it }
    flag("paid") { fake.account.paid = it }
    flag("verifyFirst") { fake.account.verifyFirst = it }
    flag("firstBotFails") { fake.account.firstBotFails = it }
    asked["plan"]?.let { fake.account.planWithCredit = FakeCredit.planIn(it) }
    asked["thread"]?.let {
        fake.thread = if (it == "long") LONG_CHAT else if (it == "cards") LONG_QUESTION.json() else if (it == "rich") RICH_CHAT.json() else SECRET_SCREENS[it]?.json()
        fake.oneThread = fake.thread != null
    }
    asked["peers"]?.let {
        fake.peerHistoryFails = it.endsWith("fail")
        fake.peerHistorySlow = it.endsWith("slow")
        fake.peerOlderOnly = it.startsWith("older-")
        fake.peerHistory = if (it == "none") NO_MESSAGES else if (it == "long" || fake.peerOlderOnly) FakePeers.long(Showcase.OTTO, "Otto") else null
        fake.chatFiles.shown = it == "picture"
        if (it == "picture") {
            fake.thread = TWO_BOTS
            fake.oneThread = true
            fake.peerHistory = TWO_BOTS_PICTURE
        }
    }
    asked["answers"]?.let { fake.refusesAnswers = it == "fail" }
    asked["quotes"]?.let { fake.findsQuotes = it != "drop" }
    asked["uploads"]?.let { fake.holdsUploads = it == "hold" }
    asked["zone"]?.let { fake.account.timeZone = it }
    flag("organizations") { fake.account.twoOrganizations = it }
    flag("organization") { fake.organization.shown = it }
    asked["pace"]?.toLongOrNull()?.let { fake.workPace = it }
    asked["writes"]?.let { fake.writesBetween = it == "between" }
    asked["ask"]?.let { fake.ask(it, asked["bot"].orEmpty(), asked["routine"]) }
    asked["alert"]?.let { kind -> runBlocking { fake.alert(kind, asked["title"] ?: "Writer", asked["body"] ?: "Done.", asked["bot"].orEmpty(), asked["space"] ?: "personal") } }
    asked["phone"]?.let {
        if (it == "usual") fake.phone.bots = null else fake.phone.asPictured()
        if (it == "busy") fake.phone.bots = fake.phone.bots.orEmpty() + (FakeBots.RESEARCHER to ("running" to "Reading 4 sources"))
        runBlocking { fake.rosterChanged() }
    }
    asked["device"]?.let { runBlocking { fake.askPhone(it) } }
    exchange.sendResponseHeaders(204, -1)
}

private suspend fun pass(client: HttpClient, exchange: HttpExchange) {
    val body = exchange.requestBody.readBytes()
    client.prepareRequest("https://example.test${exchange.requestURI}") {
        method = HttpMethod.parse(exchange.requestMethod)
        for ((name, values) in exchange.requestHeaders) if (name !in NOT_PASSED) values.forEach { headers.append(name, it) }
        if (body.isNotEmpty()) {
            exchange.requestHeaders.getFirst(HttpHeaders.ContentType)?.let { contentType(io.ktor.http.ContentType.parse(it)) }
            setBody(body)
        }
    }.execute { answer ->
        answer.headers[HttpHeaders.ContentType]?.let { exchange.responseHeaders.add(HttpHeaders.ContentType, it) }
        exchange.sendResponseHeaders(answer.status.value, 0)
        val channel = answer.bodyAsChannel()
        val piece = ByteArray(16 * 1024)
        while (true) {
            val read = channel.readAvailable(piece)
            if (read < 0) break
            exchange.responseBody.write(piece, 0, read)
            exchange.responseBody.flush()
        }
    }
}

/** What the HTTP client writes by itself. */
private val NOT_PASSED = setOf("Content-type", "Content-length", "Host", "Connection", "Accept-encoding", "Transfer-encoding")
