package com.nadi2.client.ui.vault

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nadi2.client.data.vault.LoginField
import com.nadi2.client.data.vault.VaultAuth
import com.nadi2.client.data.vault.VaultBot
import com.nadi2.client.data.vault.VaultItem
import com.nadi2.client.data.vault.VaultKind
import com.nadi2.client.data.vault.VaultRules
import com.nadi2.client.data.vault.VaultSave
import com.nadi2.client.data.vault.VaultSecret
import com.nadi2.client.ui.forget

/** One value of a login being written. */
@Stable
class LoginFieldEditor(label: String, value: String, hidden: Boolean) {
    val label = TextFieldState(label)
    val value = TextFieldState(value)

    /** Kept as dots, and typed only into password fields. */
    var hidden by mutableStateOf(hidden)
}

/**
 * The form of one item: a new one of [kind], or [item] with the [secret] it starts from. What is
 * protected lives only here, and goes as soon as a save starts.
 */
@Stable
class VaultEditor(
    val kind: VaultKind,
    val item: VaultItem?,
    /** The title [item] is shown with; one that was not changed is not sent, as it may be read from the item itself. */
    private val shownTitle: String,
    secret: VaultSecret?,
    /** What the two fields of a new login are called. */
    loginLabels: Pair<String, String>,
    /** The saved contacts a card can bill to, by name. */
    billable: Set<String>,
    /** The server can limit an item to chosen bots. */
    val limitsBots: Boolean,
) {
    val title = TextFieldState(shownTitle)
    val note = TextFieldState(item?.note.orEmpty())
    var noteShown by mutableStateOf(!item?.note.isNullOrEmpty())
    var policy by mutableStateOf(item?.policy ?: VaultItem.ALLOW)
    var allBots by mutableStateOf(item?.allBots ?: true)
    var botIds by mutableStateOf(item?.botIds.orEmpty())

    val origin = TextFieldState(item?.origin.orEmpty())
    val login = mutableStateListOf<LoginFieldEditor>()
    private val savedKey = secret?.otp.orEmpty()
    val key = TextFieldState(savedKey)
    var keyShown by mutableStateOf(savedKey.isNotEmpty())
    private val savedSites = item?.alsoOn.orEmpty().joinToString(", ")
    val otherSites = TextFieldState(savedSites)
    var otherSitesShown by mutableStateOf(savedSites.isNotEmpty())

    val cardNumber = TextFieldState(secret?.card?.number.orEmpty().chunked(4).joinToString(" "))
    val expiry = TextFieldState(secret?.card?.let { VaultRules.expiryText(it.expMonth, it.expYear) }.orEmpty())
    val code = TextFieldState(secret?.card?.cvc.orEmpty())
    val cardName = TextFieldState(secret?.card?.name.orEmpty())
    var billing by mutableStateOf(secret?.card?.billing?.takeIf { it in billable })

    val contact: Map<String, TextFieldState> = item?.preview?.contact.let { saved ->
        VaultRules.CONTACT_PARTS.keys.associateWith { part ->
            TextFieldState(
                when (part) {
                    "name" -> saved?.name
                    "line1" -> saved?.line1
                    "line2" -> saved?.line2
                    "city" -> saved?.city
                    "region" -> saved?.region
                    "postalCode" -> saved?.postalCode
                    "country" -> saved?.country
                    "phone" -> saved?.phone
                    else -> saved?.email
                }.orEmpty(),
            )
        }
    }

    /** `bearer`, `header` or `basic`. */
    var authType by mutableStateOf(item?.auth?.type?.takeIf { it in API_TYPES } ?: API_TYPES.first())
    val header = TextFieldState(item?.auth?.name.orEmpty())
    val username = TextFieldState(item?.auth?.username.orEmpty())
    val variable = TextFieldState(if (kind == VaultKind.VARIABLE && item != null) VaultRules.variableName(item.name) else "")
    val value = TextFieldState()

    init {
        val saved = secret?.fields?.map { LoginFieldEditor(it.label, it.value, it.hidden) }
        login += saved ?: listOf(LoginFieldEditor(loginLabels.first, "", hidden = false), LoginFieldEditor(loginLabels.second, "", hidden = true))
    }

    val cardDigits: String get() = cardNumber.typed.filter { it.isDigit() }.take(MAX_CARD_DIGITS)
    val keyUnreadable: Boolean get() = key.typed.isNotBlank() && !VaultRules.isAuthenticatorKey(key.typed)
    val sites: VaultRules.OtherSites get() = VaultRules.otherSites(otherSites.typed)
    val variableProblem: VaultRules.VariableProblem? get() = VaultRules.variableProblem(variable.typed)

    /** Only a login asks first; on another kind it stays while it is set. A contact is no secret, so it has none of these. */
    val policies: List<String>
        get() = when {
            kind == VaultKind.CONTACT -> emptyList()
            kind == VaultKind.LOGIN || policy == VaultItem.ASK -> listOf(VaultItem.ALLOW, VaultItem.ASK, VaultItem.BLOCK)
            else -> listOf(VaultItem.ALLOW, VaultItem.BLOCK)
        }

    /** The bots to choose from: those in use, and an archived one the item was limited to. */
    fun choices(bots: List<VaultBot>): List<VaultBot> = bots.filter { !it.archived || it.id in item?.botIds.orEmpty() }

    /** Without a bot it is limited to in the list, that one would be let go of unseen. */
    fun choosesBots(bots: List<VaultBot>): Boolean =
        limitsBots && policy != VaultItem.BLOCK && bots.isNotEmpty() && (allBots || botIds.all { id -> bots.any { it.id == id } })

    fun turnAllBots(on: Boolean, bots: List<VaultBot>) {
        allBots = on
        botIds = if (on) emptyList() else choices(bots).filter { !it.archived }.map { it.id }
    }

    fun turnBot(id: String, on: Boolean) {
        botIds = if (on) (botIds + id).distinct() else botIds - id
    }

    /** What Save sends, or null while something is missing or wrong. */
    fun result(): VaultSave? {
        val saved = item?.name
        return when (kind) {
            VaultKind.LOGIN -> {
                // A key left as it was is not sent: the saved one may be newer than what is shown.
                val newKey = key.typed.takeIf { it != savedKey }
                val value = VaultRules.loginValue(login.map { LoginField(it.label.typed, it.value.typed, it.hidden) }, newKey)
                val others = sites.sites
                if (value == null || others == null || keyUnreadable || origin.typed.isBlank()) null
                else save(saved, origin.typed.trim(), VaultAuth("login"), value, others.takeIf { otherSites.typed != savedSites }, hasKey = !newKey.isNullOrBlank())
            }
            VaultKind.CARD -> VaultRules.cardValue(cardDigits, expiry.typed, code.typed.trim(), cardName.typed, billing)?.let { save(saved, "", VaultAuth("card"), it) }
            VaultKind.CONTACT -> VaultRules.contactValue(contact.mapValues { it.value.typed })?.let { save(saved, "", VaultAuth("contact"), it) }
            VaultKind.API_KEY -> {
                val auth = when (authType) {
                    "header" -> VaultAuth("header", name = header.typed.trim())
                    "basic" -> VaultAuth("basic", username = username.typed.trim())
                    else -> VaultAuth("bearer")
                }
                if (origin.typed.isBlank() || auth.name?.isEmpty() == true || auth.username?.isEmpty() == true || !valueReady) null
                else save(saved, origin.typed.trim(), auth, value.typed.ifEmpty { null })
            }
            VaultKind.VARIABLE -> if (saved == null && variableProblem != null || !valueReady) null else save(saved ?: variable.typed.trim().lowercase(), "", VaultAuth("command"), value.typed.ifEmpty { null })
        }
    }

    /** A saved key or variable keeps its value when the field is left empty. */
    private val valueReady: Boolean get() = value.typed.length <= VaultRules.MAX_VALUE && (value.typed.isNotEmpty() || item != null)

    private fun save(name: String?, origin: String, auth: VaultAuth, value: String?, alsoOn: List<String>? = null, hasKey: Boolean = false): VaultSave {
        val botsChanged = limitsBots && (allBots != (item?.allBots ?: true) || botIds != item?.botIds.orEmpty())
        return VaultSave(
            name, origin, auth, value,
            title = title.typed.trim().takeIf { it != shownTitle },
            note = note.typed.trim().takeIf { noteShown || item != null },
            policy = policy.takeIf { it != (item?.policy ?: VaultItem.ALLOW) },
            allBots = allBots.takeIf { botsChanged }, botIds = botIds.takeIf { botsChanged },
            alsoOn = alsoOn, hasKey = hasKey,
        )
    }

    /** Empties what is protected, with its undo history. The [exceptKey] stays after a failed save, so saving again does not remove it. */
    fun forget(exceptKey: Boolean = false) {
        login.forEach { it.value.forget() }
        listOf(cardNumber, code, value).forEach { it.forget() }
        if (!exceptKey) key.forget()
    }

    /** Empties all of a card or a contact, not only what is protected. */
    fun clear() {
        forget()
        (listOf(expiry, cardName) + contact.values).forEach { it.forget() }
        billing = null
    }

    companion object {
        val API_TYPES = listOf("bearer", "header", "basic")
        private const val MAX_CARD_DIGITS = 19
    }
}

private val TextFieldState.typed: String get() = text.toString()
