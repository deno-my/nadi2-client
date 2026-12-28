package com.nadi2.client.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.EmailLinkAnswer
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.links.EmailLink
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.dialogTitleStyle
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.common_close
import com.nadi2.client.ui.resources.email_link_checking
import com.nadi2.client.ui.resources.email_link_failed
import com.nadi2.client.ui.resources.email_link_refused
import com.nadi2.client.ui.resources.email_link_retry
import com.nadi2.client.ui.resources.email_link_title
import com.nadi2.client.ui.resources.email_link_verified
import com.nadi2.client.ui.resources.email_link_verified_sign_in
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource

private enum class EmailCheck { CHECKING, VERIFIED, REFUSED, FAILED }

/**
 * Web links the system opened the app with. The one that verifies an email address is answered
 * here, signed in or not, unless the server wants its page in the browser. Any other goes back to
 * the browser too.
 */
@Composable
internal fun WebLinks(session: SessionManager, commands: AppCommands) {
    val browser by rememberUpdatedState(LocalUriHandler.current)
    var opened by remember { mutableStateOf<Pair<EmailLink, String>?>(null) }
    LaunchedEffect(session, commands) {
        commands.webLinks.collect { raw ->
            session.state.first { it != SessionState.Loading }
            val link = EmailLink.of(raw, session.config.baseUrl)
            if (link != null) opened = link to raw else runCatching { browser.openUri(raw) }
        }
    }
    opened?.let { link ->
        val done = { if (opened === link) opened = null }
        EmailLinkDialog(
            session, link.first,
            onVerified = { commands.send(AppCommand.EmailVerified) },
            onBrowser = {
                done()
                runCatching { browser.openUri(link.second) }
            },
            onDone = done,
        )
    }
}

@Composable
private fun EmailLinkDialog(session: SessionManager, link: EmailLink, onVerified: () -> Unit, onBrowser: () -> Unit, onDone: () -> Unit) {
    val colors = Nadi2Theme.colors
    var tries by remember(link) { mutableIntStateOf(0) }
    var check by remember(link) { mutableStateOf(if (link.token == null) EmailCheck.REFUSED else EmailCheck.CHECKING) }
    LaunchedEffect(link, tries) {
        val token = link.token ?: return@LaunchedEffect
        check = EmailCheck.CHECKING
        check = when (val answer = session.openEmailLink(token)) {
            is Nadi2Result.Success -> when (answer.value) {
                EmailLinkAnswer.VERIFIED -> EmailCheck.VERIFIED
                EmailLinkAnswer.REFUSED -> EmailCheck.REFUSED
                EmailLinkAnswer.BROWSER -> return@LaunchedEffect onBrowser()
            }
            is Nadi2Result.Failure -> EmailCheck.FAILED
        }
        if (check == EmailCheck.VERIFIED) onVerified()
    }
    Nadi2Dialog(onDone) {
        DialogSurface {
            Text(stringResource(Res.string.email_link_title), Modifier.semantics { heading() }, color = colors.foreground, style = dialogTitleStyle)
            Spacer(Modifier.height(Nadi2Spacing.sm))
            Text(
                stringResource(
                    when (check) {
                        EmailCheck.CHECKING -> Res.string.email_link_checking
                        EmailCheck.VERIFIED -> if (session.state.value is SessionState.SignedIn) Res.string.email_link_verified else Res.string.email_link_verified_sign_in
                        EmailCheck.REFUSED -> Res.string.email_link_refused
                        EmailCheck.FAILED -> Res.string.email_link_failed
                    },
                ),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = colors.mutedForeground,
                style = Nadi2Theme.type.secondary,
            )
            Spacer(Modifier.height(Nadi2Spacing.lg))
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Nadi2Spacing.sm, Alignment.End)) {
                val pill = !Nadi2Theme.isDesktop
                Nadi2Button(stringResource(Res.string.common_close), onDone, variant = if (check == EmailCheck.FAILED) ButtonVariant.SECONDARY else ButtonVariant.PRIMARY, pill = pill)
                if (check == EmailCheck.FAILED) Nadi2Button(stringResource(Res.string.email_link_retry), { tries++ }, pill = pill)
            }
        }
    }
}
