package com.nadi2.client.desktop.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.desktop.fake.OffscreenWebs
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.pages.LocalPageWeb

/**
 * Connected apps' own cards in a chat: closed, open with a made-up app's drawing in the system's
 * WebKit, open with more than fits, and one that did not load.
 */
internal fun appCardShots(server: FakeNadi2Server, home: @Composable (HomeStart) -> Unit, shot: (ChatFilesShot) -> Unit) {
    val webs = OffscreenWebs.shared ?: return

    fun picture(name: String, malay: Boolean = false, chat: CardScreen = APP_CARDS, press: Int? = null) {
        var web: OffscreenWebs.TalkingPage? = null
        shot(
            ChatFilesShot(
                if (malay) "app-cards-$name-malay" else "app-cards-$name", malay,
                setup = {
                    server.thread = chat.json()
                    server.cardDocuments = DOCUMENTS
                },
                interact = { scene: ImageComposeScene ->
                    scene.settle(millis = 900)
                    if (press != null) {
                        scene.click(scene.rows("Generate speech")[press])
                        // A finger leaves nothing shaded where it was.
                        scene.sendPointerEvent(PointerEventType.Move, Offset(4f, 4f))
                        scene.settle(millis = 900)
                        // The app and the card tell each other of themselves, and then of the height.
                        repeat(4) {
                            web?.turn()
                            scene.settle(millis = 300)
                        }
                    }
                },
            ) {
                CompositionLocalProvider(LocalPageWeb provides { html, modifier, talk, _ -> webs.Page(html, modifier, talk) { web = it } }) { home(HomeStart(chatWithBot = FakeBots.WRITER)) }
            },
        )
    }

    picture("closed")
    picture("open", press = 0)
    picture("open-tall", press = 1)
    picture("failed", chat = GONE, press = 0)
    picture("failed", malay = true, chat = GONE, press = 0)
}

/** The middle of every row with [text] in it, from the top down. */
private fun ImageComposeScene.rows(text: String) =
    nodes().filter { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } }.map { it.boundsInRoot.center }.sortedBy { it.y }

private fun idOf(id: String, html: String) = "$id-${html.hashCode().toUInt()}"

private fun appBlock(id: String, words: String) =
    """{"kind":"app","artifactId":"${DOCUMENTS.keys.firstOrNull { it.substringBeforeLast('-') == id } ?: id}","server":"ElevenLabs","serverId":"voices","tool":"generate_speech","toolArguments":{"text":"$words"},"toolResult":{"content":[{"type":"text","text":"Made one recording of 14 seconds."}]}}"""

/** How a made-up app's card talks to the app around it, and takes on its colours. */
private const val CARD_TALK = """
let id = 0; const waits = {};
const ask = (method, params) => new Promise((done) => { waits[++id] = done; parent.postMessage({ jsonrpc: "2.0", id, method, params }, "*"); });
const tell = (method, params) => parent.postMessage({ jsonrpc: "2.0", method, params }, "*");
addEventListener("message", ({ data }) => {
  if (data.id && waits[data.id]) waits[data.id](data.result);
  if (data.method === "ui/notifications/tool-input") { const words = document.getElementById("words"); if (words) words.textContent = data.params.arguments.text; }
});
ask("ui/initialize", { protocolVersion: "2026-01-26", appInfo: { name: "voices", version: "1" }, appCapabilities: {} }).then(({ hostContext }) => {
  document.documentElement.dataset.theme = hostContext.theme; document.documentElement.style.colorScheme = hostContext.theme;
  tell("ui/notifications/initialized");
  new ResizeObserver(() => tell("ui/notifications/size-changed", { height: document.body.offsetHeight })).observe(document.body);
});
"""

private const val CARD_STYLE = "html{--ink:#1c1c1e;--soft:#6b6b70;--line:#c9c9ce;--on:#fff}html[data-theme=dark]{--ink:#f4f4f5;--soft:#a1a1a8;--line:#4a4a50;--on:#111}" +
    "body{margin:0;font:14px/20px -apple-system,sans-serif;color:var(--ink);background:transparent}p{margin:0}.soft{color:var(--soft);font-size:12px}" +
    ".row{display:flex;align-items:center;gap:12px;padding:4px 0}.play{flex:none;width:36px;height:36px;border:0;border-radius:18px;background:var(--ink);display:grid;place-items:center}" +
    ".play:before{content:'';margin-left:3px;border:7px solid transparent;border-left:11px solid var(--on);border-right:0}.bars{flex:1;display:flex;align-items:center;gap:3px;height:32px}.bars i{flex:1;max-width:4px;border-radius:2px;background:var(--line)}.bars .done{background:var(--ink)}"

private fun cardDocument(body: String) = """<!DOCTYPE html><html><head><meta charset="utf-8"><style>$CARD_STYLE</style></head><body>$body<script>$CARD_TALK</script></body></html>"""

private fun player(name: String, length: String) =
    """<div class="row"><button class="play" aria-label="Play"></button><div class="bars">${(0 until 40).joinToString("") { "<i ${if (it < 12) "class=\"done\"" else ""} style=\"height:${8 + (it * 37 % 23)}px\"></i>" }}</div><span class="soft">$length</span></div><p class="soft">$name</p>"""

/** The documents by their ids. The app keeps what it read, so a changed document has another id. */
private val DOCUMENTS = mapOf(
    "card-player" to cardDocument("""<p id="words"></p>${player("Aria", "0:14")}"""),
    "card-voices" to cardDocument(listOf("Aria" to "0:14", "Roger" to "0:12", "Sarah" to "0:15", "Charlie" to "0:13", "Laura" to "0:14", "George" to "0:16", "River" to "0:12").joinToString("") { (name, length) -> player(name, length) }),
    "card-player-2" to cardDocument("""<p id="words"></p>${player("George", "0:16")}"""),
).mapKeys { (id, html) -> idOf(id, html) }

private val APP_CARDS = appCards("card-player")

/** The document of the first card is not there. */
private val GONE = appCards("card-gone")

private fun appCards(first: String) = CardScreen(
    FakeBots.WRITER, "Read the opening line of the invitation in three voices.",
    listOf(
        listOf(
            appBlock(first, "Come and spend a weekend in Penang with us."),
            appBlock("card-voices", "Come and spend a weekend in Penang with us."),
            appBlock("card-player-2", "Come and spend a weekend in Penang with us."),
            said("Here are three takes. The first is the warmest, the second is quicker, and the third suits an older crowd."),
        ).joinToString(","),
    ),
    status = null,
)
