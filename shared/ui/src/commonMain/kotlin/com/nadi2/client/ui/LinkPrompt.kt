package com.nadi2.client.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.links.LinkTarget
import com.nadi2.client.data.links.TrustedLinks
import com.nadi2.client.data.links.WebLink
import com.nadi2.client.data.spaces.InviteLink
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.dialogTitleStyle
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.common_cancel
import com.nadi2.client.ui.resources.link_always
import com.nadi2.client.ui.resources.link_open
import com.nadi2.client.ui.resources.link_title
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** How links from chats open: the [server]'s own at once, others after a question unless [openAll] or the site is trusted. */
class ChatLinks(
    val server: String,
    val trusted: TrustedLinks,
    val openAll: Boolean,
    /** Takes an invitation in the app; null where the server's own page does. */
    val onInvite: ((InviteLink) -> Unit)? = null,
)

/** The signed-in session's [ChatLinks]; null in previews and tests, where links just open. */
val LocalChatLinks = staticCompositionLocalOf<ChatLinks?> { null }

/** Puts the question before links that leave the app from anything in [content]. */
@Composable
internal fun LinkPrompt(content: @Composable () -> Unit) {
    val links = LocalChatLinks.current ?: return content()
    val latest by rememberUpdatedState(links)
    val browser = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf<WebLink?>(null) }
    LaunchedEffect(links.trusted) { links.trusted.load() }
    val handler = remember(browser) {
        object : UriHandler {
            override fun openUri(uri: String) {
                val open = { url: String -> runCatching { browser.openUri(url) }; Unit }
                val invited = latest.onInvite
                if (invited != null) InviteLink.of(uri, latest.server)?.let { return invited(it) }
                when (val target = LinkTarget.of(uri, latest.server)) {
                    null -> Unit
                    is LinkTarget.Direct -> open(target.url)
                    is LinkTarget.Outside -> if (latest.openAll) open(target.link.url) else scope.launch {
                        if (latest.trusted.trusts(target.link)) open(target.link.url) else asking = target.link
                    }
                }
            }
        }
    }
    CompositionLocalProvider(LocalUriHandler provides handler, content = content)
    asking?.let { link ->
        LinkDialog(
            link, links.trusted,
            onOpen = { always ->
                asking = null
                runCatching { browser.openUri(link.url) }
                if (always) scope.launch { links.trusted.trust(link) }
            },
            onDismiss = { asking = null },
        )
    }
}

@Composable
private fun LinkDialog(link: WebLink, trusted: TrustedLinks, onOpen: (always: Boolean) -> Unit, onDismiss: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val site by produceState<String?>(null, link) { value = trusted.siteOf(link)?.site }
    val address = buildAnnotatedString {
        append(link.before)
        withStyle(SpanStyle(color = colors.foreground, fontWeight = FontWeight.SemiBold)) { append(link.host) }
        append(link.after)
    }
    val cancel = stringResource(Res.string.common_cancel)
    val open = stringResource(Res.string.link_open)
    val always = site?.let { stringResource(Res.string.link_always, it) }
    Nadi2Dialog(onDismiss) {
        DialogSurface(width = if (desktop) 420.dp else null) {
            Text(stringResource(Res.string.link_title), color = colors.foreground, style = dialogTitleStyle)
            Spacer(Modifier.height(if (desktop) Nadi2Spacing.sm else 10.dp))
            // A long address scrolls, so the buttons stay in view.
            Text(address, Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState()), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
            Spacer(Modifier.height(if (desktop) Nadi2Spacing.lg else 22.dp))
            if (desktop) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm, Alignment.End)) {
                    Nadi2Button(cancel, onDismiss, variant = ButtonVariant.SECONDARY)
                    if (always != null) Nadi2Button(always, { onOpen(true) }, Modifier.weight(1f, fill = false), variant = ButtonVariant.SECONDARY, wrap = true)
                    Nadi2Button(open, { onOpen(false) })
                }
            } else {
                // The site's name can be long, so on a phone each has a line of its own.
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                    Nadi2Button(open, { onOpen(false) }, Modifier.fillMaxWidth(), height = 44.dp, pill = true)
                    if (always != null) Nadi2Button(always, { onOpen(true) }, Modifier.fillMaxWidth(), variant = ButtonVariant.SECONDARY, height = 44.dp, pill = true, wrap = true)
                    Nadi2Button(cancel, onDismiss, Modifier.fillMaxWidth(), variant = ButtonVariant.GHOST, height = 44.dp, pill = true)
                }
            }
        }
    }
}
