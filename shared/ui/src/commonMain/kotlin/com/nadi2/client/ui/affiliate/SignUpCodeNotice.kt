package com.nadi2.client.ui.affiliate

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import com.nadi2.client.data.affiliate.AffiliateApi
import com.nadi2.client.data.affiliate.AffiliateRefusal
import com.nadi2.client.data.affiliate.AppApiAffiliate
import com.nadi2.client.data.affiliate.SignUpCode
import com.nadi2.client.data.affiliate.SignUpCodeAnswer
import com.nadi2.client.data.affiliate.refusal
import com.nadi2.client.data.affiliate.AFFILIATE_CODE_LENGTH
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.ui.artifacts.ArtifactNotice
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.dialogTitleStyle
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.signup_code_added
import com.nadi2.client.ui.resources.signup_code_kept
import com.nadi2.client.ui.resources.signup_code_later
import com.nadi2.client.ui.resources.signup_code_ok
import com.nadi2.client.ui.resources.signup_code_refused
import com.nadi2.client.ui.resources.signup_code_wrong
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The account exists: adds the referral code typed while signing up, and says what became of it. Nothing waits for it. */
@Composable
internal fun SignUpCodeNotice(session: SessionManager, preferences: LocalPreferences, modifier: Modifier = Modifier) {
    val kept = remember(preferences) { SignUpCode(preferences) }
    var answer by remember { mutableStateOf<SignUpCodeAnswer?>(null) }
    LaunchedEffect(kept) { answer = addSignUpCode(kept, AppApiAffiliate(session.appTransport()), { session.appApi().me().map { it.email } }) }
    // It is not for who signs in here next.
    DisposableEffect(kept) { onDispose { if ((session.state.value as? SessionState.SignedOut)?.refused == false) kept.clearTheirs() } }
    val dismiss = { answer = null }
    ArtifactNotice(if (answer == SignUpCodeAnswer.Added) stringResource(Res.string.signup_code_added) else null, dismiss, modifier)
    (answer as? SignUpCodeAnswer.Refused)?.let { refused -> Nadi2Dialog(dismiss) { SignUpCodeRefused(refused, dismiss) } }
}

/** Sends the code again a few times while the server does not say. After that the next start of the app does. */
internal suspend fun addSignUpCode(kept: SignUpCode, api: AffiliateApi, email: suspend () -> Nadi2Result<String>, waits: List<Long> = listOf(0, 3_000, 15_000, 60_000)): SignUpCodeAnswer? {
    for (wait in waits) {
        delay(wait)
        val answer = kept.add(api, email)
        if (answer != SignUpCodeAnswer.Later) return answer
    }
    return null
}

@Composable
internal fun SignUpCodeRefused(refused: SignUpCodeAnswer.Refused, onDismiss: () -> Unit) = DialogSurface {
    val desktop = Nadi2Theme.isDesktop
    Text(stringResource(Res.string.signup_code_refused), Modifier.semantics { heading() }, color = Nadi2Theme.colors.foreground, style = dialogTitleStyle)
    Text(
        refused.error?.affiliateText() ?: stringResource(Res.string.signup_code_wrong, AFFILIATE_CODE_LENGTH.first, AFFILIATE_CODE_LENGTH.last),
        Modifier.padding(top = Nadi2Spacing.sm), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.secondary,
    )
    // A closed program takes no code later either.
    val days = refused.windowDays?.takeIf { refused.error?.refusal != AffiliateRefusal.PROGRAM_CLOSED }
    Text(
        listOfNotNull(stringResource(Res.string.signup_code_kept), days?.let { pluralStringResource(Res.plurals.signup_code_later, it, it) }).joinToString(" "),
        Modifier.padding(top = Nadi2Spacing.sm, bottom = Nadi2Spacing.lg), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { Nadi2Button(stringResource(Res.string.signup_code_ok), onDismiss, pill = !desktop) }
}
