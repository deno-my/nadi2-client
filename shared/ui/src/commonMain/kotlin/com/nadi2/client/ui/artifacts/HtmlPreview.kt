package com.nadi2.client.ui.artifacts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.pages.PageWeb
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.artifact_isolated
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/**
 * The web's policy for a file's HTML preview: nothing loads from the network, so a script cannot
 * send what it reads anywhere, and no form posts.
 */
const val HTML_PREVIEW_CSP =
    "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:; media-src data: blob:; font-src data:; form-action 'none'; base-uri 'none'"

/** Stops link clicks and form posts inside the page; a link to a place on the same page still scrolls. */
private const val PREVIEW_GUARD = """<script>
document.addEventListener("click", (event) => {
  const target = event.target;
  const link = target instanceof Element ? target.closest("a[href]") : null;
  if (!link) return;
  const href = link.getAttribute("href") ?? "";
  event.preventDefault();
  if (href.startsWith("#")) location.hash = href;
}, true);
document.addEventListener("submit", (event) => event.preventDefault(), true);
</script>"""

private val LEADING_DOCTYPE = Regex("^\\s*<!doctype\\s+html\\s*>", RegexOption.IGNORE_CASE)

/**
 * A file's [html] as the preview loads it: the CSP, no referrer and the link guard first, after
 * its doctype when it has one so it keeps its layout mode.
 */
fun htmlPreviewDocument(html: String): String {
    val head = """<meta http-equiv="Content-Security-Policy" content="$HTML_PREVIEW_CSP"><meta name="referrer" content="no-referrer">$PREVIEW_GUARD"""
    val doctype = LEADING_DOCTYPE.find(html) ?: return "<!DOCTYPE html>$head$html"
    return html.substring(0, doctype.range.last + 1) + head + html.substring(doctype.range.last + 1)
}

/**
 * Whether a locked preview may load [url]: only its own document, which a page loaded with no
 * base address has as `about:blank` (and `about:blank#part` for a link within it). Every link,
 * frame and redirect is refused, and nothing opens in the browser.
 */
fun htmlPreviewAllows(url: String?, mainFrame: Boolean): Boolean =
    mainFrame && url.orEmpty().substringBefore(':').equals("about", ignoreCase = true)

/**
 * A file's HTML in the Pages web view, locked: the web's CSP, no base address, no way off the
 * page, and nothing of the app's (no session, no storage that outlives it). The pill under it
 * says so. Never the browser or QuickLook, which would run it with no limits.
 */
@Composable
fun HtmlPreview(html: String, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val document = remember(html) { htmlPreviewDocument(html) }
    Column(
        modifier.fillMaxSize().background(colors.muted).padding(horizontal = if (desktop) 32.dp else 12.dp, vertical = if (desktop) 24.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val shape = RoundedCornerShape(10.dp)
        Box(Modifier.weight(1f).fillMaxWidth().clip(shape).background(Color.White)) {
            PageWeb(document, Modifier.fillMaxSize(), locked = true)
        }
        // Under the web view, not over it: a native view would cover it.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { IsolatedPill() }
    }
}

@Composable
private fun IsolatedPill() {
    val colors = Nadi2Theme.colors
    Row(
        Modifier.widthIn(max = 420.dp).clip(CircleShape).background(colors.dialog).hairline(colors.border, CircleShape).padding(horizontal = 11.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Nadi2Icon(Nadi2Icons.ShieldCheck, 13.dp, colors.mutedForeground)
        Text(stringResource(Res.string.artifact_isolated), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
    }
}
