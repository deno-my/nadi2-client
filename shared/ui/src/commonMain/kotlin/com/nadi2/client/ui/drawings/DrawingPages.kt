package com.nadi2.client.ui.drawings

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import com.nadi2.client.ui.theme.Nadi2Colors
import kotlin.random.Random
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private const val ANSWER_TITLE = "nadi2-drawing:"

/** What a drawing page's script answered in the document's [title]; null while it has not. */
internal fun drawingAnswer(title: String?): String? = title?.takeIf { it.startsWith(ANSWER_TITLE) }?.removePrefix(ANSWER_TITLE)

/** [value] as JSON that a script tag can hold: no `<`, so nothing in it closes the tag. */
private fun scriptJson(value: String): String = value.replace("<", "\\u003c")

/**
 * A document that runs [library], one of the app's own files, and then [script]. Its policy lets
 * nothing else run and nothing load, so a message can draw but not call out.
 */
private fun drawingPage(library: String, style: String, script: String): String {
    val nonce = Random.nextBytes(16).toHexString()
    return """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">""" +
        """<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'nonce-$nonce'; style-src 'unsafe-inline'; img-src data:; base-uri 'none'; form-action 'none'">""" +
        "<style>html,body{margin:0;padding:0}$style</style><script nonce=\"$nonce\">$library</script></head>" +
        "<body><script nonce=\"$nonce\">(() => { const say = (answer) => { document.title = \"$ANSWER_TITLE\" + JSON.stringify(answer); };$script})()</script></body></html>"
}

/** One formula to draw, with [size] the size of the text it stands in. */
internal data class Formula(val tex: String, val display: Boolean, val size: Float)

/** Where a formula is on its page, and how far its [baseline] is from its top. */
internal data class FormulaBox(val x: Float, val y: Float, val width: Float, val height: Float, val baseline: Float)

/** A longer formula is shown as its source. The web's limit. */
internal const val MAX_FORMULA_LENGTH = 4096

/** Draws [formulas] one under another, black on white, with the options the web gives [katex]. It answers their [formulaBoxes]. */
internal fun formulaPage(katex: String, formulas: List<Formula>): String {
    val wanted = buildJsonArray {
        for (f in formulas) add(buildJsonObject { put("tex", f.tex); put("display", f.display); put("size", f.size) })
    }
    return drawingPage(
        katex,
        "body{background:#fff;color:#000}.f{display:table;padding:2px;white-space:nowrap}.b{display:inline-block;width:0;height:0}",
        """
const drawn = ${scriptJson(wanted.toString())}.map(({ tex, display, size }) => {
  let html;
  try {
    html = katex.renderToString(tex, { displayMode: display, output: "mathml", trust: false, maxSize: 20, maxExpand: 250 });
  } catch { return null; }
  const box = document.createElement("div");
  box.className = "f";
  box.style.fontSize = size + "px";
  box.innerHTML = html;
  // Marks the baseline of a formula in a line; after one on its own line it would start another.
  const base = display ? box : document.createElement("span");
  if (!display) {
    base.className = "b";
    box.append(base);
  }
  document.body.append(box);
  return [box, base];
});
say(drawn.map((made) => {
  if (!made) return null;
  const r = made[0].getBoundingClientRect();
  return [r.x, r.y, r.width, r.height, made[1].getBoundingClientRect().bottom - r.y];
}));
""",
    )
}

/** The boxes [formulaPage] answered, null for each formula it could not draw; null for no answer at all. */
internal fun formulaBoxes(answer: String, count: Int): List<FormulaBox?>? {
    val boxes = runCatching { Json.parseToJsonElement(answer) as? JsonArray }.getOrNull() ?: return null
    if (boxes.size != count) return null
    return boxes.map { box ->
        val n = (box as? JsonArray)?.map { (it as? JsonPrimitive)?.floatOrNull ?: return@map 0f } ?: return@map null
        if (n.size == 5 && n[2] > 0 && n[3] > 0) FormulaBox(n[0], n[1], n[2], n[3], n[4]) else null
    }
}

/** A diagram's drawn size and what a screen reader says of it, which is its `accTitle`. */
internal data class DiagramBox(val width: Float, val height: Float, val title: String?)

/** A diagram is drawn no wider, and no larger in all, so that its picture fits in memory. */
private const val MAX_DIAGRAM_WIDTH = 2_000
private const val MAX_DIAGRAM_AREA = 3_000_000

/** Whether a fence with [language] holds a Mermaid diagram. */
internal fun isDiagram(language: String): Boolean = language.equals("mermaid", ignoreCase = true)

/** Draws [source] with [mermaid] in the app's [colors], as the web does. It answers a [diagramBox]. */
internal fun diagramPage(mermaid: String, source: String, colors: Nadi2Colors, dark: Boolean): String = drawingPage(
    mermaid,
    "body{background:${colors.css(colors.card)}}img{display:block}",
    """
const config = ${scriptJson(mermaidConfig(colors, dark).toString())};
const source = ${scriptJson(JsonPrimitive(source).toString())};
(async () => {
  mermaid.initialize(config);
  if (!(await mermaid.parse(source, { suppressErrors: true }))) return say(null);
  const svg = (await mermaid.render("nadi2-diagram", source)).svg;
  const open = /<svg\b[^>]*>/.exec(svg)?.[0];
  const view = open && /\sviewBox="([^"]+)"/.exec(open)?.[1]?.trim().split(/[\s,]+/);
  const width = Number(view?.[2]), height = Number(view?.[3]);
  if (!(width > 0) || !(height > 0)) return say(null);
  const sized = open.replace(/\s(width|height)="[^"]*"/g, "").replace(/max-width:\s*[^;"]+;?\s*/, "").replace(/^<svg\b/, '<svg width="' + width + '" height="' + height + '"');
  const title = new DOMParser().parseFromString(svg, "image/svg+xml").querySelector("svg > title")?.textContent?.trim();
  const fit = Math.min(1, $MAX_DIAGRAM_WIDTH / width, Math.sqrt($MAX_DIAGRAM_AREA / (width * height)));
  const image = new Image();
  image.width = Math.ceil(width * fit);
  image.height = Math.ceil(height * fit);
  image.src = "data:image/svg+xml;charset=utf-8," + encodeURIComponent(svg.replace(open, () => sized));
  await image.decode();
  document.body.replaceChildren(image);
  say({ width: image.width, height: image.height, title: title || null });
})().catch(() => say(null));
""",
)

/** What [diagramPage] answered; null when it could not draw the diagram. */
internal fun diagramBox(answer: String): DiagramBox? {
    val said = runCatching { Json.parseToJsonElement(answer) as? JsonObject }.getOrNull() ?: return null
    fun number(name: String) = said[name]?.jsonPrimitive?.floatOrNull?.takeIf { it > 0 }
    return DiagramBox(number("width") ?: return null, number("height") ?: return null, said["title"]?.jsonPrimitive?.contentOrNull)
}

/** What a card in a bubble looks like, with nothing showing through it. */
private val Nadi2Colors.drawingSurface: Color get() = card.compositeOver(muted.compositeOver(background))

/** [color] as it looks on that card, as many of the app's fills are see-through and a diagram's are not. */
private fun Nadi2Colors.css(color: Color): String =
    "#" + (color.compositeOver(drawingSurface).toArgb() and 0xFFFFFF).toString(16).padStart(6, '0')

/** The web's settings for diagrams in chat: strict, no HTML labels, and every colour from the app's own. */
private fun mermaidConfig(colors: Nadi2Colors, dark: Boolean): JsonObject = buildJsonObject {
    fun css(color: Color) = colors.css(color)
    val ink = css(colors.foreground)
    val line = css(colors.mutedForeground)
    val surface = css(colors.card)
    val font = "ui-sans-serif, system-ui, -apple-system, \"Segoe UI\", Roboto, \"Helvetica Neue\", Arial, sans-serif"
    put("startOnLoad", false)
    put("securityLevel", "strict")
    // What a diagram's own directives cannot change.
    putJsonArray("secure") {
        for (key in listOf("secure", "securityLevel", "startOnLoad", "maxTextSize", "suppressErrorRendering", "maxEdges", "htmlLabels", "themeCSS", "fontFamily", "altFontFamily")) add(JsonPrimitive(key))
    }
    put("suppressErrorRendering", true)
    put("htmlLabels", false)
    putJsonObject("flowchart") { put("htmlLabels", false) }
    put("theme", "base")
    put("darkMode", dark)
    put("fontFamily", font)
    putJsonObject("themeVariables") {
        put("darkMode", dark)
        put("fontFamily", font)
        put("fontSize", "14px")
        for (key in listOf("background", "edgeLabelBackground", "sequenceNumberColor")) put(key, surface)
        for (key in listOf(
            "textColor", "primaryTextColor", "secondaryTextColor", "tertiaryTextColor", "nodeTextColor", "titleColor", "noteTextColor",
            "actorTextColor", "signalColor", "signalTextColor", "labelTextColor", "loopTextColor",
        )) put(key, ink)
        for (key in listOf(
            "lineColor", "primaryBorderColor", "secondaryBorderColor", "tertiaryBorderColor", "nodeBorder", "clusterBorder", "noteBorderColor",
            "actorBorder", "actorLineColor", "labelBoxBorderColor", "activationBorderColor",
        )) put(key, line)
        for (key in listOf("primaryColor", "mainBkg", "actorBkg", "labelBoxBkgColor")) put(key, css(colors.accent))
        for (key in listOf("secondaryColor", "tertiaryColor", "noteBkgColor", "activationBkgColor")) put(key, css(colors.secondary))
        put("clusterBkg", css(colors.muted))
        put("errorBkgColor", css(colors.destructiveFill))
        put("errorTextColor", css(colors.destructiveForeground))
    }
}
