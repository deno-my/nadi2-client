package com.nadi2.client.ui.appcards

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.nadi2.client.data.appcards.AppCardDomains
import com.nadi2.client.data.appcards.AppCardReader
import com.nadi2.client.data.appcards.HeardFromCard
import com.nadi2.client.ui.pages.PageSaying
import com.nadi2.client.ui.pages.WebTalk
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** How the ground under a card looks, which the card's own document can let through. */
internal data class AppCardGround(val color: Color, val spinner: Color, val dark: Boolean)

/**
 * The app's own frame around a connected app's card, and the way between the two. The card runs in
 * a sandboxed frame with an origin of its own, under a policy of the addresses it may reach, with
 * no storage and nothing of the app. All it can do is send messages to the frame around it.
 *
 * A guard put before the card's own scripts reports the person's taps and key presses to that
 * frame. It alone in the card knows [key], so a card cannot report one that was not there. [pass]
 * marks what the outer frame says to the app; no card ever has it.
 */
internal class AppCardShell(private val onHeard: (HeardFromCard) -> Unit, private val onEnded: () -> Unit, private val onGoing: () -> Unit) : WebTalk {
    private val pass = WebTalk.secret()
    private val key = WebTalk.secret()
    private var shown: Showing? = null

    private inner class Showing(val say: (PageSaying) -> Unit) : WebTalk.Showing {
        private val reader = AppCardReader(pass)

        override fun hear(raw: String) {
            if (shown === this) reader.read(raw)?.let(onHeard)
        }

        override fun loaded() = Unit

        override fun ended() {
            if (shown === this) onEnded()
        }

        override fun gone() {
            if (shown !== this) return
            onGoing()
            shown = null
        }
    }

    override fun showing(say: (PageSaying) -> Unit): WebTalk.Showing = Showing(say).also { shown = it }

    /** Passes [message] to the card. */
    fun tell(message: JsonObject) = say("type" to JsonPrimitive("card"), "message" to message)

    /** The card is there, in place of the spinner. */
    fun started() = say("type" to JsonPrimitive("started"))

    fun paint(ground: AppCardGround) =
        say("type" to JsonPrimitive("paint"), "ground" to JsonPrimitive(css(ground.color)), "spinner" to JsonPrimitive(css(ground.spinner)), "scheme" to JsonPrimitive(ground.scheme))

    private fun say(vararg fields: Pair<String, JsonElement>) {
        shown?.say?.invoke(PageSaying(JsonObject(mapOf(*fields)), pass))
    }

    /** The whole document to show, with the card's [html] in it. [title] names it to a screen reader. */
    fun document(html: String, domains: AppCardDomains, title: String, ground: AppCardGround): String {
        // The policy comes first, so nothing in the card's own document runs before it holds.
        val card = "<!DOCTYPE html><meta http-equiv=\"Content-Security-Policy\" content=\"${domains.policy}\"><meta name=\"referrer\" content=\"no-referrer\">" +
            "<script>${guard()}</script>" + html.replace(DOCTYPE, "")
        // The card's frame takes on this policy too, so it can be no narrower than the card's own, but for the one frame.
        val policy = domains.policy.replace("frame-src 'none'", "frame-src about:")
        return "<!DOCTYPE html><html style=\"--ground:${css(ground.color)};--spinner:${css(ground.spinner)};color-scheme:${ground.scheme}\"><head><meta charset=\"utf-8\">" +
            "<meta http-equiv=\"Content-Security-Policy\" content=\"$policy\"><meta name=\"referrer\" content=\"no-referrer\">" +
            "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\"><style>$STYLE</style></head><body>" +
            "<script>${outer()}</script><i id=\"wait\"></i>" +
            "<iframe id=\"card\" title=\"${quoted(title)}\" sandbox=\"allow-scripts allow-forms\" referrerpolicy=\"no-referrer\" srcdoc=\"${quoted(card)}\"></iframe></body></html>"
    }

    private fun outer(): String = """
(() => {
const pass = "$pass", key = "$key";
const card = () => document.getElementById("card")?.contentWindow;
const post = (text) => {
  const apple = window.webkit?.messageHandlers?.${WebTalk.NAME};
  if (apple) apple.postMessage(text);
  else if (window.${WebTalk.NAME}) window.${WebTalk.NAME}.postMessage(text);
  else if (parent !== window) parent.postMessage(text, "*");
};
let gesture = 0, gestureAt = 0;
window.nadi2Say = (said) => {
  const root = document.documentElement;
  if (said.type === "card") card()?.postMessage(said.message, "*");
  else if (said.type === "started") root.classList.add("started");
  else if (said.type === "paint") {
    root.style.setProperty("--ground", said.ground);
    root.style.setProperty("--spinner", said.spinner);
    root.style.colorScheme = said.scheme;
  }
};
addEventListener("message", (event) => {
  const d = event.data;
  if (event.source !== card()) {
    if (parent !== window && event.source === parent && d && d.pass === pass) window.nadi2Say(d.say);
    return;
  }
  if (!d || typeof d !== "object") return;
  // The person's tap in the card also activates this frame, which a card cannot bring about.
  const active = navigator.userActivation ? navigator.userActivation.isActive : false;
  if (d.type === "nadi2-card:gesture") {
    if (d.key === key && active) { gesture += 1; gestureAt = Date.now(); }
    return;
  }
  if (d.jsonrpc !== "2.0" || typeof d.method !== "string") return;
  let text;
  try { text = JSON.stringify(d); } catch { return; }
  if (text.length > ${AppCardReader.MAX_MESSAGE}) return;
  const tap = active && gesture > 0 && Date.now() - gestureAt <= $TAP_MS ? gesture : null;
  post('{"type":"nadi2-card:view","pass":"' + pass + '","gesture":' + tap + ',"message":' + text + '}');
});
// A view that waits for the document shows it from here on, with its spinner.
post("{}");
})();
"""

    /**
     * The guard in the card: it runs first and takes its own script away. What it needs later it
     * holds from before the card's scripts, which may redefine anything but not reach in here.
     */
    private fun guard(): String = """
(() => {
const key = "$key", up = parent, send = up.postMessage.bind(up), listen = window.addEventListener.bind(window), apply = Reflect.apply;
const repeat = Object.getOwnPropertyDescriptor(KeyboardEvent.prototype, "repeat").get;
document.currentScript.remove();
const tell = () => send({ type: "nadi2-card:gesture", key }, "*");
listen("pointerup", (event) => { if (event.isTrusted) tell(); }, true);
listen("keydown", (event) => { if (event.isTrusted && !apply(repeat, event, [])) tell(); }, true);
})();
"""

    private companion object {
        /** How long after a tap or a key press the card can still act on it. */
        const val TAP_MS = 1_000
        val DOCTYPE = Regex("^\\uFEFF?\\s*<!doctype[^>]*>", RegexOption.IGNORE_CASE)
        const val STYLE = "html,body{height:100%;margin:0;overflow:hidden;background:var(--ground)}iframe{display:block;width:100%;height:100%;border:0;background:transparent;visibility:hidden}" +
            ".started iframe{visibility:visible}.started #wait{display:none}" +
            "#wait{position:fixed;left:50%;top:50%;width:14px;height:14px;margin:-9px;border:2px solid var(--spinner);border-right-color:transparent;border-radius:50%;animation:turn 1s linear infinite}" +
            "@keyframes turn{to{transform:rotate(1turn)}}@media(prefers-reduced-motion:reduce){#wait{animation-duration:4s}}"

        fun quoted(text: String): String = text.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;")

        fun css(color: Color): String = "#" + (color.toArgb() and 0xFFFFFF).toString(16).padStart(6, '0')

        val AppCardGround.scheme: String get() = if (dark) "dark" else "light"
    }
}
