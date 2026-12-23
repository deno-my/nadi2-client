package com.nadi2.client.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.signin_code
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

private const val DIGITS = 6

/** Only digits are kept, so a code copied with spaces round it, or in it, pastes as it should. */
private val DigitsOnly = InputTransformation {
    val digits = toString().filter { it in '0'..'9' }.take(DIGITS)
    if (digits != toString()) replace(0, length, digits)
}

/** A box for each digit of an emailed code. It is one field, so a code pastes and fills in whole. The last digit, or Return, is [onDone]. */
@Composable
fun CodeField(state: TextFieldState, onDone: () -> Unit, centered: Boolean = true) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val focus = remember { FocusRequester() }
    val name = stringResource(Res.string.signin_code)
    val done by rememberUpdatedState(onDone)
    LaunchedEffect(Unit) { focus.requestFocus() }
    // Pressing the button is left to the person once a code was refused and is typed over.
    LaunchedEffect(state) {
        var before = state.text.length
        snapshotFlow { state.text.length }.collect { length ->
            if (length == DIGITS && before < DIGITS) done()
            before = length
        }
    }
    BasicTextField(
        state,
        Modifier.fillMaxWidth().focusRequester(focus).semantics {
            contentDescription = name
            contentType = ContentType.SmsOtpCode
        },
        inputTransformation = DigitsOnly,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Go),
        onKeyboardAction = { if (state.text.length == DIGITS) onDone() },
        lineLimits = TextFieldLineLimits.SingleLine,
        interactionSource = interaction,
        decorator = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (desktop) 8.dp else 9.dp, if (centered) Alignment.CenterHorizontally else Alignment.Start)) {
                val shape = RoundedCornerShape(if (desktop) 8.dp else 12.dp)
                repeat(DIGITS) { at ->
                    val here = focused && at == state.text.length
                    Box(
                        Modifier.size(if (desktop) 40.dp else 46.dp, if (desktop) 44.dp else 54.dp).clip(shape).background(colors.dialog).hairline(if (here) colors.link else colors.input, shape, if (here) 2.dp else 1.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val digit = state.text.getOrNull(at)
                        if (digit != null) Text(digit.toString(), color = colors.foreground, style = Nadi2Theme.type.body.copy(fontSize = if (desktop) 18.sp else 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold))
                        else if (here) Box(Modifier.width(1.5.dp).height(if (desktop) 20.dp else 26.dp).background(colors.link))
                    }
                }
            }
        },
    )
}
