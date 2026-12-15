package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.nadi2.client.core.AppInfo
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.ui.components.BrandMark
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.LocalWindowChrome
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.error_unexpected
import com.nadi2.client.ui.resources.error_server
import com.nadi2.client.ui.resources.error_rate
import com.nadi2.client.ui.resources.error_not_found
import com.nadi2.client.ui.resources.error_forbidden
import com.nadi2.client.ui.resources.error_session
import com.nadi2.client.ui.resources.common_cancel
import com.nadi2.client.ui.resources.signin_continue_in_browser
import com.nadi2.client.ui.resources.signin_error_network
import com.nadi2.client.ui.resources.signin_server_address
import com.nadi2.client.ui.resources.signin_server_change
import com.nadi2.client.ui.resources.signin_server_default
import com.nadi2.client.ui.resources.signin_server_note
import com.nadi2.client.ui.resources.signin_server_save
import com.nadi2.client.ui.resources.signin_server_this_computer
import com.nadi2.client.ui.resources.signin_subtitle_desktop
import com.nadi2.client.ui.resources.signin_subtitle_mobile
import com.nadi2.client.ui.resources.signin_tagline
import com.nadi2.client.ui.resources.signin_title
import com.nadi2.client.ui.resources.signin_unavailable
import com.nadi2.client.ui.resources.signin_waiting
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Sign-in: the sky, the brand, and "Continue in browser", which signs in on the Nadi2 website and
 * returns to the app with an app token. With [canChangeServer] the server can be changed from the
 * note at the bottom, for example to a development server.
 *
 * On a phone the brand sits in the sky and the sign-in at the bottom; on a computer both sit on
 * one card in the middle of the window.
 */
@Composable
fun SignInScreen(session: SessionManager, config: Nadi2Config, browserSignInAvailable: Boolean, canChangeServer: Boolean = true) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val state = rememberSignInState(config)

    Box(Modifier.fillMaxSize().background(colors.background)) {
        if (desktop) {
            SignInSky(Modifier.fillMaxSize(), orbEnd = 120.dp, orbTop = 60.dp)
            // The top of the window drags it, as a title bar would.
            LocalWindowChrome.current.dragArea(Modifier.fillMaxWidth().height(Nadi2Layout.topBarHeight)) {}
            val shape = RoundedCornerShape(Nadi2Radius.sheet)
            Column(
                Modifier
                    .align(Alignment.Center)
                    .width(400.dp)
                    .verticalScroll(rememberScrollState())
                    .clip(shape)
                    .background(colors.dialog)
                    .hairline(colors.border, shape)
                    .padding(start = Nadi2Spacing.xxl, end = Nadi2Spacing.xxl, top = 36.dp, bottom = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BrandMark(52.dp)
                Spacer(Modifier.height(Nadi2Spacing.lg))
                Text(
                    stringResource(Res.string.signin_title, AppInfo.NAME),
                    color = colors.foreground,
                    style = Nadi2Theme.type.title.copy(fontSize = 24.sp, lineHeight = 30.sp),
                )
                Spacer(Modifier.height(Nadi2Spacing.lg))
                Text(
                    stringResource(Res.string.signin_subtitle_desktop, AppInfo.NAME),
                    color = colors.mutedForeground,
                    style = Nadi2Theme.type.body,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(Nadi2Spacing.xl))
                SignInActions(state, session, config, browserSignInAvailable, canChangeServer)
            }
        } else {
            SignInSky(Modifier.fillMaxSize())
            Column(
                Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Nadi2Spacing.xl),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(120.dp))
                BrandMark(72.dp)
                Spacer(Modifier.height(Nadi2Spacing.md))
                Text(AppInfo.NAME, color = colors.foreground, style = Nadi2Theme.type.largeTitle)
                Spacer(Modifier.height(Nadi2Spacing.md))
                Text(stringResource(Res.string.signin_tagline), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
                Spacer(Modifier.weight(1f).heightIn(min = Nadi2Spacing.xxl))
                Text(
                    stringResource(Res.string.signin_title, AppInfo.NAME),
                    color = colors.foreground,
                    style = Nadi2Theme.type.title.copy(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Medium),
                )
                Spacer(Modifier.height(Nadi2Spacing.sm))
                Text(
                    stringResource(Res.string.signin_subtitle_mobile, AppInfo.NAME),
                    color = colors.mutedForeground,
                    style = Nadi2Theme.type.secondary,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(Nadi2Spacing.xl))
                SignInActions(state, session, config, browserSignInAvailable, canChangeServer)
                Spacer(Modifier.height(18.dp))
            }
        }
    }
}

/** What the sign-in screen remembers while it is shown. */
private class SignInState(val config: Nadi2Config) {
    var busy by mutableStateOf<Job?>(null)
    var error by mutableStateOf<Nadi2Error?>(null)
    var editingServer by mutableStateOf(false)
    val server = TextFieldState(config.baseUrl)
}

@Composable
private fun rememberSignInState(config: Nadi2Config): SignInState = remember(config) { SignInState(config) }

/** The browser button, progress and errors, and the server note. */
@Composable
private fun ColumnScope.SignInActions(state: SignInState, session: SessionManager, config: Nadi2Config, browserSignInAvailable: Boolean, canChangeServer: Boolean) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    val scope = rememberCoroutineScope()
    val buttonHeight = if (desktop) 44.dp else null
    val waiting = state.busy != null

    if (browserSignInAvailable) {
        Nadi2Button(
            stringResource(Res.string.signin_continue_in_browser),
            {
                state.error = null
                state.busy = scope.launch {
                    val result = session.signInWithBrowser()
                    if (result is Nadi2Result.Failure) state.error = result.error
                    state.busy = null
                }
            },
            Modifier.fillMaxWidth(),
            icon = Nadi2Icons.Globe,
            enabled = !waiting,
            height = buttonHeight,
        )
    } else {
        Text(
            stringResource(Res.string.signin_unavailable, AppInfo.NAME),
            color = colors.mutedForeground,
            style = type.caption,
            textAlign = TextAlign.Center,
        )
    }

    if (waiting) {
        Spacer(Modifier.height(Nadi2Spacing.md))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            CircularProgressIndicator(Modifier.size(16.dp), color = colors.mutedForeground, strokeWidth = 2.dp)
            Text(stringResource(Res.string.signin_waiting), color = colors.mutedForeground, style = type.caption)
            Nadi2Button(stringResource(Res.string.common_cancel), { state.busy?.cancel(); state.busy = null }, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
        }
    }
    state.error?.let {
        Spacer(Modifier.height(Nadi2Spacing.md))
        Text(it.userText(), color = colors.destructive, style = type.caption, textAlign = TextAlign.Center)
    }

    Spacer(Modifier.height(18.dp))
    if (!state.editingServer) {
        ServerNote(config, enabled = !waiting, onChange = if (canChangeServer) ({ state.editingServer = true }) else null)
    } else {
        ServerEditor(state, session)
    }
}

/** "Server: app.nadi2.example Change", in the faint footnote style; without Change when [onChange] is null. */
@Composable
private fun ServerNote(config: Nadi2Config, enabled: Boolean, onChange: (() -> Unit)?) {
    val colors = Nadi2Theme.colors
    val style = Nadi2Theme.type.footnote
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(Res.string.signin_server_note, config.host), color = colors.faintForeground, style = style)
        if (onChange != null) Text(
            stringResource(Res.string.signin_server_change),
            Modifier.padding(start = Nadi2Spacing.xs).clickable(enabled = enabled, role = Role.Button, onClick = onChange),
            color = colors.mutedForeground,
            style = style.copy(textDecoration = TextDecoration.Underline),
        )
    }
}

@Composable
private fun ServerEditor(state: SignInState, session: SessionManager) {
    val scope = rememberCoroutineScope()
    Nadi2TextField(state.server, stringResource(Res.string.signin_server_address), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
    Spacer(Modifier.height(Nadi2Spacing.sm))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
        Nadi2Button(stringResource(Res.string.signin_server_default), { state.server.setTextAndPlaceCursorAtEnd(Nadi2Config.DEFAULT_BASE_URL) }, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
        Nadi2Button(stringResource(Res.string.signin_server_this_computer), { state.server.setTextAndPlaceCursorAtEnd(Nadi2Config.DEV_BASE_URL) }, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
        Spacer(Modifier.weight(1f))
        Nadi2Button(
            stringResource(Res.string.signin_server_save),
            {
                scope.launch {
                    when (val r = session.setServer(state.server.text.toString())) {
                        is Nadi2Result.Success -> state.editingServer = false
                        is Nadi2Result.Failure -> state.error = r.error
                    }
                }
            },
            size = ButtonSize.SMALL,
        )
    }
}

/** The server's host name, as people say it: `app.nadi2.example`, not the full URL. */
internal val Nadi2Config.host: String
    get() = baseUrl.substringAfter("://").trimEnd('/')

/**
 * Shown for an error the person cannot act on beyond retrying, in the app's language: a lost
 * connection, an ended sign-in, no access, something gone, too many requests, or trouble on the
 * server. A refusal the server explains itself (another 4xx) and the app's own words keep their
 * text.
 */
@Composable
internal fun Nadi2Error.userText(): String = errorCopy(this)?.let { stringResource(it) } ?: message

/** The words of [userText] for [error], or null when its own message says it best. */
fun errorCopy(error: Nadi2Error): StringResource? = when (error) {
    is Nadi2Error.Network -> Res.string.signin_error_network
    is Nadi2Error.Unauthorized -> Res.string.error_session
    is Nadi2Error.Http -> when {
        error.status == 401 -> Res.string.error_session
        error.status == 403 -> Res.string.error_forbidden
        error.status == 404 -> Res.string.error_not_found
        error.status == 429 -> Res.string.error_rate
        error.status >= 500 -> Res.string.error_server
        error.message.isBlank() -> Res.string.error_unexpected
        else -> null
    }
    is Nadi2Error.Unexpected -> if (error.message.isBlank()) Res.string.error_unexpected else null
}
