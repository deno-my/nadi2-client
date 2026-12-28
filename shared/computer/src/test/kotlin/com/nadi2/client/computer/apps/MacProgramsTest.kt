package com.nadi2.client.computer.apps

import com.nadi2.client.computer.host.json
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assume.assumeTrue

/**
 * The programs that reach the Mac's apps, on made-up data alone. Skipped unless NADI2_MAC_APPS_DEMO names one
 * built with `./gradlew :shared:computer:buildMacAppsDemo`, which knows no other Messages than the test's and
 * sends nothing. The scripts for Notes and Mail run in macOS's own `osascript` on an app made of JavaScript.
 */
class MacProgramsTest {
    private val program = System.getenv("NADI2_MAC_APPS_DEMO")

    private fun said(reply: AppReply) = when (reply) {
        is AppReply.Ok -> reply.value.toString()
        is AppReply.Failed -> reply.code
    }

    private fun messages(command: String, input: String): String = runBlocking {
        val more = mapOf("NADI2_DEMO_MESSAGES" to database.toString())
        said(MacAppHelper.ask(listOf(program, "messages", command), input, 20.seconds, more))
    }

    private val database: Path by lazy {
        val path = Files.createTempDirectory("nadi2-messages").resolve("chat.db")
        val archive = "0484" + "4e53537472696e67" + "0194842b" + "05" + "48656c6c6f"
        val sql = """
            CREATE TABLE message (guid TEXT, text TEXT, attributedBody BLOB, is_from_me INT, handle_id INT, service TEXT, date INT, item_type INT, associated_message_type INT);
            CREATE TABLE chat (guid TEXT, display_name TEXT, chat_identifier TEXT);
            CREATE TABLE handle (id TEXT);
            CREATE TABLE chat_handle_join (chat_id INT, handle_id INT);
            CREATE TABLE chat_message_join (chat_id INT, message_id INT);
            INSERT INTO chat VALUES ('one', '', '+60123456789'), ('family', 'Family', 'chat77');
            INSERT INTO handle VALUES ('+60123456789'), ('aina@example.com');
            INSERT INTO chat_handle_join VALUES (1, 1), (2, 1), (2, 2);
            INSERT INTO message VALUES ('g1', 'See you at six', NULL, 0, 1, 'iMessage', 800000000000000000, 0, 0);
            INSERT INTO message VALUES ('g2', NULL, X'$archive', 1, 0, 'iMessage', 800000060000000000, 0, 0);
            INSERT INTO message VALUES ('g3', 'Loved it', NULL, 0, 1, 'iMessage', 800000070000000000, 0, 2000);
            INSERT INTO message VALUES ('g4', 'Dinner?', NULL, 0, 2, 'iMessage', 800000080000000000, 0, 0);
            INSERT INTO chat_message_join VALUES (1, 1), (1, 2), (1, 3), (2, 4);
        """.trimIndent()
        val made = ProcessBuilder("/usr/bin/sqlite3", path.toString()).start()
        made.outputStream.use { it.write(sql.toByteArray()) }
        check(made.waitFor() == 0) { made.errorStream.reader().readText() }
        path
    }

    @Test
    fun madeUpMessagesAreReadAndTheRightPersonIsChecked() {
        assumeTrue("NADI2_MAC_APPS_DEMO is not set", program != null)
        assertEquals("true", messages("access", "{}"))
        assertEquals(json("""{"id":"one","name":"+60123456789","people":["+60123456789"]}"""), json(messages("chat", """{"chat":"one"}""")))
        assertEquals("target", messages("chat", """{"chat":"other"}"""))
        val all = json(messages("recent", """{"limit":10}""")) as JsonArray
        // The newest first, and without the heart someone gave.
        assertEquals(listOf("Dinner?", "Hello", "See you at six"), all.map { it.jsonObject.getValue("text").jsonPrimitive.content })
        assertEquals(listOf("aina@example.com", "me", "+60123456789"), all.map { it.jsonObject.getValue("from").jsonPrimitive.content })
        val one = json(messages("recent", """{"chat":"one","people":["+60123456789"],"limit":1}""")) as JsonArray
        assertEquals("Hello", one.single().jsonObject.getValue("text").jsonPrimitive.content)
        // Someone joined after the person allowed it.
        assertEquals("target", messages("recent", """{"chat":"family","people":["+60123456789"],"limit":1}"""))
        assertEquals("true", messages("send", """{"chat":"one","text":"Hi","recipient":"+60123456789"}"""))
        assertEquals("target", messages("send", """{"chat":"family","text":"Hi","recipient":"+60123456789"}"""))
        assertEquals("target", messages("send", """{"chat":"one","text":"Hi","recipient":"aina@example.com"}"""))
        runBlocking { assertEquals("denied", said(MacAppHelper.ask(listOf(program, "messages", "access"), "{}", 20.seconds))) }
    }

    @Test
    fun whatItDoesNotKnowIsAnError() = runBlocking {
        assumeTrue("NADI2_MAC_APPS_DEMO is not set", program != null)
        val helper = MacAppHelper(Path.of(program))
        assertEquals("unsupported", said(helper.run("music", "play", json("{}").jsonObject)))
        assertEquals("unsupported", said(helper.run("calendar", "erase", json("{}").jsonObject)))
        assertEquals("failed", said(MacAppHelper(Path.of("/none")).run("calendar", "access", json("{}").jsonObject)))
    }

    /** Runs the script of [app] on [madeUp], a JavaScript function that stands for `Application`. */
    private fun script(app: String, madeUp: String, command: String, input: String): String = runBlocking {
        val code = "var run = (function (Application) { ${MacAppHelper.script(app)}\nreturn run; })($madeUp);"
        said(MacAppHelper.ask(listOf("/usr/bin/osascript", "-l", "JavaScript", "-e", code, command), input, 20.seconds))
    }

    @Test
    fun theNotesScriptKeepsToTheNoteThatWasAllowed() {
        assumeTrue("NADI2_MAC_APPS_DEMO is not set", program != null)
        val notes = """(() => {
          const account = { id: () => "a1", name: () => "iCloud" };
          const folder = { id: () => "f1", name: () => "Notes", container: () => account };
          const note = (id, title, locked) => ({ id: () => id, name: () => title, plaintext: () => title + " text", container: () => folder,
            modificationDate: () => new Date(0), passwordProtected: () => locked });
          const all = { n1: note("n1", "Tax", false), n2: note("n2", "Secret", true) };
          account.defaultFolder = folder; account.folders = { byId: () => folder };
          const app = { defaultAccount: account, accounts: { id: () => ["a1"], byId: () => account },
            notes: { byId: (id) => all[id], whose: () => ({ id: () => ["n1", "n2"] }) },
            make: ({ withProperties }) => note("n3", withProperties.body, false) };
          return () => app;
        })()"""
        val tax = """{"id":"n1","title":"Tax","folder":"Notes","modifiedAt":"1970-01-01T00:00:00.000Z","accountId":"a1","accountName":"iCloud"}"""
        assertEquals("true", script("notes", notes, "access", "{}"))
        assertEquals(json(tax), json(script("notes", notes, "summary", """{"noteId":"n1"}""")))
        assertEquals("target", script("notes", notes, "summary", """{"noteId":"n2"}"""))
        assertEquals(json("""{"text":"Tax","truncated":true}"""), json(script("notes", notes, "read", """{"approved":$tax,"most":3}""")))
        assertEquals("target", script("notes", notes, "read", """{"approved":${tax.replace("Tax", "Tix")},"most":3}"""))
        val found = json(script("notes", notes, "search", """{"query":"t","limit":5}""")).jsonObject
        assertEquals(1, (found["notes"] as JsonArray).size)
        val made = script("notes", notes, "create", """{"place":{"accountId":"a1","accountName":"iCloud","folderId":"f1","name":"Notes"},"title":"<b>","text":"a & b"}""")
        assertTrue("<h1>&#60;b&#62;</h1>" in made && "a &#38; b" in made, made)
    }

    @Test
    fun theMailScriptReadsAndOnlyDrafts() {
        assumeTrue("NADI2_MAC_APPS_DEMO is not set", program != null)
        // It has no way to send, so a script that tried would fail.
        val mail = """(() => {
          const account = { id: () => "acc", name: () => "Work" };
          const people = (all) => ({ address: () => all });
          const message = (n, id, day) => ({ id: () => n, messageId: () => id, dateReceived: () => new Date(day * 86400000), sender: () => "aina@example.com",
            subject: () => "Invoice " + n, content: () => "Due Friday", mailbox: () => ({ account: () => account }), toRecipients: people(["me@example.com"]), ccRecipients: people([]) });
          const some = (all) => Object.assign(() => all, { dateReceived: () => all.map((m) => m.dateReceived()) });
          const all = [message(1, "<1>", 1), message(2, "<2>", 3), message(3, "<3>", 2)];
          const inbox = { messages: { whose: (by) => some(by.messageId ? all.filter((m) => m.messageId() === by.messageId) : all) } };
          const app = { accounts: { name: () => ["Work"] }, inbox, sentMailbox: { messages: { whose: () => some([]) } }, outgoingMessages: [],
            OutgoingMessage: ({ subject }) => ({ toRecipients: [], ccRecipients: [], save() {}, subject: () => subject }), ToRecipient: (one) => one, CcRecipient: (one) => one };
          return () => app;
        })()"""
        val found = json(script("mail", mail, "search", """{"query":"Invoice","sent":false,"limit":2}""")).jsonObject
        assertEquals(listOf("Invoice 2", "Invoice 3"), (found["messages"] as JsonArray).map { it.jsonObject.getValue("subject").jsonPrimitive.content })
        assertEquals("true", found.getValue("truncated").toString())
        val summary = json(script("mail", mail, "summary", """{"messageId":"<1>","sent":false}""")).jsonObject
        assertEquals("1:acc", summary["copyId"]?.jsonPrimitive?.content)
        val read = json(script("mail", mail, "read", """{"messageId":"<1>","sent":false,"copy":"1:acc","most":100}""")).jsonObject
        assertEquals("Due Friday", read["text"]?.jsonPrimitive?.content)
        assertEquals("target", script("mail", mail, "read", """{"messageId":"<1>","sent":false,"copy":"2:acc","most":100}"""))
        assertEquals("target", script("mail", mail, "summary", """{"messageId":"<1>","sent":true}"""))
        assertEquals("""{"subject":"Hi"}""", script("mail", mail, "draft", """{"to":["a@example.com"],"cc":[],"subject":"Hi","text":"Hello"}"""))
        assertTrue(Regex("\\.send\\b").findAll(MacAppHelper.script("mail")).none())
    }

    @Test
    fun aCommandEndsWithItsTimeOrWhenItIsLeft() = runBlocking {
        val slow = listOf("/bin/sh", "-c", "echo \$\$ > \"\$HOME/pid\"; exec sleep 30")
        val home = Files.createTempDirectory("nadi2-slow")
        fun ended() = ProcessHandle.of(Files.readString(home.resolve("pid")).trim().toLong()).map { !it.isAlive }.orElse(true)
        assertEquals("failed", said(MacAppHelper.ask(slow, "{}", 1.seconds, mapOf("HOME" to home.toString()))))
        com.nadi2.client.computer.host.eventually("it is ended") { ended() }
        Files.delete(home.resolve("pid"))
        val asking = launch(kotlinx.coroutines.Dispatchers.IO) { MacAppHelper.ask(slow, "{}", 30.seconds, mapOf("HOME" to home.toString())) }
        com.nadi2.client.computer.host.eventually("it runs") { Files.exists(home.resolve("pid")) && Files.size(home.resolve("pid")) > 1 }
        asking.cancelAndJoin()
        com.nadi2.client.computer.host.eventually("it is ended too") { ended() }
        delay(1)
    }
}
