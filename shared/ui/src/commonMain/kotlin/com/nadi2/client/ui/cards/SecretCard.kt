package com.nadi2.client.ui.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.inputText
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nadi2.client.data.thread.CardAccess
import com.nadi2.client.data.thread.CardSend
import com.nadi2.client.data.thread.LOGIN_PASSWORD
import com.nadi2.client.data.thread.LOGIN_USERNAME
import com.nadi2.client.data.thread.LOGIN_VALUE_MAX
import com.nadi2.client.data.thread.LoginField
import com.nadi2.client.data.thread.LoginValue
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.SECRET_VALUE_MAX
import com.nadi2.client.data.thread.SecretKind
import com.nadi2.client.data.thread.isOneTimeCode
import com.nadi2.client.ui.LockNote
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.CloseButton
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2Switch
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.*
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.vault.label
import org.jetbrains.compose.resources.stringResource

/**
 * A request for a login or another secret. A login, a payment card and a contact open their form
 * ([onOpenForm]); the others are typed right in the card. [onSend] gets the value once, and the field
 * is emptied then.
 */
@Composable
fun SecretCard(
    card: MessagePart.Secret,
    access: CardAccess,
    sent: CardSend?,
    onOpenForm: () -> Unit,
    onSend: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val open = !card.answered && access == CardAccess.OPEN
    val login = card.kind == SecretKind.LOGIN
    CardShell(
        icon = card.kind.icon,
        title = card.text,
        sub = secretSub(card, open),
        tile = if (login) ({ SiteTile(card) }) else null,
        modifier = modifier,
    ) {
        when {
            card.dismissed -> CardStatus(stringResource(Res.string.card_done_dismissed), good = false)
            // A code, and a login not saved, were used once: nothing is kept.
            card.answered -> CardStatus(stringResource(if (card.kind == SecretKind.CODE || !card.remembered) Res.string.card_done_sent else Res.string.secret_done_saved))
            !open -> CardWaiting(access)
            login -> {
                FlowRow { CardButton(stringResource(Res.string.secret_continue), ButtonVariant.PRIMARY, enabled = sent?.busy != true, onClick = onOpenForm) }
                CardSendLine(sent)
            }
            card.kind.vaultKind != null -> {
                CardButtons {
                    CardButton(stringResource(Res.string.secret_continue), ButtonVariant.PRIMARY, enabled = sent?.busy != true, onClick = onOpenForm)
                    CardButton(stringResource(Res.string.card_dismiss), ButtonVariant.GHOST, enabled = sent?.busy != true, onClick = onDismiss)
                }
                CardSendLine(sent)
            }
            else -> SecretInput(card, sent, onSend, onDismiss)
        }
    }
}

internal val SecretKind.icon: ImageVector
    get() = when (this) {
        SecretKind.CODE -> Nadi2Icons.Smartphone
        SecretKind.CARD -> Nadi2Icons.CreditCard
        SecretKind.CONTACT -> Nadi2Icons.User
        else -> Nadi2Icons.KeyRound
    }

@Composable
private fun CardButtons(content: @Composable () -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) { content() }

/** What the value is for, a site or a kind of Vault item, and what else to know before typing it. */
@Composable
private fun secretSub(card: MessagePart.Secret, open: Boolean): String = card.kind.vaultKind?.let { stringResource(it.label) } ?: listOfNotNull(
    when (card.kind) {
        SecretKind.LOGIN -> card.site
        SecretKind.CODE -> card.site?.let { stringResource(Res.string.secret_code_only, it) }
        else -> card.origin
    },
    if (open && card.sharedBrowser) stringResource(Res.string.secret_shared) else null,
    if (open) card.replaces?.let { stringResource(Res.string.secret_replaces, it) } else null,
).joinToString("\n")

@Composable
private fun SecretInput(card: MessagePart.Secret, sent: CardSend?, onSend: (String) -> Unit, onDismiss: () -> Unit) {
    val value = rememberSecretText()
    val busy = sent?.busy == true
    val code = card.kind == SecretKind.CODE
    val ready = !busy && if (code) isOneTimeCode(value.text.toString()) else value.text.isNotBlank()
    val send = {
        if (ready) {
            val typed = if (card.kind == SecretKind.COMMAND) value.asPasted() else value.oneLine()
            value.forget()
            onSend(typed)
        }
    }
    if (code) card.detail?.let { Text(it, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption) }
    val label = stringResource(
        when (card.kind) {
            SecretKind.API_KEY -> Res.string.secret_api_key
            SecretKind.PASSWORD -> Res.string.secret_password
            SecretKind.COMMAND -> Res.string.vault_value
            else -> Res.string.secret_code
        },
    )
    SecretField(value, label, hidden = true, enabled = !busy, maxLength = SECRET_VALUE_MAX, onSubmit = send)
    LockNote(
        stringResource(
            when (card.kind) {
                SecretKind.CODE -> Res.string.secret_code_note
                // True of a value for commands too: the server takes it out of what a command prints.
                else -> Res.string.secret_key_note
            },
        ),
    )
    CardButtons {
        CardButton(stringResource(if (code) Res.string.secret_continue else Res.string.secret_save), ButtonVariant.PRIMARY, enabled = ready, onClick = send)
        CardButton(stringResource(Res.string.card_dismiss), ButtonVariant.GHOST, enabled = !busy) {
            value.forget()
            onDismiss()
        }
    }
    CardSendLine(sent)
}

// ---- the login form ----

/** What is typed into one login form. It lives only as long as the form is open. */
@Stable
class LoginFormState(val fields: List<LoginField>) {
    val values: List<TextFieldState> = fields.map { TextFieldState() }
    var remember by mutableStateOf(true)

    val complete: Boolean get() = values.all { it.text.isNotBlank() }

    /** The typed values, which the form then no longer holds. */
    fun take(): List<LoginValue> =
        fields.mapIndexed { i, field -> LoginValue(field.label, values[i].oneLine(), field.hidden) }.also { forget() }

    fun forget() = values.forEach { it.forget() }
}

/**
 * The form a login card opens: a sheet on a phone, a dialog on a computer. [onSend] gets the typed
 * values once; after a failure they have to be typed again, since the form keeps no copy.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginFormHost(
    card: MessagePart.Secret,
    sent: CardSend?,
    onSend: (List<LoginValue>, remember: Boolean) -> Unit,
    onDismissRequest: () -> Unit,
    onClose: () -> Unit,
) {
    // Not saved with the screen's state: what is typed must not outlive the form.
    val form = remember(card.fields) { LoginFormState(card.fields) }
    DisposableEffect(form) { onDispose { form.forget() } }
    if (Nadi2Theme.isDesktop) {
        Nadi2Dialog(onClose) { LoginFormCard(card, form, sent, onSend, onDismissRequest, onClose) }
    } else {
        Nadi2BottomSheet(onClose) { LoginFormSheet(card, form, sent, onSend, onDismissRequest, onClose, Modifier.fillMaxHeight(SHEET_HEIGHT)) }
    }
}

/** How much of the screen the form's sheet takes, so the status bar stays clear. */
internal const val SHEET_HEIGHT = 0.927f

@Composable
fun LoginFormCard(
    card: MessagePart.Secret,
    form: LoginFormState,
    sent: CardSend?,
    onSend: (List<LoginValue>, remember: Boolean) -> Unit,
    onDismissRequest: () -> Unit,
    onClose: () -> Unit,
) {
    val actions = loginActions(form, sent, onSend, onDismissRequest, onClose)
    FormDialog(card, actions) { LoginFields(card, form, sent, actions.onSave) }
}

@Composable
fun LoginFormSheet(
    card: MessagePart.Secret,
    form: LoginFormState,
    sent: CardSend?,
    onSend: (List<LoginValue>, remember: Boolean) -> Unit,
    onDismissRequest: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val actions = loginActions(form, sent, onSend, onDismissRequest, onClose)
    FormSheet(card, actions, modifier) { LoginFields(card, form, sent, actions.onSave) }
}

@Composable
private fun loginActions(form: LoginFormState, sent: CardSend?, onSend: (List<LoginValue>, remember: Boolean) -> Unit, onDismissRequest: () -> Unit, onClose: () -> Unit): FormActions {
    val busy = sent?.busy == true
    return FormActions(
        saveLabel = stringResource(if (form.remember) Res.string.secret_save else Res.string.secret_continue), ready = form.complete && !busy, busy = busy,
        onSave = { if (form.complete && !busy) onSend(form.take(), form.remember) }, onDismissRequest = onDismissRequest, onClose = onClose,
    )
}

// ---- the frames of the forms ----

/** The buttons around a form that a card opens. */
internal class FormActions(
    val saveLabel: String,
    /** All that is needed is filled in. */
    val ready: Boolean,
    val busy: Boolean,
    val onSave: () -> Unit,
    val onDismissRequest: () -> Unit,
    val onClose: () -> Unit,
    /** What became of the last send, always in sight; null leaves it to the fields. */
    val status: (@Composable () -> Unit)? = null,
)

/** A form's card on a computer. Its fields scroll between the title and the buttons. */
@Composable
internal fun FormDialog(card: MessagePart.Secret, actions: FormActions, fields: @Composable () -> Unit) {
    DialogSurface(width = 420.dp, padding = PaddingValues(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FormTile(card)
            FormHeading(card, Modifier.weight(1f))
            CloseButton(actions.onClose, Modifier.offset(x = 7.dp))
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(top = 16.dp)) { fields() }
        actions.status?.let { Box(Modifier.padding(top = 12.dp)) { it() } }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            Nadi2Button(
                stringResource(Res.string.secret_dismiss_request), actions.onDismissRequest, Modifier.offset(x = (-8).dp),
                variant = ButtonVariant.GHOST, enabled = !actions.busy, ink = Nadi2Theme.colors.mutedForeground,
            )
            Spacer(Modifier.weight(1f))
            Nadi2Button(stringResource(Res.string.card_cancel), actions.onClose, variant = ButtonVariant.OUTLINE)
            Nadi2Button(actions.saveLabel, actions.onSave, enabled = actions.ready)
        }
    }
}

/** A form's sheet on a phone. Cancel and Save stay at its top, over the keyboard. */
@Composable
internal fun FormSheet(card: MessagePart.Secret, actions: FormActions, modifier: Modifier, fields: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().imePadding()) {
        Row(Modifier.fillMaxWidth().height(50.dp).padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Nadi2Button(stringResource(Res.string.card_cancel), actions.onClose, variant = ButtonVariant.GHOST, height = 44.dp, plain = true)
            Spacer(Modifier.weight(1f))
            Nadi2Button(actions.saveLabel, actions.onSave, size = ButtonSize.SMALL, enabled = actions.ready, pill = true, height = 36.dp)
        }
        actions.status?.let { Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 8.dp)) { it() } }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Row(Modifier.padding(top = 4.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                FormTile(card)
                FormHeading(card, Modifier.weight(1f))
            }
            fields()
            Nadi2Button(
                stringResource(Res.string.secret_dismiss_request), actions.onDismissRequest, Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp, bottom = Nadi2Spacing.lg),
                variant = ButtonVariant.GHOST, size = ButtonSize.SMALL, enabled = !actions.busy, height = 44.dp, plain = true, ink = Nadi2Theme.colors.mutedForeground,
            )
        }
    }
}

@Composable
private fun FormHeading(card: MessagePart.Secret, modifier: Modifier) {
    Column(modifier) {
        Text(
            card.text, Modifier.semantics { heading() }, color = Nadi2Theme.colors.foreground,
            style = if (Nadi2Theme.isDesktop) Nadi2Theme.type.headline else Nadi2Theme.type.body.copy(fontWeight = FontWeight.SemiBold),
        )
        Text(secretSub(card, open = true), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
    }
}

@Composable
private fun LoginFields(card: MessagePart.Secret, form: LoginFormState, sent: CardSend?, onSubmit: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val busy = sent?.busy == true
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    Column(verticalArrangement = Arrangement.spacedBy(if (desktop) 12.dp else 16.dp)) {
        card.fields.forEachIndexed { index, field ->
            val label = when (field.label) {
                LOGIN_USERNAME -> stringResource(Res.string.secret_username)
                LOGIN_PASSWORD -> stringResource(Res.string.secret_password)
                else -> field.label
            }
            Column(verticalArrangement = Arrangement.spacedBy(if (desktop) 6.dp else 8.dp)) {
                FieldLabel(label)
                SecretField(
                    form.values[index], label, hidden = field.hidden, enabled = !busy, maxLength = LOGIN_VALUE_MAX,
                    modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
                    last = index == card.fields.lastIndex, onSubmit = onSubmit,
                )
            }
        }
        val shape = RoundedCornerShape(if (desktop) Nadi2Radius.inset else 16.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .then(if (desktop) Modifier.hairline(colors.cardOutline, shape) else Modifier.background(colors.card))
                .padding(horizontal = if (desktop) 12.dp else 16.dp, vertical = if (desktop) 10.dp else 12.dp),
            horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val vault = stringResource(Res.string.secret_vault)
            Column(Modifier.weight(1f)) {
                Text(vault, color = colors.foreground, style = Nadi2Theme.type.body)
                Text(stringResource(Res.string.secret_vault_note), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
            }
            Nadi2Switch(form.remember, { form.remember = it }, Modifier.semantics { contentDescription = vault }, enabled = !busy)
        }
        LockNote(stringResource(Res.string.secret_login_note))
        CardSendLine(sent)
    }
}

// ---- parts ----

/**
 * A field for a login, key or code. A [hidden] value is only ever dots, with nothing to reveal it and
 * no copy or cut. The keyboard does not learn or correct what is typed in either kind.
 */
@Composable
private fun SecretField(
    state: TextFieldState,
    label: String,
    hidden: Boolean,
    enabled: Boolean,
    maxLength: Int,
    modifier: Modifier = Modifier,
    last: Boolean = true,
    onSubmit: () -> Unit,
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val corner = if (desktop) Nadi2Radius.control else 12.dp
    val shape = RoundedCornerShape(corner)
    val ring = colors.link.copy(alpha = 0.22f)
    val style = Nadi2Theme.type.body.copy(color = colors.foreground)
    val input = modifier.fillMaxWidth().semantics {
        contentDescription = label
        if (hidden) {
            // The text field itself gives assistive technology the value behind the dots.
            val dots = AnnotatedString(DOT.repeat(state.text.length))
            editableText = dots
            inputText = dots
        }
    }
    val limit = InputTransformation.maxLength(maxLength)
    val action = if (last) ImeAction.Done else ImeAction.Next
    val onKey = KeyboardActionHandler { move -> if (last) onSubmit() else move() }
    Box(
        Modifier
            .fillMaxWidth()
            .then(
                if (desktop && focused) {
                    Modifier.drawBehind {
                        val out = 3.dp.toPx()
                        drawRoundRect(ring, Offset(-out, -out), Size(size.width + out * 2, size.height + out * 2), CornerRadius(corner.toPx() + out))
                    }
                } else {
                    Modifier
                },
            )
            .clip(shape)
            .background(if (desktop) colors.dialog else colors.secondary)
            .then(
                when {
                    desktop -> Modifier.hairline(if (focused) colors.link else colors.input, shape)
                    focused -> Modifier.border(2.dp, colors.foreground, shape)
                    else -> Modifier
                },
            )
            .padding(if (desktop) Nadi2Theme.dimens.fieldPadding else PaddingValues(horizontal = 14.dp, vertical = 12.dp))
            .alpha(if (enabled) 1f else 0.6f),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (hidden) {
            BasicSecureTextField(
                state, input, enabled = enabled, inputTransformation = limit,
                textStyle = style.copy(letterSpacing = 2.sp),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = action),
                onKeyboardAction = onKey, interactionSource = interaction, cursorBrush = SolidColor(colors.link),
                // Not even the last typed letter shows for a moment.
                textObfuscationMode = TextObfuscationMode.Hidden,
            )
        } else {
            BasicTextField(
                state, input, enabled = enabled, inputTransformation = limit, textStyle = style,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = action),
                onKeyboardAction = onKey, lineLimits = TextFieldLineLimits.SingleLine, interactionSource = interaction, cursorBrush = SolidColor(colors.link),
            )
        }
    }
}

private const val DOT = "\u2022"

/** Text for a secret: plain `remember`, so it is never written to the screen's saved state, and emptied when it leaves the screen. */
@Composable
private fun rememberSecretText(): TextFieldState {
    val state = remember { TextFieldState() }
    DisposableEffect(state) { onDispose { state.forget() } }
    return state
}

/** Empties the field and its undo history. */
private fun TextFieldState.forget() {
    clearText()
    undoState.clearHistory()
}

/**
 * The value as pasted, each line ending in LF. The field keeps the breaks, and draws a dot for each.
 * A single line goes without the breaks around it, which a copied token often brings along.
 */
private fun TextFieldState.asPasted(): String {
    val lines = text.toString().replace("\r\n", "\n").replace('\r', '\n')
    return if ('\n' in lines.trim()) lines else oneLine()
}

/** A pasted value without its line breaks, which a one-line field cannot show. */
private fun TextFieldState.oneLine(): String = text.filterNot { it == '\n' || it == '\r' }.toString()

private val SiteGreen = Color(0xFF1F7A5C)

/** The tile beside a form's title: the site's initials, or the icon of a Vault item. */
@Composable
private fun FormTile(card: MessagePart.Secret) {
    val colors = Nadi2Theme.colors
    val item = card.kind.vaultKind != null
    Box(
        Modifier.size(if (Nadi2Theme.isDesktop) 30.dp else 34.dp).clip(RoundedCornerShape(9.dp)).then(if (item) Modifier.background(colors.muted) else Modifier),
        contentAlignment = Alignment.Center,
    ) { if (item) Nadi2Icon(card.kind.icon, 17.dp, colors.mutedForeground) else SiteTile(card) }
}

/** A site's initials on green, filling the icon tile. */
@Composable
private fun SiteTile(card: MessagePart.Secret) {
    Box(Modifier.fillMaxSize().background(SiteGreen), contentAlignment = Alignment.Center) {
        val size = if (Nadi2Theme.isDesktop) 12.sp else 14.sp
        Text(siteInitials(card.text, card.site.orEmpty()), color = Color.White, style = Nadi2Theme.type.caption.copy(fontSize = size, fontWeight = FontWeight.Bold))
    }
}

/**
 * Up to two initials: of the words in [title] that the site's address also has ("Penang Hotels" for
 * `penanghotels.example`), or else the first letter of the address.
 */
internal fun siteInitials(title: String, site: String): String {
    val host = site.lowercase()
    val named = title.split(' ').filter { word -> word.length > 2 && word.lowercase() in host }
    val letters = if (named.isEmpty()) host.filter { it.isLetterOrDigit() }.take(1) else named.take(2).joinToString("") { it.take(1) }
    return letters.uppercase()
}
