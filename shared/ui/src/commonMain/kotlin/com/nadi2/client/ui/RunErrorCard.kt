package com.nadi2.client.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.RunError
import com.nadi2.client.data.thread.RunErrorBackups
import com.nadi2.client.data.thread.RunErrorKind
import com.nadi2.client.data.thread.RunErrorPeriod
import com.nadi2.client.data.thread.RunErrorProvider
import com.nadi2.client.data.thread.RunErrorRecovery
import com.nadi2.client.data.thread.RunErrorSummary
import com.nadi2.client.data.thread.RunFailure
import com.nadi2.client.data.thread.runErrorOf
import com.nadi2.client.ui.components.ErrorCard
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.billing_add_credit
import com.nadi2.client.ui.resources.billing_resubscribe
import com.nadi2.client.ui.resources.chat_bot_fallback_name
import com.nadi2.client.ui.resources.chat_failure_stopped_text
import com.nadi2.client.ui.resources.chat_failure_stopped_title
import com.nadi2.client.ui.resources.chat_failure_unfinished_title
import com.nadi2.client.ui.resources.chat_failure_unreachable_title
import com.nadi2.client.ui.resources.run_error_access_denied
import com.nadi2.client.ui.resources.run_error_api_key_rejected
import com.nadi2.client.ui.resources.run_error_backups_failed
import com.nadi2.client.ui.resources.run_error_backups_not_usable
import com.nadi2.client.ui.resources.run_error_backups_some_failed
import com.nadi2.client.ui.resources.run_error_cannot_run_model
import com.nadi2.client.ui.resources.run_error_choose_model
import com.nadi2.client.ui.resources.run_error_computer_credit_text
import com.nadi2.client.ui.resources.run_error_computer_credit_title
import com.nadi2.client.ui.resources.run_error_computer_unavailable
import com.nadi2.client.ui.resources.run_error_connect_ai
import com.nadi2.client.ui.resources.run_error_connect_model
import com.nadi2.client.ui.resources.run_error_context_too_small
import com.nadi2.client.ui.resources.run_error_conversation_too_long
import com.nadi2.client.ui.resources.run_error_credit_limit_daily
import com.nadi2.client.ui.resources.run_error_credit_limit_monthly
import com.nadi2.client.ui.resources.run_error_credit_limit_none
import com.nadi2.client.ui.resources.run_error_credit_limit_weekly
import com.nadi2.client.ui.resources.run_error_credits_exhausted
import com.nadi2.client.ui.resources.run_error_credits_not_chosen
import com.nadi2.client.ui.resources.run_error_dropped_from_credits
import com.nadi2.client.ui.resources.run_error_endpoint_paused
import com.nadi2.client.ui.resources.run_error_image_limit
import com.nadi2.client.ui.resources.run_error_images_unknown
import com.nadi2.client.ui.resources.run_error_images_unreadable
import com.nadi2.client.ui.resources.run_error_key_limit_daily
import com.nadi2.client.ui.resources.run_error_key_limit_monthly
import com.nadi2.client.ui.resources.run_error_key_limit_none
import com.nadi2.client.ui.resources.run_error_key_limit_weekly
import com.nadi2.client.ui.resources.run_error_key_rejected
import com.nadi2.client.ui.resources.run_error_model_not_connected
import com.nadi2.client.ui.resources.run_error_needs_ai_own
import com.nadi2.client.ui.resources.run_error_needs_ai_text
import com.nadi2.client.ui.resources.run_error_needs_ai_title
import com.nadi2.client.ui.resources.run_error_no_credit_text
import com.nadi2.client.ui.resources.run_error_no_credit_title
import com.nadi2.client.ui.resources.run_error_no_model
import com.nadi2.client.ui.resources.run_error_not_on_credits
import com.nadi2.client.ui.resources.run_error_output_cut
import com.nadi2.client.ui.resources.run_error_overloaded
import com.nadi2.client.ui.resources.run_error_pinned_not_connected
import com.nadi2.client.ui.resources.run_error_plan_ended
import com.nadi2.client.ui.resources.run_error_provider_error
import com.nadi2.client.ui.resources.run_error_provider_request_too_large
import com.nadi2.client.ui.resources.run_error_rate_limited
import com.nadi2.client.ui.resources.run_error_replace_key
import com.nadi2.client.ui.resources.run_error_request_limit
import com.nadi2.client.ui.resources.run_error_request_too_large
import com.nadi2.client.ui.resources.run_error_resets
import com.nadi2.client.ui.resources.run_error_sign_in_expired
import com.nadi2.client.ui.resources.run_error_something_wrong
import com.nadi2.client.ui.resources.run_error_spending_limit_daily
import com.nadi2.client.ui.resources.run_error_spending_limit_monthly
import com.nadi2.client.ui.resources.run_error_spending_limit_none
import com.nadi2.client.ui.resources.run_error_spending_limit_weekly
import com.nadi2.client.ui.resources.run_error_too_slow
import com.nadi2.client.ui.resources.run_error_tool_result_too_large
import com.nadi2.client.ui.resources.run_error_unpriced
import com.nadi2.client.ui.resources.run_error_unreachable
import com.nadi2.client.ui.resources.run_error_unusable_response
import com.nadi2.client.ui.resources.run_error_your_anthropic
import com.nadi2.client.ui.resources.run_error_your_openai
import com.nadi2.client.ui.resources.run_error_your_openrouter
import com.nadi2.client.ui.resources.run_error_your_provider
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** What a failed reply's card can do about it. Each is null where this chat or person cannot. */
data class RunErrorFixes(
    /** Shows the bot's models, to pick another one. */
    val onChooseModel: ((botId: String?) -> Unit)? = null,
    /** Opens the model connections. */
    val onConnect: (() -> Unit)? = null,
    val onAddCredit: (() -> Unit)? = null,
    val onResubscribe: (() -> Unit)? = null,
)

/**
 * A reply that failed: why, in the person's own language, the one thing that fixes it (another
 * model, a connection, credit, the plan), and the original words behind Details. Try again is
 * offered only when the same model may work the next time.
 */
@Composable
internal fun FailedReply(failure: RunFailure, fixes: RunErrorFixes, onRetry: () -> Unit, botName: String? = null) {
    val error = remember(failure.message) { runErrorOf(failure.message) }
    val stopped = remember(failure.message) { STOPPED.containsMatchIn(failure.message) }
    var details by remember { mutableStateOf(false) }
    // Credit that ran out is told as that. Who has not chosen an AI yet is asked to connect one.
    val noCredit = error.summary == RunErrorSummary.CREDITS_EXHAUSTED
    val needsAi = error.summary == RunErrorSummary.CREDITS_NOT_CHOSEN
    val title = if (noCredit && !stopped) stringResource(Res.string.run_error_no_credit_title, botName ?: stringResource(Res.string.chat_bot_fallback_name)) else stringResource(
        when {
            stopped -> Res.string.chat_failure_stopped_title
            needsAi -> Res.string.run_error_needs_ai_title
            error.summary == RunErrorSummary.COMPUTER_CREDIT -> Res.string.run_error_computer_credit_title
            error.summary == RunErrorSummary.UNREACHABLE -> Res.string.chat_failure_unreachable_title
            else -> Res.string.chat_failure_unfinished_title
        },
    )
    val text = when {
        stopped -> stringResource(Res.string.chat_failure_stopped_text)
        noCredit -> stringResource(Res.string.run_error_no_credit_text)
        needsAi -> stringResource(if (fixes.onAddCredit != null) Res.string.run_error_needs_ai_text else Res.string.run_error_needs_ai_own)
        else -> error.text()
    }
    val actions = if (stopped) emptyList() else error.actions(fixes, failure.botId)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ErrorCard(
            title, text,
            onRetry = if (failure.retryable && (stopped || error.offersRetry)) onRetry else null,
            onDetails = if (text != error.details && !noCredit) ({ details = !details }) else null,
            actions = actions,
        )
        if (details) SelectionContainer {
            Text(error.details, Modifier.padding(horizontal = Nadi2Spacing.lg), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
        }
    }
}

/** What fixes it, each a label and what it does, the likeliest first. */
@Composable
internal fun RunError.actions(fixes: RunErrorFixes, botId: String?): List<Pair<String, () -> Unit>> {
    val noCredit = summary == RunErrorSummary.CREDITS_EXHAUSTED
    val needsAi = summary == RunErrorSummary.CREDITS_NOT_CHOSEN
    val connect = stringResource(
        when {
            needsAi || noCredit -> Res.string.run_error_connect_ai
            kind == RunErrorKind.AUTH -> Res.string.run_error_replace_key
            else -> Res.string.run_error_connect_model
        },
    )
    val choose = stringResource(Res.string.run_error_choose_model)
    val credit = stringResource(Res.string.billing_add_credit)
    val resubscribe = stringResource(Res.string.billing_resubscribe)
    return when (recovery) {
        RunErrorRecovery.MODEL -> listOf(fixes.onChooseModel?.let { pick -> choose to { pick(botId) } })
        RunErrorRecovery.CONNECTION -> {
            val connects = fixes.onConnect?.let { connect to it }
            val adds = fixes.onAddCredit?.takeIf { needsAi || noCredit }?.let { credit to it }
            if (noCredit) listOf(adds, connects) else listOf(connects, adds)
        }
        RunErrorRecovery.CREDIT -> listOf(fixes.onAddCredit?.let { credit to it })
        RunErrorRecovery.SUBSCRIPTION -> listOf(fixes.onResubscribe?.let { resubscribe to it })
        null -> emptyList()
    }.filterNotNull()
}

/** A run somebody stopped, which is not the provider's doing. */
private val STOPPED = Regex("""^(?:the )?(?:run|reply)\b.{0,20}\b(?:cancell?ed|stopped)\b|^cancell?ed\b""", RegexOption.IGNORE_CASE)

/** What happened, in the person's language. */
@Composable
internal fun RunError.text(): String {
    val who = stringResource(
        when (provider) {
            RunErrorProvider.OPENROUTER -> Res.string.run_error_your_openrouter
            RunErrorProvider.OPENAI -> Res.string.run_error_your_openai
            RunErrorProvider.ANTHROPIC -> Res.string.run_error_your_anthropic
            RunErrorProvider.OTHER -> Res.string.run_error_your_provider
        },
    )
    var text = when {
        summary == RunErrorSummary.AS_SAID -> details
        summary == RunErrorSummary.COMPUTER_CREDIT -> stringResource(Res.string.run_error_computer_credit_text, values[0], values[1])
        values.isNotEmpty() -> stringResource(resource(), values[0])
        else -> stringResource(resource(), who)
    }
    resetAt?.let {
        val day = it.toLocalDateTime(TimeZone.UTC).date
        text = stringResource(Res.string.run_error_resets, text, chatTimeLabels().date(day, withYear = false))
    }
    return when (backups) {
        RunErrorBackups.FAILED -> stringResource(Res.string.run_error_backups_failed, text)
        RunErrorBackups.NOT_USABLE -> stringResource(Res.string.run_error_backups_not_usable, text)
        RunErrorBackups.SOME_FAILED -> stringResource(Res.string.run_error_backups_some_failed, text)
        null -> text
    }
}

private fun RunError.resource(): StringResource = when (summary) {
    RunErrorSummary.REQUEST_LIMIT -> Res.string.run_error_request_limit
    RunErrorSummary.IMAGES_UNKNOWN -> Res.string.run_error_images_unknown
    RunErrorSummary.IMAGES_UNREADABLE -> Res.string.run_error_images_unreadable
    RunErrorSummary.IMAGE_LIMIT -> Res.string.run_error_image_limit
    RunErrorSummary.NO_MODEL -> Res.string.run_error_no_model
    RunErrorSummary.SIGN_IN_EXPIRED -> Res.string.run_error_sign_in_expired
    RunErrorSummary.CREDITS_NOT_CHOSEN -> Res.string.run_error_credits_not_chosen
    RunErrorSummary.CREDITS_EXHAUSTED -> Res.string.run_error_credits_exhausted
    RunErrorSummary.UNPRICED -> Res.string.run_error_unpriced
    RunErrorSummary.NOT_ON_CREDITS -> Res.string.run_error_not_on_credits
    RunErrorSummary.DROPPED_FROM_CREDITS -> Res.string.run_error_dropped_from_credits
    RunErrorSummary.MODEL_NOT_CONNECTED -> Res.string.run_error_model_not_connected
    RunErrorSummary.PINNED_NOT_CONNECTED -> Res.string.run_error_pinned_not_connected
    RunErrorSummary.KEY_REJECTED -> Res.string.run_error_key_rejected
    RunErrorSummary.PROVIDER_ERROR -> Res.string.run_error_provider_error
    RunErrorSummary.RATE_LIMITED -> Res.string.run_error_rate_limited
    RunErrorSummary.API_KEY_REJECTED -> Res.string.run_error_api_key_rejected
    RunErrorSummary.CANNOT_RUN_MODEL -> Res.string.run_error_cannot_run_model
    RunErrorSummary.ACCESS_DENIED -> Res.string.run_error_access_denied
    RunErrorSummary.UNUSABLE_RESPONSE -> Res.string.run_error_unusable_response
    RunErrorSummary.OUTPUT_CUT -> Res.string.run_error_output_cut
    RunErrorSummary.CONTEXT_TOO_SMALL -> Res.string.run_error_context_too_small
    RunErrorSummary.REQUEST_TOO_LARGE -> Res.string.run_error_request_too_large
    RunErrorSummary.PROVIDER_REQUEST_TOO_LARGE -> Res.string.run_error_provider_request_too_large
    RunErrorSummary.CONVERSATION_TOO_LONG -> Res.string.run_error_conversation_too_long
    RunErrorSummary.TOOL_RESULT_TOO_LARGE -> Res.string.run_error_tool_result_too_large
    RunErrorSummary.ENDPOINT_PAUSED -> Res.string.run_error_endpoint_paused
    RunErrorSummary.TOO_SLOW -> Res.string.run_error_too_slow
    RunErrorSummary.UNREACHABLE -> Res.string.run_error_unreachable
    RunErrorSummary.OVERLOADED -> Res.string.run_error_overloaded
    RunErrorSummary.PLAN_ENDED -> Res.string.run_error_plan_ended
    RunErrorSummary.COMPUTER_UNAVAILABLE -> Res.string.run_error_computer_unavailable
    RunErrorSummary.SOMETHING_WRONG -> Res.string.run_error_something_wrong
    RunErrorSummary.KEY_LIMIT -> when (period) {
        RunErrorPeriod.NONE -> Res.string.run_error_key_limit_none
        RunErrorPeriod.DAILY -> Res.string.run_error_key_limit_daily
        RunErrorPeriod.WEEKLY -> Res.string.run_error_key_limit_weekly
        RunErrorPeriod.MONTHLY -> Res.string.run_error_key_limit_monthly
    }
    RunErrorSummary.CREDIT_LIMIT -> when (period) {
        RunErrorPeriod.NONE -> Res.string.run_error_credit_limit_none
        RunErrorPeriod.DAILY -> Res.string.run_error_credit_limit_daily
        RunErrorPeriod.WEEKLY -> Res.string.run_error_credit_limit_weekly
        RunErrorPeriod.MONTHLY -> Res.string.run_error_credit_limit_monthly
    }
    RunErrorSummary.SPENDING_LIMIT -> when (period) {
        RunErrorPeriod.NONE -> Res.string.run_error_spending_limit_none
        RunErrorPeriod.DAILY -> Res.string.run_error_spending_limit_daily
        RunErrorPeriod.WEEKLY -> Res.string.run_error_spending_limit_weekly
        RunErrorPeriod.MONTHLY -> Res.string.run_error_spending_limit_monthly
    }
    RunErrorSummary.COMPUTER_CREDIT, RunErrorSummary.AS_SAID -> error("These have words of their own")
}
