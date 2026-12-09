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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.nadi2.client.api.AuthCapabilities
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Sign-in: the sky, the brand, and one button per browser sign-in the server offers ("Continue in
 * browser" when there is one). A code sent by email is offered as a second way in where the server
 * allows it, or as the only way where this build cannot open the browser. The server can be
 * changed from the note at the bottom, for example to a development server.
 *
 * On a phone the brand sits in the sky and the sign-in at the bottom; on a computer both sit on
 * one card in the middle of the window.
 */
@Composable
fun SignInScreen(session: SessionManager, config: Nadi2Config, browserSignInAvailable: Boolean) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val state = rememberSignInState(session, config)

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
                    "Sign in to ${AppInfo.NAME}",
                    color = colors.foreground,
                    style = Nadi2Theme.type.title.copy(fontSize = 24.sp, lineHeight = 30.sp),
                )
                Spacer(Modifier.height(Nadi2Spacing.lg))
                Text(
                    "You will finish signing in on the ${AppInfo.NAME} website, then come back to the app.",
                    color = colors.mutedForeground,
                    style = Nadi2Theme.type.body,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(Nadi2Spacing.xl))
                SignInActions(state, session, config, browserSignInAvailable)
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
                Text("Your AI assistant", color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
                Spacer(Modifier.weight(1f).heightIn(min = Nadi2Spacing.xxl))
                Text(
                    "Sign in to ${AppInfo.NAME}",
                    color = colors.foreground,
                    style = Nadi2Theme.type.title.copy(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Medium),
                )
                Spacer(Modifier.height(Nadi2Spacing.sm))
                Text(
                    "You will finish signing in on the ${AppInfo.NAME} website, then come back here.",
                    color = colors.mutedForeground,
                    style = Nadi2Theme.type.secondary,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(Nadi2Spacing.xl))
                SignInActions(state, session, config, browserSignInAvailable)
                Spacer(Modifier.height(18.dp))
            }
        }
    }
}

/** What the sign-in screen remembers while it is shown. */
private class SignInState(val config: Nadi2Config) {
    var options by mutableStateOf<Nadi2Result<AuthCapabilities>?>(null)
    var busy by mutableStateOf<Job?>(null)
    var busyLabel by mutableStateOf("")
    var error by mutableStateOf<String?>(null)
    var codeSent by mutableStateOf(false)
    var showEmail by mutableStateOf(false)
    var editingServer by mutableStateOf(false)
    var reload by mutableStateOf(0)
    val email = TextFieldState()
    val code = TextFieldState()
    val server = TextFieldState(config.baseUrl)
}

@Composable
private fun rememberSignInState(session: SessionManager, config: Nadi2Config): SignInState {
    val state = remember(config) { SignInState(config) }
    LaunchedEffect(config, state.reload) {
        state.options = null
        state.options = session.signInOptions()
    }
    return state
}

/** The buttons, the email-code form, progress and errors, and the server note. */
@Composable
private fun ColumnScope.SignInActions(state: SignInState, session: SessionManager, config: Nadi2Config, browserSignInAvailable: Boolean) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    val scope = rememberCoroutineScope()
    val buttonHeight = if (desktop) 44.dp else null
    val waiting = state.busy != null

    fun run(label: String, block: suspend () -> Nadi2Result<*>) {
        state.error = null
        state.busyLabel = label
        state.busy = scope.launch {
            val result = block()
            if (result is Nadi2Result.Failure) state.error = result.error.message
            state.busy = null
        }
    }

    when (val o = state.options) {
        null -> CircularProgressIndicator(Modifier.size(28.dp), color = colors.mutedForeground, strokeWidth = 2.dp)
        is Nadi2Result.Failure -> {
            Text(
                "Could not reach ${config.host}. ${o.error.message}",
                color = colors.destructive,
                style = type.caption,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Nadi2Spacing.md))
            Nadi2Button("Try again", { state.reload++ }, Modifier.fillMaxWidth(), variant = ButtonVariant.SECONDARY, icon = Nadi2Icons.RefreshCw, height = buttonHeight)
        }
        is Nadi2Result.Success -> {
            val providers = if (browserSignInAvailable) o.value.browserProviders else emptyList()
            val emailCode = o.value.emailCode == true
            providers.forEachIndexed { index, provider ->
                if (index > 0) Spacer(Modifier.height(Nadi2Spacing.sm))
                Nadi2Button(
                    if (providers.size == 1) "Continue in browser" else "Continue with ${provider.name}",
                    { run("Finish signing in in your browser…") { session.signInWithBrowser(provider.id) } },
                    Modifier.fillMaxWidth(),
                    variant = if (index == 0) ButtonVariant.PRIMARY else ButtonVariant.SECONDARY,
                    icon = Nadi2Icons.Globe,
                    enabled = !waiting,
                    height = buttonHeight,
                )
            }
            if (emailCode) {
                if (providers.isEmpty() || state.showEmail) {
                    if (providers.isNotEmpty()) OrDivider()
                    EmailCodeForm(state, session, ::run, buttonHeight)
                } else {
                    Spacer(Modifier.height(Nadi2Spacing.sm))
                    Nadi2Button(
                        "Use an email code instead", { state.showEmail = true }, Modifier.fillMaxWidth(),
                        variant = ButtonVariant.GHOST, size = ButtonSize.SMALL, enabled = !waiting,
                    )
                }
            }
            if (providers.isEmpty() && !emailCode) {
                Text(
                    "This server offers no sign-in this app supports yet.",
                    color = colors.mutedForeground,
                    style = type.caption,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }

    if (waiting) {
        Spacer(Modifier.height(Nadi2Spacing.md))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            CircularProgressIndicator(Modifier.size(16.dp), color = colors.mutedForeground, strokeWidth = 2.dp)
            Text(state.busyLabel, color = colors.mutedForeground, style = type.caption)
            Nadi2Button("Cancel", { state.busy?.cancel(); state.busy = null }, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
        }
    }
    state.error?.let {
        Spacer(Modifier.height(Nadi2Spacing.md))
        Text(it, color = colors.destructive, style = type.caption, textAlign = TextAlign.Center)
    }

    Spacer(Modifier.height(18.dp))
    if (!state.editingServer) {
        ServerNote(config, enabled = !waiting) { state.editingServer = true }
    } else {
        ServerEditor(state, session)
    }
}

@Composable
private fun EmailCodeForm(
    state: SignInState,
    session: SessionManager,
    run: (String, suspend () -> Nadi2Result<*>) -> Unit,
    buttonHeight: androidx.compose.ui.unit.Dp?,
) {
    val waiting = state.busy != null
    val email = state.email.text.toString()
    Nadi2TextField(
        state.email, "Email",
        enabled = !waiting && !state.codeSent,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
    )
    Spacer(Modifier.height(Nadi2Spacing.sm))
    if (!state.codeSent) {
        Nadi2Button(
            "Email me a sign-in code",
            { run("Sending the code…") { session.sendSignInCode(email).also { if (it is Nadi2Result.Success) state.codeSent = true } } },
            Modifier.fillMaxWidth(),
            variant = ButtonVariant.SECONDARY,
            icon = Nadi2Icons.Mail,
            enabled = !waiting && email.contains('@'),
            height = buttonHeight,
        )
    } else {
        Nadi2TextField(state.code, "Code from the email", enabled = !waiting, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        Spacer(Modifier.height(Nadi2Spacing.sm))
        val code = state.code.text.toString().filter(Char::isLetterOrDigit).take(12)
        Nadi2Button(
            "Sign in",
            { run("Signing in…") { session.signInWithCode(email, code) } },
            Modifier.fillMaxWidth(),
            enabled = !waiting && code.length >= 4,
            height = buttonHeight,
        )
        Nadi2Button(
            "Use another email",
            {
                state.codeSent = false
                state.code.setTextAndPlaceCursorAtEnd("")
            },
            variant = ButtonVariant.GHOST,
            size = ButtonSize.SMALL,
            enabled = !waiting,
        )
    }
}

/** "Server: app.nadi2.example Change", in the faint footnote style. */
@Composable
private fun ServerNote(config: Nadi2Config, enabled: Boolean, onChange: () -> Unit) {
    val colors = Nadi2Theme.colors
    val style = Nadi2Theme.type.footnote
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Server: ${config.host} ", color = colors.faintForeground, style = style)
        Text(
            "Change",
            Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onChange),
            color = colors.mutedForeground,
            style = style.copy(textDecoration = TextDecoration.Underline),
        )
    }
}

@Composable
private fun ServerEditor(state: SignInState, session: SessionManager) {
    val scope = rememberCoroutineScope()
    Nadi2TextField(state.server, "Server address", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
    Spacer(Modifier.height(Nadi2Spacing.sm))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
        Nadi2Button("Default", { state.server.setTextAndPlaceCursorAtEnd(Nadi2Config.DEFAULT_BASE_URL) }, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
        Nadi2Button("This computer", { state.server.setTextAndPlaceCursorAtEnd(Nadi2Config.DEV_BASE_URL) }, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
        Spacer(Modifier.weight(1f))
        Nadi2Button(
            "Save",
            {
                scope.launch {
                    when (val r = session.setServer(state.server.text.toString())) {
                        is Nadi2Result.Success -> state.editingServer = false
                        is Nadi2Result.Failure -> state.error = r.error.message
                    }
                }
            },
            size = ButtonSize.SMALL,
        )
    }
}

@Composable
private fun OrDivider() {
    val colors = Nadi2Theme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = Nadi2Spacing.md), verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f), color = colors.border)
        Text("or", Modifier.padding(horizontal = Nadi2Spacing.md), color = colors.faintForeground, style = Nadi2Theme.type.caption)
        HorizontalDivider(Modifier.weight(1f), color = colors.border)
    }
}

/** The server's host name, as people say it: `app.nadi2.example`, not the full URL. */
internal val Nadi2Config.host: String
    get() = baseUrl.substringAfter("://").trimEnd('/')

/** Shown for an error the person cannot act on beyond retrying. */
internal fun Nadi2Error.userText(): String = when (this) {
    is Nadi2Error.Network -> "Could not reach the server. Check your connection."
    else -> message
}
