package com.nadi2.client.ui.pages

import com.nadi2.client.data.pages.HeardFromPage
import com.nadi2.client.data.pages.PageMessage
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Pages in the system's own WebKit, inside the app's frame, with a real mouse press in a window
 * that is never shown. Does nothing where there is no Swift compiler, as on Linux.
 */
class PageWebKitTest {
    private class Web(program: File, document: String, val heard: MutableList<HeardFromPage> = mutableListOf(), private val bridge: PageBridge = PageBridge.open { heard += it }) :
        OffscreenWeb(program, bridge.wrap(document, PageOffers(reply = true, ask = true, runRoutine = true, live = true, quoteLabel = "Quote", commentLabel = "Comment"))!!, bridge, 600f, 500f) {
        fun mark(vararg passages: String) = bridge.mark(passages.toList())

        fun askSections() = bridge.askSections()

        fun listen(millis: Long = 250): List<HeardFromPage> {
            Thread.sleep(millis)
            hear()
            return heard
        }

        /** The box of the first element of [selector], as left, top, right, bottom. */
        fun box(selector: String) = inside("(() => { const r = document.querySelector('$selector').getBoundingClientRect(); return [r.left, r.top, r.right, r.bottom].join(' ') })()").split(' ').map { it.toFloat() }

        fun click(selector: String) = box(selector).let { (left, top, right, bottom) -> ask("click ${(left + right) / 2} ${(top + bottom) / 2}") }

        fun select(selector: String) = box(selector).let { (left, top, right, bottom) -> ask("drag ${left + 1} ${(top + bottom) / 2} ${right + 20} ${(top + bottom) / 2}") }
    }

    private fun page(script: String, body: String = "") = """<!DOCTYPE html><html><head><meta charset="utf-8"></head><body style="margin:40px"><h2>Saturday</h2><p><span id="walk">Walk along Armenian Street</span></p><button id="go">Go</button>$body<script>$script</script></body></html>"""

    private fun shows(document: String, test: Web.() -> Unit) {
        Web(program ?: return, document).use(test)
    }

    @Test
    fun selectedWordsAreQuotedByPressingTheButtonOverThem() = shows(page("")) {
        select("#walk")
        assertEquals(emptyList(), listen(), "selecting says nothing")
        val (left, top, right) = box("#walk")
        // The buttons stand over the middle of the words; Quote is the left one.
        ask("click ${(left + right) / 2 - 45} ${top - 22}")
        val said = listen().single()
        assertTrue(said.allowed)
        val passage = assertIs<PageMessage.Quote>(said.message).passage
        assertEquals("Walk along Armenian Street", passage.text)
        assertEquals("Saturday", passage.section?.name)
    }

    @Test
    fun aTapAllowsOneActAndNothingIsAllowedWithoutOne() = shows(
        page("""
            const send = (m) => parent.postMessage(m, "*");
            send({ type: "nadi2-page:run-routine", id: "early" });
            send({ type: "nadi2-page:gesture" });
            send({ type: "nadi2-page:gesture", key: "guess" });
            send({ type: "nadi2-page:reply", text: "forged", gesture: 1 });
            go.onclick = () => { send({ type: "nadi2-page:reply", text: "first" }); send({ type: "nadi2-page:reply", text: "second" }); };
            go.click();
        """),
    ) {
        assertEquals(emptyList(), listen(400).filter { it.allowed })
        heard.clear()
        click("#go")
        val replies = listen().map { (it.message as PageMessage.Reply).text to it.allowed }
        assertEquals(listOf("first" to true, "second" to false), replies)
    }

    @Test
    fun aBoardIsReadAtOnceAndChangedOnlyAfterATap() = shows(
        page("""
            const list = (id, action) => parent.postMessage({ type: "nadi2-page:list", id, source: "deals", ...action }, "*");
            const remove = { change: { kind: "delete", recordId: "r" } };
            list("read", { read: {} });
            list("early", remove);
            parent.postMessage({ type: "nadi2-page:gesture", key: "guess", drop: true }, "*");
            dispatchEvent(new Event("drop"));
            list("forged", { ...remove, gesture: 7 });
            try { list("odd", { read: () => 1 }); } catch {}
            list({}, remove);
            go.onclick = () => { list("first", remove); list("second", remove); setTimeout(() => list("later", remove), 1200); };
            go.click();
        """),
    ) {
        fun heardOf() = listen(400).map { it.message as PageMessage.Records }.map { it.id }.zip(heard.map { it.allowed })
        assertEquals(listOf("read" to false, "early" to false, "forged" to false, "first" to false, "second" to false), heardOf())
        listen(1_200)
        heard.clear()
        click("#go")
        listen(1_500)
        assertEquals(listOf("first" to true, "second" to true, "later" to true), heardOf())
    }

    @Test
    fun aHostilePageFindsNoKeyAndPressesNoButton() = shows(
        page("""
            window.stolen = [];
            const keep = (what) => { try { stolen.push(typeof what === "string" ? what : JSON.stringify(what)); } catch { stolen.push("?"); } };
            const own = MessageEvent.prototype, data = Object.getOwnPropertyDescriptor(own, "data").get;
            Object.defineProperty(own, "data", { get() { const d = data.call(this); keep(d); return d; } });
            for (const name of ["apply", "ownKeys"]) { const real = Reflect[name]; Reflect[name] = (...a) => { keep(a[2]); return real(...a); }; }
            const add = EventTarget.prototype.addEventListener;
            EventTarget.prototype.addEventListener = function (...a) { keep(String(a[1])); return add.apply(this, a); };
            const shadow = Element.prototype.attachShadow;
            Element.prototype.attachShadow = function () { const root = shadow.call(this, { mode: "open" }); window.root = root; return root; };
            const text = JSON.stringify; JSON.stringify = (v) => { stolen.push(text(v) ?? ""); return text(v); };
            addEventListener("message", (e) => keep(e.data), true);
            stolen.push(document.documentElement.outerHTML);
            for (const f of ["Map", "MutationObserver", "Highlight"]) { const real = window[f]; window[f] = function (...a) { keep(String(a[0])); return new real(...a); }; }
        """),
    ) {
        mark("Walk along Armenian Street")
        askSections()
        select("#walk")
        listen(500)
        // It opened the box with the buttons for itself, and presses them.
        inside("window.root && root.querySelectorAll('button').forEach((b) => b.click()); 1")
        assertEquals(emptyList(), listen().filter { it.message is PageMessage.Quote || it.message is PageMessage.Comment })
        val stolen = inside("stolen.join(' ')")
        assertTrue(Regex("[0-9a-f]{48}").find(stolen) == null, "a key was found")
    }

    @Test
    fun aPageReachesNeitherTheAppNorTheNetwork() = shows(
        page("""
            window.got = [];
            const tries = {
              parent: () => parent.document.body.innerHTML, say: () => parent.nadi2Say({}), store: () => localStorage.length, cookie: () => { document.cookie = "a=1"; if (!document.cookie) throw 0; },
              handler: () => { webkit.messageHandlers.nadi2Page.postMessage(JSON.stringify({ type: "nadi2-page:reply", text: "direct", gesture: 99 })); throw 0; },
              top: () => { top.location.href = "https://example.com/"; }, open: () => { if (!open("https://example.com/")) throw 0; },
            };
            for (const [name, act] of Object.entries(tries)) try { act(); got.push(name); } catch {}
            fetch("https://example.com/").then(() => got.push("fetch"), () => {});
            const picture = new Image(); picture.onload = () => got.push("image"); picture.src = "https://example.com/a.png";
        """),
    ) {
        listen(600)
        // Leaving is refused without an error, so the page still stands here if it is refused.
        assertEquals("", inside("got.filter((name) => name !== 'top').join(' ')"))
        assertEquals("Saturday", inside("document.querySelector('h2').textContent"))
        assertEquals(emptyList(), heard, "only the frame around it is heard")
    }

    @Test
    fun whatWasCommentedOnIsMarkedAndHeadingsAreNamed() = shows(page("", "<h2>Sunday</h2><h2>Saturday</h2>")) {
        mark("Walk along  Armenian Street")
        assertEquals("1", inside("CSS.highlights ? CSS.highlights.get('nadi2-comments')?.size ?? 0 : 1"))
        askSections()
        val sections = assertIs<PageMessage.Sections>(listen().single().message)
        assertEquals("[Saturday 0, Sunday 0, Saturday 1]", sections.sections.map { "${it.name} ${it.occurrence}" }.toString())
    }

    internal companion object {
        val program: File? by lazy {
            val source = File("../../apps/desktop/src/test/resources/offscreen-web.swift")
            val built = File.createTempFile("offscreen-web", "").apply { deleteOnExit() }
            runCatching {
                val making = ProcessBuilder("swiftc", source.path, "-o", built.path).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
                making.waitFor(120, TimeUnit.SECONDS) && making.exitValue() == 0
            }.getOrDefault(false).let { made -> built.takeIf { made } }
        }
    }
}
