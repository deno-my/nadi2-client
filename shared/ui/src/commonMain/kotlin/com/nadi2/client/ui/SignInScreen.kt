package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nadi2.client.api.AuthCapabilities
import com.nadi2.client.core.AppInfo
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.Nadi2Type
import com.nadi2.client.ui.theme.toTextStyle
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Sign-in: one button per browser sign-in the server offers, and a code sent by email where the
 * server allows it. The server can be changed here, for example to a development server.
 */
@Composable
fun SignInScreen(session: SessionManager, config: Nadi2Config, browserSignInAvailable: Boolean) {
    val colors = Nadi2Theme.colors
    val scope = rememberCoroutineScope()
    var options by remember(config) { mutableStateOf<Nadi2Result<AuthCapabilities>?>(null) }
    var busy by remember { mutableStateOf<Job?>(null) }
    var error by remember(config) { mutableStateOf<String?>(null) }
    var email by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var codeSent by remember(config) { mutableStateOf(false) }
    var editingServer by remember { mutableStateOf(false) }
    var serverInput by remember(config) { mutableStateOf(config.baseUrl) }
    var reload by remember { mutableStateOf(0) }
    var busyLabel by remember { mutableStateOf("") }

    LaunchedEffect(config, reload) {
        options = null
        options = session.signInOptions()
    }

    fun run(label: String, block: suspend () -> Nadi2Result<*>) {
        error = null
        busyLabel = label
        busy = scope.launch {
            val result = block()
            if (result is Nadi2Result.Failure) error = result.error.message
            busy = null
        }
    }

    Box(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Nadi2Spacing.xl, vertical = Nadi2Spacing.xxl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(AppInfo.NAME, color = colors.foreground, fontSize = 40.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(Nadi2Spacing.sm))
            Text(
                "Sign in to continue.",
                color = colors.mutedForeground,
                style = Nadi2Type.body.toTextStyle(),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Nadi2Spacing.xxl))

            val waiting = busy != null
            when (val o = options) {
                null -> CircularProgressIndicator(Modifier.size(28.dp), color = colors.mutedForeground, strokeWidth = 2.dp)
                is Nadi2Result.Failure -> {
                    Text(
                        "Could not reach ${config.baseUrl}. ${o.error.message}",
                        color = colors.destructive,
                        style = Nadi2Type.caption.toTextStyle(),
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(Nadi2Spacing.md))
                    OutlinedButton(onClick = { reload++ }, shape = RoundedCornerShape(Nadi2Radius.card)) { Text("Try again") }
                }
                is Nadi2Result.Success -> {
                    val providers = if (browserSignInAvailable) o.value.browserProviders else emptyList()
                    providers.forEach { provider ->
                        Button(
                            onClick = { run("Continue in your browser…") { session.signInWithBrowser(provider.id) } },
                            enabled = !waiting,
                            modifier = Modifier.fillMaxWidth().heightIn(min = Nadi2Layout.controlHeightXl),
                            shape = RoundedCornerShape(Nadi2Radius.card),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.primaryForeground),
                        ) { Text("Continue with ${provider.name}", style = Nadi2Type.cardTitle.toTextStyle()) }
                        Spacer(Modifier.height(Nadi2Spacing.sm))
                    }
                    val emailCode = o.value.emailCode == true
                    if (providers.isNotEmpty() && emailCode) OrDivider()
                    if (emailCode) {
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text("Email") },
                            singleLine = true,
                            enabled = !waiting && !codeSent,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            shape = RoundedCornerShape(Nadi2Radius.card),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(Nadi2Spacing.sm))
                        if (!codeSent) {
                            OutlinedButton(
                                onClick = {
                                    run("Sending the code…") {
                                        session.sendSignInCode(email).also { if (it is Nadi2Result.Success) codeSent = true }
                                    }
                                },
                                enabled = !waiting && email.contains('@'),
                                modifier = Modifier.fillMaxWidth().heightIn(min = Nadi2Layout.controlHeightXl),
                                shape = RoundedCornerShape(Nadi2Radius.card),
                            ) { Text("Email me a sign-in code") }
                        } else {
                            OutlinedTextField(
                                value = code,
                                onValueChange = { code = it.filter(Char::isLetterOrDigit).take(12) },
                                label = { Text("Code from the email") },
                                singleLine = true,
                                enabled = !waiting,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = RoundedCornerShape(Nadi2Radius.card),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(Nadi2Spacing.sm))
                            Button(
                                onClick = { run("Signing in…") { session.signInWithCode(email, code) } },
                                enabled = !waiting && code.length >= 4,
                                modifier = Modifier.fillMaxWidth().heightIn(min = Nadi2Layout.controlHeightXl),
                                shape = RoundedCornerShape(Nadi2Radius.card),
                                colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.primaryForeground),
                            ) { Text("Sign in") }
                            TextButton(onClick = { codeSent = false; code = "" }, enabled = !waiting) { Text("Use another email") }
                        }
                    }
                    if (providers.isEmpty() && !emailCode) {
                        Text(
                            "This server offers no sign-in this app supports yet.",
                            color = colors.mutedForeground,
                            style = Nadi2Type.caption.toTextStyle(),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            if (waiting) {
                Spacer(Modifier.height(Nadi2Spacing.md))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = colors.mutedForeground, strokeWidth = 2.dp)
                    Text(busyLabel, color = colors.mutedForeground, style = Nadi2Type.caption.toTextStyle())
                    TextButton(onClick = { busy?.cancel(); busy = null }) { Text("Cancel") }
                }
            }
            error?.let {
                Spacer(Modifier.height(Nadi2Spacing.md))
                Text(it, color = colors.destructive, style = Nadi2Type.caption.toTextStyle(), textAlign = TextAlign.Center)
            }

            Spacer(Modifier.height(Nadi2Spacing.xxl))
            if (!editingServer) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Server: ${config.baseUrl}", color = colors.faintForeground, style = Nadi2Type.footnote.toTextStyle())
                    TextButton(onClick = { editingServer = true }, enabled = busy == null) {
                        Text("Change", style = Nadi2Type.footnote.toTextStyle())
                    }
                }
            } else {
                OutlinedTextField(
                    value = serverInput,
                    onValueChange = { serverInput = it },
                    label = { Text("Server address") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    shape = RoundedCornerShape(Nadi2Radius.card),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.fillMaxWidth()) {
                    TextButton(onClick = { serverInput = Nadi2Config.DEFAULT_BASE_URL }) { Text("Default") }
                    TextButton(onClick = { serverInput = Nadi2Config.DEV_BASE_URL }) { Text("This computer") }
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = {
                            scope.launch {
                                when (val r = session.setServer(serverInput)) {
                                    is Nadi2Result.Success -> editingServer = false
                                    is Nadi2Result.Failure -> error = r.error.message
                                }
                            }
                        },
                    ) { Text("Save") }
                }
            }
        }
    }
}

@Composable
private fun OrDivider() {
    val colors = Nadi2Theme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = Nadi2Spacing.md), verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f), color = colors.border)
        Text("or", Modifier.padding(horizontal = Nadi2Spacing.md), color = colors.faintForeground, style = Nadi2Type.caption.toTextStyle())
        HorizontalDivider(Modifier.weight(1f), color = colors.border)
    }
}

/** Shown for an error the person cannot act on beyond retrying. */
internal fun Nadi2Error.userText(): String = when (this) {
    is Nadi2Error.Network -> "Could not reach the server. Check your connection."
    else -> message
}
