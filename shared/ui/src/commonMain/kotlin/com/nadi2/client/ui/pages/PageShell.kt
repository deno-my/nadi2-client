package com.nadi2.client.ui.pages

import com.nadi2.client.ui.artifacts.htmlPreviewAllows
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Whether a view that shows a page of a [PageShell] may load [url]: the app's own document, and the
 * one frame in it that holds the page. Anything else, in any frame, is refused.
 */
internal fun pageShellAllows(url: String?, mainFrame: Boolean): Boolean =
    if (mainFrame) htmlPreviewAllows(url, mainFrame = true) else url.orEmpty().substringBefore('#').equals("about:srcdoc", ignoreCase = true)

/** What the app answers for a shown page. A page draws only the buttons the app can answer. */
internal data class PageOffers(
    /** Its replies can go in a message box. */
    val reply: Boolean = false,
    val ask: Boolean = false,
    val runRoutine: Boolean = false,
    val live: Boolean = false,
    /** Its boards can be read here. */
    val records: Boolean = false,
    /** Pressed with a finger, which the page makes room for. */
    val touch: Boolean = false,
    /** The words on the buttons over selected text; null for a button that is not there. */
    val quoteLabel: String? = null,
    val commentLabel: String? = null,
)

/**
 * The app's own frame around a page. The page runs in a sandboxed frame with an origin of its own,
 * loads nothing and reaches nothing of the app. All it can do is send messages to the frame around
 * it, which passes on the known ones, rebuilt field by field, and says which of the person's taps
 * or key presses each came with.
 *
 * A guard put before the page's own scripts reports those taps. It alone in the page knows [key],
 * so a page cannot report one that was not there. [pass] marks what the outer frame says to the
 * app; no page ever has it.
 */
internal class PageShell(private val pass: String, private val key: String) {
    /** The whole document to show, or null when [document] is not one the server draws for this. */
    fun wrap(document: String, offers: PageOffers): String? {
        val start = START.matchAt(document, 0) ?: return null
        val flags = listOfNotNull(
            "data-touch".takeIf { offers.touch },
            "data-reply".takeIf { offers.reply },
            "data-ask".takeIf { offers.ask },
            "data-run-routine".takeIf { offers.runRoutine },
            "data-live".takeIf { offers.live },
            "data-lists".takeIf { offers.records },
        ).joinToString(" ")
        val page = "<!DOCTYPE html><meta http-equiv=\"Content-Security-Policy\" content=\"$POLICY\"><html${if (flags.isEmpty()) "" else " $flags"}><head><script>${guard(offers)}</script>" + document.substring(start.range.last + 1)
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><meta http-equiv=\"Content-Security-Policy\" content=\"$POLICY; frame-src about:\">" +
            "<meta name=\"referrer\" content=\"no-referrer\"><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">" +
            "<style>html,body{height:100%;margin:0;overflow:hidden}iframe{display:block;width:100%;height:100%;border:0}</style></head><body>" +
            "<script>${outer()}</script>" +
            "<iframe id=\"page\" title=\"\" sandbox=\"allow-scripts\" referrerpolicy=\"no-referrer\" srcdoc=\"${page.replace("&", "&amp;").replace("\"", "&quot;")}\"></iframe></body></html>"
    }

    /** Marks a message to the guard, which keeps it from the page. */
    fun forGuard(type: String, fields: Map<String, kotlinx.serialization.json.JsonElement> = emptyMap()): JsonObject =
        JsonObject(mapOf("type" to JsonPrimitive("nadi2-app:$type"), "key" to JsonPrimitive(key)) + fields)

    /** The outer frame's script. */
    private fun outer(): String = """
(() => {
const pass = ${quoted(pass)}, key = ${quoted(key)};
const page = () => document.getElementById("page")?.contentWindow;
const post = (message) => {
  const text = JSON.stringify({ ...message, pass });
  const apple = window.webkit?.messageHandlers?.nadi2Page;
  if (apple) apple.postMessage(text);
  else if (window.nadi2Page) window.nadi2Page.postMessage(text);
  else if (parent !== window) parent.postMessage(text, "*");
};
const text = (value, most) => typeof value === "string" && value.length <= most;
// A drag can outlast the activation, so a real drop counts without it.
let gesture = 0, gestureAt = 0, dropped = false;
const passage = (d, tap) => ({ type: d.type, text: d.text, section: d.section, sectionOccurrence: Number.isInteger(d.sectionOccurrence) ? d.sectionOccurrence : null, gesture: tap });
window.nadi2Say = (message) => page()?.postMessage(message, "*");
addEventListener("message", (event) => {
  const d = event.data;
  if (event.source !== page()) {
    if (parent !== window && event.source === parent && d && d.pass === pass) window.nadi2Say(d.say);
    return;
  }
  if (!d || typeof d !== "object" || typeof d.type !== "string") return;
  // The person's tap in the page also activates this frame, which a page cannot bring about.
  const active = navigator.userActivation ? navigator.userActivation.isActive : false;
  const guards = d.key === key;
  const kind = d.type;
  if (kind === "nadi2-page:gesture") {
    if (guards && (active || d.drop === true)) { dropped = d.drop === true; gesture += 1; gestureAt = Date.now(); }
    return;
  }
  const tap = (active || dropped) && gesture > 0 && Date.now() - gestureAt <= $TAP_MS ? gesture : null;
  if (kind === "nadi2-page:quote" || kind === "nadi2-page:comment") {
    if (guards && text(d.text, 1000) && text(d.section, 200)) post(passage(d, tap));
  } else if (kind === "nadi2-page:sections") {
    if (guards && Array.isArray(d.anchors)) post({ type: kind, anchors: d.anchors.slice(0, 80).map((a) => ({ section: String(a?.section ?? "").slice(0, 200), sectionOccurrence: a?.sectionOccurrence | 0 })) });
  } else if (kind === "nadi2-page:open-link") {
    if (text(d.url, 4096)) post({ type: kind, url: d.url, gesture: tap });
  } else if (kind === "nadi2-page:reply") {
    if (text(d.text, 2000)) post({ type: kind, text: d.text, gesture: tap });
  } else if (kind === "nadi2-page:ask") {
    if (text(d.id, 64) && typeof d.text === "string") post({ type: kind, id: d.id, text: d.text.slice(0, 4000), gesture: tap });
  } else if (kind === "nadi2-page:run-routine") {
    if (text(d.id, 128)) post({ type: kind, id: d.id, gesture: tap });
  } else if (kind === "nadi2-page:copy") {
    if (text(d.id, 64) && text(d.text, 20000)) post({ type: kind, id: d.id, text: d.text, gesture: tap });
  } else if (kind === "nadi2-page:source-fetch") {
    if (text(d.id, 64)) post({ type: kind, id: d.id });
  } else if (kind === "nadi2-page:list") {
    if (text(d.id, 64) && text(d.source, 64)) try { post({ type: kind, id: d.id, source: d.source, read: d.read, change: d.change, gesture: tap }); } catch {}
  } else if (kind === "nadi2-page:state") {
    if (d.values && typeof d.values === "object") try { post({ type: kind, values: d.values }); } catch {}
  }
});
})();
"""

    /**
     * The guard in the page: it runs first and takes its own script away. What it needs later it
     * holds from before the page's scripts, which may redefine anything but not reach in here.
     * It also draws the buttons over selected text, so a page cannot press them for the person.
     */
    private fun guard(offers: PageOffers): String = """
(() => {
const key = ${quoted(key)}, up = parent, doc = document, win = window, later = setTimeout, now = Date.now;
doc.currentScript.remove();
const send = up.postMessage.bind(up), listen = win.addEventListener.bind(win), apply = Reflect.apply;
const repeat = Object.getOwnPropertyDescriptor(KeyboardEvent.prototype, "repeat").get;
const stop = Event.prototype.stopImmediatePropagation;
const field = (name) => Object.getOwnPropertyDescriptor(MessageEvent.prototype, name).get;
const dataOf = field("data"), sourceOf = field("source");
const tell = (drop) => send({ type: "nadi2-page:gesture", key, drop }, "*");
listen("pointerup", (event) => { if (event.isTrusted) tell(); }, true);
listen("drop", (event) => { if (event.isTrusted) tell(true); }, true);
listen("keydown", (event) => { if (event.isTrusted && !apply(repeat, event, [])) tell(); }, true);
listen("click", (event) => {
  const link = event.isTrusted && !event.defaultPrevented && event.target instanceof Element ? event.target.closest("a[href]") : null;
  if (!link) return;
  const href = link.getAttribute("href");
  if (href.startsWith("#")) {
    event.preventDefault();
    try { doc.getElementById(decodeURIComponent(href.slice(1)))?.scrollIntoView(); } catch {}
  } else if (/^(https?:\/\/|mailto:)/i.test(href)) {
    event.preventDefault();
    send({ type: "nadi2-page:open-link", url: link.href }, "*");
  }
});
const headings = () => {
  const seen = new Map();
  return [...doc.querySelectorAll("h1,h2,h3,h4,h5,h6,[role=heading]")].slice(0, 80).flatMap((element) => {
    const section = element.textContent.replace(/\s+/g, " ").trim().slice(0, 200).trimEnd();
    if (!section) return [];
    const sectionOccurrence = seen.get(section) ?? 0;
    seen.set(section, sectionOccurrence + 1);
    return [{ element, section, sectionOccurrence }];
  });
};
let marked = [], marking = false;
const mark = () => {
  if (typeof Highlight === "undefined" || !CSS.highlights) return;
  CSS.highlights.delete("nadi2-comments");
  if (!marked.length || !doc.body) return;
  const places = [];
  let words = "";
  const walk = doc.createTreeWalker(doc.body, NodeFilter.SHOW_TEXT, (node) => /^(SCRIPT|STYLE)$/.test(node.parentNode.nodeName) ? NodeFilter.FILTER_REJECT : NodeFilter.FILTER_ACCEPT);
  for (let node = walk.nextNode(); node && places.length < 200000; node = walk.nextNode())
    for (let i = 0; i < node.data.length; i++) if (!/\s/.test(node.data[i])) { words += node.data[i]; places.push([node, i]); }
  const ranges = marked.flatMap((passage) => {
    const plain = passage.replace(/\s+/g, "").replace(/…$/, "");
    const at = plain ? words.indexOf(plain) : -1;
    if (at < 0) return [];
    const range = new Range(), last = places[at + plain.length - 1];
    range.setStart(...places[at]);
    range.setEnd(last[0], last[1] + 1);
    return [range];
  });
  if (ranges.length) CSS.highlights.set("nadi2-comments", new Highlight(...ranges));
};
listen("message", (event) => {
  if (apply(sourceOf, event, []) !== up) return;
  const d = apply(dataOf, event, []);
  if (!d || d.key !== key) return;
  apply(stop, event, []);
  if (d.type === "nadi2-app:sections") send({ type: "nadi2-page:sections", key, anchors: headings().map(({ section, sectionOccurrence }) => ({ section, sectionOccurrence })) }, "*");
  if (d.type === "nadi2-app:marks") {
    marked = d.passages;
    if (!marking) {
      marking = true;
      const style = doc.createElement("style");
      style.textContent = "::highlight(nadi2-comments){background-color:#ffe08a;color:#1d1d1f}";
      doc.head.append(style);
      let waits = false;
      new MutationObserver(() => { if (!waits) { waits = true; later(() => { waits = false; mark(); }, 300); } }).observe(doc.body, { childList: true, characterData: true, subtree: true });
    }
    mark();
  }
}, true);
const labels = [["quote", ${offers.quoteLabel?.let(::quoted)}, "$QUOTE_ICON"], ["comment", ${offers.commentLabel?.let(::quoted)}, "$COMMENT_ICON"]].filter((l) => l[1]);
if (!labels.length) return;
const touch = matchMedia("(pointer: coarse)").matches;
let box = null, bar = null, chosen = null, pressing = false, hiding = 0;
const passage = () => {
  const selection = win.getSelection();
  if (!selection || !selection.rangeCount || selection.isCollapsed) return null;
  const range = selection.getRangeAt(0), start = range.startContainer;
  const around = start instanceof Element ? start : start.parentElement;
  if (!doc.body.contains(range.commonAncestorContainer) || around?.closest("input,textarea,[contenteditable]")) return null;
  const selected = selection.toString().trim(), rect = range.getBoundingClientRect();
  if (!selected || !rect.width || rect.bottom <= 0 || rect.top >= win.innerHeight) return null;
  const words = selected.length > 1000 ? selected.slice(0, 999).trimEnd() + "…" : selected;
  let anchor = { section: words.replace(/\s+/g, " ").slice(0, 200), sectionOccurrence: undefined };
  for (const { element, section, sectionOccurrence } of headings()) {
    const part = element.closest("section");
    if (part && !part.contains(start)) continue;
    if (element.contains(start) || element.compareDocumentPosition(start) & Node.DOCUMENT_POSITION_FOLLOWING) anchor = { section, sectionOccurrence };
  }
  return { words, anchor, rect };
};
const build = () => {
  box = doc.createElement("div");
  box.style.cssText = "all:initial;position:fixed;z-index:2147483647;display:none";
  const root = box.attachShadow({ mode: "closed" });
  root.innerHTML = "<style>div{display:flex;gap:2px;padding:4px;border-radius:10px;background:#fff;box-shadow:0 1px 3px rgba(0,0,0,.18),0 6px 20px rgba(0,0,0,.14)}button{all:unset;box-sizing:border-box;display:flex;align-items:center;gap:6px;height:" + (touch ? 40 : 28) + "px;padding:0 " + (touch ? 14 : 10) + "px;border-radius:7px;color:#1d1d1f;font:500 " + (touch ? 15 : 13) + "px -apple-system,system-ui,sans-serif;cursor:default;white-space:nowrap;-webkit-user-select:none;user-select:none}button:hover,button:focus-visible{background:#f0f0f2}svg{width:14px;height:14px;fill:none;stroke:currentColor;stroke-width:2;stroke-linecap:round;stroke-linejoin:round}@media print{div{display:none}}</style><div role='toolbar'></div>";
  bar = root.querySelector("div");
  for (const [kind, label, icon] of labels) {
    const button = doc.createElement("button");
    button.type = "button";
    button.innerHTML = "<svg viewBox='0 0 24 24' aria-hidden='true'>" + icon + "</svg>";
    button.append(label);
    button.addEventListener("click", (event) => {
      if (!event.isTrusted || !chosen) return;
      send({ type: "nadi2-page:" + kind, key, text: chosen.words, ...chosen.anchor }, "*");
      win.getSelection()?.removeAllRanges();
      hide();
    });
    bar.append(button);
  }
  // Pressing a button must not let go of what is selected.
  for (const type of ["pointerdown", "mousedown"]) box.addEventListener(type, (event) => event.preventDefault());
  doc.documentElement.append(box);
};
const hide = () => { chosen = null; if (box) box.style.display = "none"; };
const place = () => {
  clearTimeout(hiding);
  const found = pressing ? null : passage();
  if (!found) {
    // On a phone the tap on a button lets go of the selection first.
    if (touch && chosen && !pressing) hiding = later(hide, 400); else hide();
    return;
  }
  chosen = found;
  if (!box) build();
  box.style.display = "block";
  const { rect } = found, width = box.offsetWidth, height = box.offsetHeight, gap = touch ? 14 : 6;
  // A phone puts its own menu over the words.
  const above = rect.top - height - gap, below = rect.bottom + gap;
  const top = touch ? (below + height < win.innerHeight ? below : above) : (above > 4 ? above : below);
  box.style.top = Math.max(4, Math.min(top, win.innerHeight - height - 4)) + "px";
  box.style.left = Math.max(4, Math.min(rect.left + rect.width / 2 - width / 2, win.innerWidth - width - 4)) + "px";
};
listen("mousedown", (event) => { if (event.target !== box) { pressing = true; hide(); } }, true);
listen("mouseup", () => { pressing = false; later(place, 0); }, true);
listen("blur", () => { pressing = false; });
doc.addEventListener("selectionchange", place);
listen("scroll", place, true);
listen("resize", place);
})();
""".replace("</", "<\\/")

    private companion object {
        /** How long after a tap or key press a page's act still belongs to it. */
        const val TAP_MS = 1_000

        /** Nothing loads from the network, so no script can send what it reads anywhere. */
        const val POLICY = "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:; media-src data: blob:; font-src data:; form-action 'none'; base-uri 'none'"

        val START = Regex("""\s*<!DOCTYPE html>(<meta http-equiv="Content-Security-Policy" content="[^"]*">)?<html( [a-z-]+(="[^"]*")?)*><head>""", RegexOption.IGNORE_CASE)

        const val QUOTE_ICON = "<path d='M16 3a2 2 0 0 0-2 2v6a2 2 0 0 0 2 2 1 1 0 0 1 1 1v1a2 2 0 0 1-2 2 1 1 0 0 0-1 1v2a1 1 0 0 0 1 1 6 6 0 0 0 6-6V5a2 2 0 0 0-2-2zM5 3a2 2 0 0 0-2 2v6a2 2 0 0 0 2 2 1 1 0 0 1 1 1v1a2 2 0 0 1-2 2 1 1 0 0 0-1 1v2a1 1 0 0 0 1 1 6 6 0 0 0 6-6V5a2 2 0 0 0-2-2z'/>"
        const val COMMENT_ICON = "<path d='M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z'/>"

        /** [text] as a JavaScript string that cannot end the script it stands in. */
        fun quoted(text: String): String = JsonPrimitive(text).toString().replace("<", "\\u003c")
    }
}
