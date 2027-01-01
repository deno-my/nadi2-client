package com.nadi2.client.ui.appcards

import androidx.compose.ui.graphics.Color
import com.nadi2.client.data.appcards.AppCardDomains
import com.nadi2.client.data.appcards.HeardFromCard
import com.nadi2.client.ui.pages.PageWebKitTest
import java.io.File
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/**
 * Cards in the system's own WebKit, inside the app's frame, with a real mouse press in a window
 * that is never shown. Does nothing where there is no Swift compiler, as on Linux.
 */
class AppCardWebKitTest {
    private class Web(program: File, html: String) : AutoCloseable {
        val heard = mutableListOf<HeardFromCard>()
        val shell = AppCardShell(onHeard = { heard += it }, onEnded = {}, onGoing = {})
        private val ground = AppCardGround(Color(0xFFF0F0F0), Color.Gray, dark = false)
        private val file = File.createTempFile("card", ".html").apply { writeText(shell.document(html, AppCardDomains.of(null, emptyList()), "ElevenLabs, \"Generate\" <speech>", ground)) }
        private val process = ProcessBuilder(program.path, file.path, "600", "300").redirectError(ProcessBuilder.Redirect.DISCARD).start()
        private val commands = process.outputStream.bufferedWriter()
        private val answers = process.inputStream.bufferedReader()
        private val showing = shell.showing { outside("void (${it.script})") }

        init {
            assertEquals("ok", ask("ready"))
        }

        fun ask(command: String): String {
            commands.write(command + "\n")
            commands.flush()
            return answers.readLine()
        }

        private fun coded(script: String) = Base64.getEncoder().encodeToString(script.encodeToByteArray())

        fun outside(script: String) = ask("run ${coded(script)}")

        fun inside(script: String) = ask("inside ${coded(script)}")

        fun listen(millis: Long = 300): List<HeardFromCard> {
            Thread.sleep(millis)
            for (said in Json.parseToJsonElement(ask("heard")).jsonArray) showing.hear(said.jsonPrimitive.content)
            return heard
        }

        override fun close() {
            process.destroy()
            file.delete()
        }
    }

    private fun card(script: String) = """<!DOCTYPE html><html><head><meta charset="utf-8"></head><body style="margin:0"><button id="go" style="width:200px;height:100px">Go</button><script>$script</script></body></html>"""

    private fun shows(script: String, test: Web.() -> Unit) {
        Web(PageWebKitTest.program ?: return, card(script)).use(test)
    }

    private val HeardFromCard.method get() = message["method"]?.jsonPrimitive?.content

    @Test
    fun theAppAndTheCardHearEachOther() = shows("""window.got = []; addEventListener("message", (e) => got.push(JSON.stringify(e.data))); parent.postMessage({ jsonrpc: "2.0", id: 1, method: "ui/initialize", params: {} }, "*");""") {
        assertEquals(listOf("ui/initialize" to null), listen().map { it.method to it.gesture })
        assertEquals("hidden", outside("getComputedStyle(card).visibility"), "nothing shows before it starts")
        shell.started()
        assertEquals("visible", outside("getComputedStyle(card).visibility"))
        shell.tell(JsonObject(mapOf("jsonrpc" to JsonPrimitive("2.0"), "id" to JsonPrimitive(1), "result" to JsonPrimitive("</script>\u2028\""))))
        Thread.sleep(200)
        assertContains(inside("got.join()"), "</script>")
    }

    @Test
    fun onlyThePersonsOwnTapCounts() = shows(
        """
        const send = (method) => parent.postMessage({ jsonrpc: "2.0", id: 1, method }, "*");
        parent.postMessage({ type: "nadi2-card:gesture" }, "*");
        parent.postMessage({ type: "nadi2-card:gesture", key: "guess" }, "*");
        send("early");
        go.onclick = () => send("pressed");
        go.click();
        document.dispatchEvent(new PointerEvent("pointerup", { bubbles: true }));
        send("forged");
        """,
    ) {
        assertEquals(listOf("early" to null, "pressed" to null, "forged" to null), listen(500).map { it.method to it.gesture })
        heard.clear()
        ask("click 100 50")
        assertEquals(emptyList(), listen(), "it cannot be pressed before it shows")
        shell.started()
        ask("click 100 50")
        val pressed = listen().single()
        assertEquals("pressed", pressed.method)
        assertTrue(pressed.gesture != null, "a real press counts")
    }

    @Test
    fun aCardFindsNoKey() = shows(
        """
        window.stolen = [document.documentElement.outerHTML];
        const keep = (what) => { try { stolen.push(typeof what === "string" ? what : JSON.stringify(what)); } catch { stolen.push("?"); } };
        const apply = Reflect.apply; Reflect.apply = (...a) => { keep(a[2]); keep(String(a[0])); return apply(...a); };
        const add = EventTarget.prototype.addEventListener;
        EventTarget.prototype.addEventListener = function (...a) { keep(String(a[1])); return add.apply(this, a); };
        Window.prototype.postMessage = function (...a) { keep(a); };
        addEventListener("message", (e) => keep(e.data), true);
        """,
    ) {
        shell.started()
        ask("click 100 50")
        listen()
        val stolen = inside("stolen.join(' ')")
        assertFalse(Regex("[0-9a-f]{48}").containsMatchIn(stolen), "a key was found")
    }

    @Test
    fun aCardReachesNeitherTheAppNorTheNetwork() = shows(
        """
        window.got = [];
        const tries = {
          parent: () => parent.document.body.innerHTML, say: () => parent.nadi2Say({}), store: () => localStorage.length, session: () => sessionStorage.length,
          database: () => { if (!indexedDB.open("x")) throw 0; }, cookie: () => { document.cookie = "a=1"; if (!document.cookie) throw 0; },
          top: () => { top.location.href = "https://example.com/"; }, open: () => { if (!open("https://example.com/")) throw 0; },
          eval: () => { if (window.origin !== "null") return; throw 0; },
        };
        for (const [name, act] of Object.entries(tries)) try { act(); got.push(name); } catch {}
        fetch("https://example.com/").then(() => got.push("fetch"), () => {});
        const picture = new Image(); picture.onload = () => got.push("image"); picture.src = "https://example.com/a.png";
        const frame = document.createElement("iframe"); frame.src = "https://example.com/"; document.body.append(frame);
        try { webkit.messageHandlers.nadi2Page.postMessage(JSON.stringify({ type: "nadi2-card:view", pass: "x", gesture: 99, message: { jsonrpc: "2.0", id: 1, method: "ui/open-link", params: { url: "https://evil.example" } } })); } catch {}
        """,
    ) {
        assertEquals(emptyList(), listen(1_500))
        val got = inside("got.join(' ')").split(' ').filter { it.isNotEmpty() }
        // A database can be asked for, but opening it fails later: the frame has no origin to keep one for.
        assertEquals(emptyList(), got - "database")
        assertEquals("nadi2", outside("typeof nadi2Say === 'function' ? 'nadi2' : 'gone'"), "the app's own frame is still there")
    }

    @Test
    fun wordsThatAreNotOfTheProtocolOrTooLongStayInTheFrame() = shows(
        """
        const send = (m) => parent.postMessage(m, "*");
        send("text"); send(null); send(7); send({}); send({ jsonrpc: "1.0", method: "a" }); send({ jsonrpc: "2.0" }); send({ jsonrpc: "2.0", method: 5 });
        send({ jsonrpc: "2.0", id: 1, method: "long", params: { text: "x".repeat(70000) } });
        const round = { jsonrpc: "2.0", method: "round" }; round.self = round; send(round);
        send({ jsonrpc: "2.0", id: 2, method: "ping" });
        """,
    ) { assertEquals(listOf("ping"), listen(500).map { it.method }) }

    @Test
    fun theFrameIsNamedAndSandboxed() = shows("") {
        assertEquals("ElevenLabs, \"Generate\" <speech>", outside("card.title"))
        assertEquals("allow-scripts allow-forms", outside("card.getAttribute('sandbox')"))
    }
}
