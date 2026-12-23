package com.nadi2.client.ui.audit

import androidx.compose.runtime.Composable
import com.nadi2.client.data.audit.AuditActorType
import com.nadi2.client.data.audit.AuditEvent
import com.nadi2.client.data.audit.AuditOutcome
import com.nadi2.client.data.audit.AuditRange
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.audit_account_delete
import com.nadi2.client.ui.resources.audit_account_deleted
import com.nadi2.client.ui.resources.audit_account_off
import com.nadi2.client.ui.resources.audit_account_on
import com.nadi2.client.ui.resources.audit_app_used
import com.nadi2.client.ui.resources.audit_app_used_of
import com.nadi2.client.ui.resources.audit_bot
import com.nadi2.client.ui.resources.audit_bot_email
import com.nadi2.client.ui.resources.audit_decided
import com.nadi2.client.ui.resources.audit_denied
import com.nadi2.client.ui.resources.audit_device_default
import com.nadi2.client.ui.resources.audit_device_linked
import com.nadi2.client.ui.resources.audit_device_paired
import com.nadi2.client.ui.resources.audit_device_removed
import com.nadi2.client.ui.resources.audit_exported
import com.nadi2.client.ui.resources.audit_failed
import com.nadi2.client.ui.resources.audit_identity
import com.nadi2.client.ui.resources.audit_login_changed
import com.nadi2.client.ui.resources.audit_login_changed_of
import com.nadi2.client.ui.resources.audit_login_removed
import com.nadi2.client.ui.resources.audit_login_removed_of
import com.nadi2.client.ui.resources.audit_login_saved
import com.nadi2.client.ui.resources.audit_login_saved_of
import com.nadi2.client.ui.resources.audit_login_shown
import com.nadi2.client.ui.resources.audit_login_shown_of
import com.nadi2.client.ui.resources.audit_login_used
import com.nadi2.client.ui.resources.audit_login_used_of
import com.nadi2.client.ui.resources.audit_org_created
import com.nadi2.client.ui.resources.audit_org_deleted
import com.nadi2.client.ui.resources.audit_org_invited
import com.nadi2.client.ui.resources.audit_org_joined
import com.nadi2.client.ui.resources.audit_org_removed
import com.nadi2.client.ui.resources.audit_org_removed_of
import com.nadi2.client.ui.resources.audit_org_renamed
import com.nadi2.client.ui.resources.audit_org_renamed_of
import com.nadi2.client.ui.resources.audit_org_role
import com.nadi2.client.ui.resources.audit_org_role_of
import com.nadi2.client.ui.resources.audit_org_uninvited
import com.nadi2.client.ui.resources.audit_other
import com.nadi2.client.ui.resources.audit_other_of
import com.nadi2.client.ui.resources.audit_passkey_added
import com.nadi2.client.ui.resources.audit_passkey_changed
import com.nadi2.client.ui.resources.audit_passkey_removed
import com.nadi2.client.ui.resources.audit_password
import com.nadi2.client.ui.resources.audit_plan_cancel
import com.nadi2.client.ui.resources.audit_plan_canceled
import com.nadi2.client.ui.resources.audit_range_3
import com.nadi2.client.ui.resources.audit_range_all
import com.nadi2.client.ui.resources.audit_range_last
import com.nadi2.client.ui.resources.audit_range_this
import com.nadi2.client.ui.resources.audit_refund_asked
import com.nadi2.client.ui.resources.audit_refunded
import com.nadi2.client.ui.resources.audit_reviewed
import com.nadi2.client.ui.resources.audit_reviewed_of
import com.nadi2.client.ui.resources.audit_role_admin
import com.nadi2.client.ui.resources.audit_role_guest
import com.nadi2.client.ui.resources.audit_role_member
import com.nadi2.client.ui.resources.audit_role_owner
import com.nadi2.client.ui.resources.audit_rules
import com.nadi2.client.ui.resources.audit_session
import com.nadi2.client.ui.resources.audit_sign_in
import com.nadi2.client.ui.resources.audit_sign_out
import com.nadi2.client.ui.resources.audit_sign_up
import com.nadi2.client.ui.resources.audit_space_added
import com.nadi2.client.ui.resources.audit_space_added_in
import com.nadi2.client.ui.resources.audit_space_added_of
import com.nadi2.client.ui.resources.audit_space_created
import com.nadi2.client.ui.resources.audit_space_created_of
import com.nadi2.client.ui.resources.audit_space_deleted
import com.nadi2.client.ui.resources.audit_space_deleted_of
import com.nadi2.client.ui.resources.audit_space_invited
import com.nadi2.client.ui.resources.audit_space_invited_space
import com.nadi2.client.ui.resources.audit_space_joined
import com.nadi2.client.ui.resources.audit_space_joined_space
import com.nadi2.client.ui.resources.audit_space_left
import com.nadi2.client.ui.resources.audit_space_left_space
import com.nadi2.client.ui.resources.audit_space_removed
import com.nadi2.client.ui.resources.audit_space_removed_in
import com.nadi2.client.ui.resources.audit_space_removed_of
import com.nadi2.client.ui.resources.audit_space_renamed
import com.nadi2.client.ui.resources.audit_space_renamed_of
import com.nadi2.client.ui.resources.audit_space_uninvited
import com.nadi2.client.ui.resources.audit_space_uninvited_space
import com.nadi2.client.ui.resources.audit_system
import com.nadi2.client.ui.resources.audit_team_size
import com.nadi2.client.ui.resources.audit_team_size_of
import com.nadi2.client.ui.resources.audit_tool
import com.nadi2.client.ui.resources.audit_tool_of
import com.nadi2.client.ui.resources.audit_user
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** A line of the log: its words, and the names in them. */
internal data class AuditPhrase(val words: StringResource, val names: List<String> = emptyList())

/**
 * One sentence for an action, naming what it touched when that is known. With no names it is the
 * action on its own, as the filter lists it. Null for an action this app does not know.
 */
private fun phrase(action: String, target: String? = null, space: String? = null, role: String? = null, size: String? = null): AuditPhrase? {
    fun named(plain: StringResource, of: StringResource, inSpace: StringResource? = null) = when {
        target == null -> AuditPhrase(plain)
        inSpace != null && space != null -> AuditPhrase(inSpace, listOf(target, space))
        else -> AuditPhrase(of, listOf(target))
    }
    fun placed(plain: StringResource, inSpace: StringResource) = if (space == null) AuditPhrase(plain) else AuditPhrase(inSpace, listOf(space))
    return when (action) {
        "tool.call" -> named(Res.string.audit_tool, Res.string.audit_tool_of)
        "approval.auto_reviewed" -> named(Res.string.audit_reviewed, Res.string.audit_reviewed_of)
        "approval.decided" -> AuditPhrase(Res.string.audit_decided)
        "approval.policy.changed" -> AuditPhrase(Res.string.audit_rules)
        "bot_email.policy.changed" -> AuditPhrase(Res.string.audit_bot_email)
        "credential.created" -> named(Res.string.audit_login_saved, Res.string.audit_login_saved_of)
        "credential.changed" -> named(Res.string.audit_login_changed, Res.string.audit_login_changed_of)
        "credential.deleted" -> named(Res.string.audit_login_removed, Res.string.audit_login_removed_of)
        "credential.revealed" -> named(Res.string.audit_login_shown, Res.string.audit_login_shown_of)
        "credential.used" -> named(Res.string.audit_login_used, Res.string.audit_login_used_of)
        "connection.used" -> named(Res.string.audit_app_used, Res.string.audit_app_used_of)
        "auth.sign_up" -> AuditPhrase(Res.string.audit_sign_up)
        "auth.sign_in" -> AuditPhrase(Res.string.audit_sign_in)
        "auth.sign_out" -> AuditPhrase(Res.string.audit_sign_out)
        "auth.session.revoked" -> AuditPhrase(Res.string.audit_session)
        "auth.password.changed" -> AuditPhrase(Res.string.audit_password)
        "auth.passkey.added" -> AuditPhrase(Res.string.audit_passkey_added)
        "auth.passkey.changed" -> AuditPhrase(Res.string.audit_passkey_changed)
        "auth.passkey.removed" -> AuditPhrase(Res.string.audit_passkey_removed)
        "auth.identity.confirmed" -> AuditPhrase(Res.string.audit_identity)
        "auth.account.delete_requested" -> AuditPhrase(Res.string.audit_account_delete)
        "auth.account.deleted" -> AuditPhrase(Res.string.audit_account_deleted)
        "auth.account.deactivated" -> AuditPhrase(Res.string.audit_account_off)
        "auth.account.reactivated" -> AuditPhrase(Res.string.audit_account_on)
        "device.paired" -> AuditPhrase(Res.string.audit_device_paired)
        "device.tied" -> AuditPhrase(Res.string.audit_device_linked)
        "device.revoked" -> AuditPhrase(Res.string.audit_device_removed)
        "device.default_set" -> AuditPhrase(Res.string.audit_device_default)
        "organization.created" -> AuditPhrase(Res.string.audit_org_created)
        "organization.renamed" -> named(Res.string.audit_org_renamed, Res.string.audit_org_renamed_of)
        "organization.deleted" -> AuditPhrase(Res.string.audit_org_deleted)
        "organization.member.joined" -> AuditPhrase(Res.string.audit_org_joined)
        "organization.member.removed" -> named(Res.string.audit_org_removed, Res.string.audit_org_removed_of)
        "organization.member.role_changed" -> if (target != null && role != null) AuditPhrase(Res.string.audit_org_role_of, listOf(target, role)) else AuditPhrase(Res.string.audit_org_role)
        "organization.invitation.created", "organization.invitation.sent" -> AuditPhrase(Res.string.audit_org_invited)
        "organization.invitation.cancelled" -> AuditPhrase(Res.string.audit_org_uninvited)
        "space.created" -> named(Res.string.audit_space_created, Res.string.audit_space_created_of)
        "space.renamed" -> named(Res.string.audit_space_renamed, Res.string.audit_space_renamed_of)
        "space.deleted" -> named(Res.string.audit_space_deleted, Res.string.audit_space_deleted_of)
        "space.team_computer_size_changed" -> if (size != null) AuditPhrase(Res.string.audit_team_size_of, listOf(size)) else AuditPhrase(Res.string.audit_team_size)
        "space.member.added" -> named(Res.string.audit_space_added, Res.string.audit_space_added_of, Res.string.audit_space_added_in)
        "space.member.removed" -> named(Res.string.audit_space_removed, Res.string.audit_space_removed_of, Res.string.audit_space_removed_in)
        "space.member.joined" -> placed(Res.string.audit_space_joined, Res.string.audit_space_joined_space)
        "space.member.left" -> placed(Res.string.audit_space_left, Res.string.audit_space_left_space)
        "space.invite.created" -> placed(Res.string.audit_space_invited, Res.string.audit_space_invited_space)
        "space.invites.cancelled" -> placed(Res.string.audit_space_uninvited, Res.string.audit_space_uninvited_space)
        "audit_log.exported" -> AuditPhrase(Res.string.audit_exported)
        "billing.invoice.refund_requested" -> AuditPhrase(Res.string.audit_refund_asked)
        "billing.invoice.refund_result" -> AuditPhrase(Res.string.audit_refunded)
        "billing.subscriptions.cancel_requested" -> AuditPhrase(Res.string.audit_plan_cancel)
        "billing.subscriptions.canceled" -> AuditPhrase(Res.string.audit_plan_canceled)
        else -> null
    }
}

/** What happened. An action this app does not know still reads as words, never as its code. */
internal fun AuditEvent.phrase(roleName: (String) -> String): AuditPhrase = when (action) {
    // The person is the target, and the label it was recorded with is their new role.
    "organization.member.role_changed" -> phrase(action, targetName, role = targetLabel?.let(roleName))
    "space.team_computer_size_changed" -> phrase(action, size = targetLabel?.uppercase())
    else -> phrase(action, target, spaceName?.trim()?.ifEmpty { null })
} ?: target.let { if (it == null) AuditPhrase(Res.string.audit_other) else AuditPhrase(Res.string.audit_other_of, listOf(it)) }

/** What happened, as one sentence. */
@Composable
internal fun AuditEvent.sentence(): String {
    val roles = mapOf(
        "owner" to stringResource(Res.string.audit_role_owner), "admin" to stringResource(Res.string.audit_role_admin),
        "member" to stringResource(Res.string.audit_role_member), "guest" to stringResource(Res.string.audit_role_guest),
    )
    val phrase = phrase { roles[it] ?: it }
    return stringResource(phrase.words, *phrase.names.toTypedArray())
}

/** An action on its own. One this app does not know goes by its code, which is all that tells it from another. */
@Composable
internal fun auditActionLabel(action: String): String = phrase(action)?.let { stringResource(it.words) } ?: action

internal val AuditRange.label: StringResource get() = when (this) {
    AuditRange.THIS_MONTH -> Res.string.audit_range_this
    AuditRange.LAST_MONTH -> Res.string.audit_range_last
    AuditRange.LAST_3_MONTHS -> Res.string.audit_range_3
    AuditRange.ALL -> Res.string.audit_range_all
}

internal val AuditActorType.label: StringResource get() = when (this) {
    AuditActorType.USER -> Res.string.audit_user
    AuditActorType.BOT -> Res.string.audit_bot
    AuditActorType.SYSTEM -> Res.string.audit_system
}

/** Nothing for what went well. */
internal val AuditOutcome.label: StringResource? get() = when (this) {
    AuditOutcome.SUCCESS -> null
    AuditOutcome.DENIED -> Res.string.audit_denied
    AuditOutcome.FAILURE -> Res.string.audit_failed
}
