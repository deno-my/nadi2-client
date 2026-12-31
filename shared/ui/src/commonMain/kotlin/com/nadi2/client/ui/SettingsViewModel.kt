package com.nadi2.client.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.ViewModel
import com.nadi2.client.data.settings.AppLanguage
import com.nadi2.client.data.settings.AppSettingsStore
import com.nadi2.client.data.settings.Appearance
import com.nadi2.client.data.settings.ChatChoices
import com.nadi2.client.data.settings.ListDensity
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.memory_provider
import com.nadi2.client.ui.resources.rail_artifacts
import com.nadi2.client.ui.resources.rail_usage
import com.nadi2.client.ui.resources.settings_account
import com.nadi2.client.ui.resources.settings_activity_log
import com.nadi2.client.ui.resources.settings_appearance_language
import com.nadi2.client.ui.resources.settings_approvals
import com.nadi2.client.ui.resources.settings_billing
import com.nadi2.client.ui.resources.settings_general
import com.nadi2.client.ui.resources.settings_import
import com.nadi2.client.ui.resources.settings_models
import com.nadi2.client.ui.resources.settings_people
import com.nadi2.client.ui.resources.settings_storage
import com.nadi2.client.ui.resources.settings_vault
import com.nadi2.client.ui.resources.settings_voice
import com.nadi2.client.ui.resources.settings_your_computers
import com.nadi2.client.ui.resources.updates_title
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.StringResource

/** The chat switches kept in the account. Null in one says it was never chosen, or, when saving, that it stays. */
@Immutable
data class AccountChat(
    val modelPicker: Boolean? = null,
    val streamReplies: Boolean? = null,
    /** Alerts that need attention make a sound. Null in one read says the server does not keep it. */
    val sounds: Boolean? = null,
    /** The chat list shows every organization's chats together. Null in one read says there is nothing to put together. */
    val unifiedInbox: Boolean? = null,
    /** Links in chats open without a question first. Null in one read says the server does not keep it. */
    val openLinks: Boolean? = null,
    /** Bots made from now on answer in short messages. Null in one read says the server does not keep it. */
    val shortReplies: Boolean? = null,
)

/** Who is signed in, as far as the app knows yet. */
@Immutable
data class Account(
    val name: String?,
    val email: String?,
    val server: String,
    /** The person's picture; null until the server has one to give, and then a letter stands in. */
    val pictureUrl: String? = null,
    /** The zone the bots tell the time in (`Asia/Kuala_Lumpur`); null when none is saved. */
    val timeZone: String? = null,
    /** The language its emails are in, as a tag; null when none is saved. */
    val language: String? = null,
    /** The chat switches the account keeps; null when the server keeps none. */
    val chat: AccountChat? = null,
    /** The person's id; null until the server answers. */
    val id: String? = null,
    /** Whether the server has calls; null when it does not say. */
    val calls: Boolean? = null,
) {
    val displayName: String get() = name?.takeIf { it.isNotBlank() } ?: email ?: server
}

/** Whose the settings of a [SettingsPage] are: the headings Settings lists its sections under. */
enum class SettingsGroup { YOU, DEVICE, ORGANIZATION }

/**
 * A section of Settings with its own page: an entry of the second sidebar on a computer, and of the list on a phone,
 * under the heading of its [group]. All of them are the account's or this device's; what is of a Space is in the
 * Space's own settings. A new section is a new entry here and its page in [SettingsScreen].
 */
enum class SettingsPage(val title: StringResource, val icon: ImageVector, val group: SettingsGroup = SettingsGroup.YOU) {
    GENERAL(Res.string.settings_general, Nadi2Icons.Settings),
    MODELS(Res.string.settings_models, Nadi2Icons.Cpu),
    APPROVALS(Res.string.settings_approvals, Nadi2Icons.Hand),
    VAULT(Res.string.settings_vault, Nadi2Icons.KeyRound),
    VOICE(Res.string.settings_voice, Nadi2Icons.Volume),

    /** The account's memory provider, which the bots of every Space without its own use. */
    MEMORY(Res.string.memory_provider, Nadi2Icons.Brain),
    COMPUTERS(Res.string.settings_your_computers, Nadi2Icons.Laptop),
    IMPORT(Res.string.settings_import, Nadi2Icons.Import),
    APPEARANCE(Res.string.settings_appearance_language, Nadi2Icons.Palette, SettingsGroup.DEVICE),

    /** Only of an app that updates itself. */
    UPDATES(Res.string.updates_title, Nadi2Icons.CloudDownload, SettingsGroup.DEVICE),
    ORGANIZATION(Res.string.settings_people, Nadi2Icons.Users, SettingsGroup.ORGANIZATION),
    BILLING(Res.string.settings_billing, Nadi2Icons.CreditCard, SettingsGroup.ORGANIZATION),
    STORAGE(Res.string.settings_storage, Nadi2Icons.HardDrive, SettingsGroup.ORGANIZATION),
    ACTIVITY_LOG(Res.string.settings_activity_log, Nadi2Icons.ScrollText, SettingsGroup.ORGANIZATION),

    /** A phone's only, from the card with the person's name; on a computer it is part of General. */
    ACCOUNT(Res.string.settings_account, Nadi2Icons.CircleUser),

    /** A phone's only; a computer has it in the icon bar. */
    USAGE(Res.string.rail_usage, Nadi2Icons.Gauge),

    /** A phone's only; a computer has it in the icon bar. */
    ARTIFACTS(Res.string.rail_artifacts, Nadi2Icons.Layers),
}

/** The sections Settings lists, in order. */
val ListedSettingsPages: List<SettingsPage> = SettingsPage.entries - setOf(SettingsPage.ACCOUNT, SettingsPage.USAGE, SettingsPage.ARTIFACTS)

/** The sections only some servers or some apps have; [SettingsUiState.served] are those shown. */
val ServedSettingsPages: Set<SettingsPage> = setOf(SettingsPage.APPROVALS, SettingsPage.VAULT, SettingsPage.ORGANIZATION, SettingsPage.MEMORY, SettingsPage.VOICE, SettingsPage.COMPUTERS, SettingsPage.STORAGE, SettingsPage.ACTIVITY_LOG, SettingsPage.IMPORT, SettingsPage.UPDATES)

/** A page over General, or over Appearance and language. A computer has only the licences; it chooses the others in their rows. */
enum class GeneralPage { LANGUAGE, TIME_ZONE, LICENCES }

/** Everything the Settings screen shows. */
@Immutable
data class SettingsUiState(
    val account: Account,
    val appearance: Appearance = Appearance.SYSTEM,
    val language: AppLanguage = AppLanguage.ENGLISH,
    /** The languages on offer, in the order shown. */
    val languages: List<AppLanguage> = AppLanguage.entries,
    /** The sections, in the order listed. */
    val pages: List<SettingsPage> = ListedSettingsPages - ServedSettingsPages,
    /** The [ServedSettingsPages] this server and this app have. */
    val served: Set<SettingsPage> = emptySet(),
    /**
     * The section open on a phone, where the sections list is a page of its own; null shows the
     * list. A computer always shows a section beside the list: this one, or the first.
     */
    val openPage: SettingsPage? = null,
    /** The "Sign out?" question is open. */
    val confirmingSignOut: Boolean = false,
    /** Sign-out is under way: the server is revoking the session. */
    val signingOut: Boolean = false,
    /** The account did not take the chosen time zone, so the one before is back. */
    val zoneFailed: Boolean = false,
    /** The zone this device is in. */
    val deviceZone: String? = null,
    /** The page open over a phone's General. */
    val generalPage: GeneralPage? = null,
    val chat: ChatChoices = ChatChoices(),
    /** The account did not take a chat switch, so it is back as it was. */
    val chatFailed: Boolean = false,
    /** The same for the sound of alerts. */
    val soundsFailed: Boolean = false,
    /** The same for opening links and for short replies. */
    val linksFailed: Boolean = false,
    /** The same for the unified inbox. */
    val inboxFailed: Boolean = false,
    val density: ListDensity = ListDensity.COMFORTABLE,
    val haptics: Boolean = true,
    /** A bot can draw matching pictures for the others. */
    val customStyle: Boolean = false,
    val stylingBots: Boolean = false,
    val styleFailed: Boolean = false,
) {
    /** This device's zone, to switch the account to; null while it has it, or when none was read yet. */
    val otherZone: String? get() = deviceZone?.takeIf { account.timeZone != null && it != account.timeZone }

    /** The section a computer shows beside the list. */
    val shownPage: SettingsPage get() = openPage?.takeIf { it in pages } ?: pages.first()
}

/**
 * Settings, for one signed-in session: the account, the theme and language (kept by
 * [settings] across launches, and applied by the whole app at once), and signing out.
 *
 * [loadAccount] fetches the name and email (`GET /me`); until it answers, or when it fails, the
 * account shows the server's name. [signOut] revokes the session on the server and forgets it.
 */
class SettingsViewModel(
    private val settings: AppSettingsStore,
    server: String,
    private val loadAccount: suspend () -> Account?,
    private val signOut: suspend () -> Unit,
    /** Saves the time zone to the account, and answers whether it did. */
    private val saveZone: suspend (zone: String) -> Boolean = { false },
    /** Saves the app's language to the account, which its emails are written in, and answers whether it did. */
    private val saveLanguage: suspend (AppLanguage) -> Boolean = { false },
    /** Saves a chat switch to the account, and answers whether it did. */
    private val saveChat: suspend (AccountChat) -> Boolean = { false },
    private val deviceZone: () -> String = { TimeZone.currentSystemDefault().id },
    /** Where the work runs; closed with the view model. Tests pass their own. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    /** Whether a bot can draw matching pictures for the others. */
    private val loadCustomStyle: suspend () -> Boolean = { false },
    /** Makes that bot and opens its chat, and answers whether it did. The same request makes one bot. */
    private val designBots: suspend (requestId: String) -> Boolean = { false },
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(
        settings.settings.value.let { SettingsUiState(Account(null, null, server), it.appearance, it.language, chat = it.chat, density = it.density, haptics = it.haptics) },
    )

    val state: StateFlow<SettingsUiState> = mutableState.asStateFlow()

    private var zoneChanges = 0
    private var switchChanges = 0
    private var chatChanges = 0
    private var chatSaves = 0
    private val savingChat = Mutex()

    /** The language last sent to the account. */
    private class Report(val language: AppLanguage) {
        var failed = false
    }

    private var report: Report? = null
    private val reporting = Mutex()
    private var accountRead = false
    private var languageChosen = false

    init {
        settings.settings
            .onEach { s -> mutableState.update { it.copy(appearance = s.appearance, language = s.language, chat = s.chat, density = s.density, haptics = s.haptics) } }
            .launchIn(scope)
        readAccount()
    }

    /** Kept until a bot was made, so that trying again does not make a second one. */
    private var designRequest: String? = null

    /** The pictures are the web's other bot style: a new bot draws them, and asks how they should look. */
    @OptIn(ExperimentalUuidApi::class)
    fun makeCustomStyle() {
        if (state.value.stylingBots) return
        val request = designRequest ?: Uuid.random().toString().also { designRequest = it }
        mutableState.update { it.copy(stylingBots = true, styleFailed = false) }
        scope.launch {
            val made = designBots(request)
            if (made) designRequest = null
            mutableState.update { it.copy(stylingBots = false, styleFailed = !made) }
        }
    }

    fun setDensity(density: ListDensity) = settings.setDensity(density)

    fun setHaptics(on: Boolean) = settings.setHaptics(on)

    fun setAppearance(appearance: Appearance) = settings.setAppearance(appearance)

    fun setLanguage(language: AppLanguage) {
        languageChosen = true
        settings.setLanguage(language)
        reportLanguage()
    }

    /** The app is in front again: a language that could not be saved is tried again. */
    fun returned() = reportLanguage()

    /** Keeps the account's language the app's, so its emails are written in it. */
    private fun reportLanguage() {
        if (!accountRead) return
        val language = settings.settings.value.language
        val saved = state.value.account.language
        val last = report
        if (if (last != null) last.language == language && !last.failed else language.tag == saved) return
        // A language this app is not written in was chosen on the web, and stays until one is chosen here.
        if (!languageChosen && saved != null && AppLanguage.fromTag(saved) == null) return
        val next = Report(language)
        report = next
        // One after the other, so the last choice is what the account keeps.
        scope.launch { reporting.withLock { if (report === next) next.failed = !saveLanguage(language) } }
    }

    /** Reads the account again, as when Settings opens: its time zone may have been set since, here or on another device. */
    fun readAccount() {
        val before = zoneChanges
        val switchesBefore = switchChanges
        val chatBefore = chatChanges.takeIf { chatSaves == 0 }
        scope.launch {
            mutableState.update { it.copy(deviceZone = deviceZone()) }
            launch { loadCustomStyle().let { can -> mutableState.update { it.copy(customStyle = can) } } }
            val account = runCatching { loadAccount() }.getOrNull() ?: return@launch
            // A zone chosen meanwhile is newer than the one read.
            mutableState.update {
                var read = if (zoneChanges == before) account else account.copy(timeZone = it.account.timeZone)
                if (switchChanges != switchesBefore) read = read.copy(chat = read.chat?.copy(sounds = it.account.chat?.sounds, unifiedInbox = it.account.chat?.unifiedInbox, openLinks = it.account.chat?.openLinks, shortReplies = it.account.chat?.shortReplies))
                it.copy(account = read)
            }
            accountRead = true
            if (chatBefore == chatChanges) account.chat?.let { saved ->
                val chat = settings.settings.value.chat
                settings.setChat(chat.copy(modelPicker = saved.modelPicker ?: chat.modelPicker, streamReplies = saved.streamReplies ?: chat.streamReplies))
            }
            reportLanguage()
        }
    }

    /** Applies at once. The switches the account keeps are saved to it, and go back when that fails. */
    fun setChat(chat: ChatChoices) {
        val before = settings.settings.value.chat
        settings.setChat(chat)
        // At once, so a second switch pressed right after builds on this one.
        mutableState.update { it.copy(chat = chat) }
        val change = AccountChat(chat.modelPicker.takeIf { it != before.modelPicker }, chat.streamReplies.takeIf { it != before.streamReplies })
        // A server that keeps none leaves them on this device.
        if (change == AccountChat() || (accountRead && state.value.account.chat == null)) return
        chatChanges++
        chatSaves++
        mutableState.update { it.copy(chatFailed = false) }
        scope.launch {
            try {
                // One after the other, so the last choice is what the account keeps.
                if (savingChat.withLock { saveChat(change) }) return@launch
                // A newer choice is not undone by an older one that failed.
                val now = settings.settings.value.chat
                settings.setChat(
                    now.copy(
                        modelPicker = if (now.modelPicker == change.modelPicker) before.modelPicker else now.modelPicker,
                        streamReplies = if (now.streamReplies == change.streamReplies) before.streamReplies else now.streamReplies,
                    ),
                )
                mutableState.update { it.copy(chatFailed = true) }
            } finally {
                chatSaves--
            }
        }
    }

    /** Whether alerts that need attention make a sound. */
    fun setSounds(on: Boolean) = setAccountSwitch(on, { it.sounds }, { chat, value -> chat.copy(sounds = value) }) { s, failed -> s.copy(soundsFailed = failed) }

    /** Whether links in chats open without a question first. */
    fun setOpenLinks(on: Boolean) = setAccountSwitch(on, { it.openLinks }, { chat, value -> chat.copy(openLinks = value) }) { s, failed -> s.copy(linksFailed = failed) }

    /** Whether bots made from now on answer in short messages. */
    fun setShortReplies(on: Boolean) = setAccountSwitch(on, { it.shortReplies }, { chat, value -> chat.copy(shortReplies = value) }) { s, failed -> s.copy(linksFailed = failed) }

    /** Whether the chat list shows the chats of every organization together. */
    fun setUnifiedInbox(on: Boolean) = setAccountSwitch(on, { it.unifiedInbox }, { chat, value -> chat.copy(unifiedInbox = value) }) { s, failed -> s.copy(inboxFailed = failed) }

    /** Shows it at once, and puts it back when it could not be saved. A switch the account does not have does nothing. */
    private fun setAccountSwitch(on: Boolean, read: (AccountChat) -> Boolean?, write: (AccountChat, Boolean) -> AccountChat, note: (SettingsUiState, Boolean) -> SettingsUiState) {
        val before = state.value.account.chat?.let(read) ?: return
        if (on == before) return
        fun show(on: Boolean, failed: Boolean) = mutableState.update { note(it.copy(account = it.account.copy(chat = it.account.chat?.let { chat -> write(chat, on) })), failed) }
        switchChanges++
        show(on, failed = false)
        scope.launch {
            // One after the other, so the last choice is what the account keeps.
            val saved = savingChat.withLock { saveChat(write(AccountChat(), on)) }
            if (!saved && state.value.account.chat?.let(read) == on) show(before, failed = true)
        }
    }

    /** Shows the zone at once, and puts the old one back when it could not be saved. */
    fun setTimeZone(zone: String) {
        val before = state.value.account.timeZone
        if (zone == before) return
        fun show(zone: String?, failed: Boolean) = mutableState.update { it.copy(account = it.account.copy(timeZone = zone), zoneFailed = failed) }
        zoneChanges++
        show(zone, failed = false)
        scope.launch {
            // A newer choice is not undone by an older one that failed.
            if (!saveZone(zone) && state.value.account.timeZone == zone) show(before, failed = true)
        }
    }

    fun openGeneral(page: GeneralPage) = mutableState.update { it.copy(generalPage = page) }

    /** Back to a phone's General; false when it already shows. */
    fun closeGeneral(): Boolean = (state.value.generalPage != null).also { mutableState.update { it.copy(generalPage = null) } }

    fun openPage(page: SettingsPage) = mutableState.update { it.copy(openPage = page, generalPage = null) }

    /** The server has these of the [ServedSettingsPages]. */
    fun serve(pages: Set<SettingsPage>) = mutableState.update { it.copy(served = pages, pages = ListedSettingsPages.filter { page -> page !in ServedSettingsPages || page in pages }) }

    /** Back from a section to the sections list. */
    fun closePage() = mutableState.update { it.copy(openPage = null, generalPage = null) }

    fun requestSignOut() = mutableState.update { if (it.signingOut) it else it.copy(confirmingSignOut = true) }

    fun cancelSignOut() = mutableState.update { it.copy(confirmingSignOut = false) }

    fun confirmSignOut() {
        if (state.value.signingOut) return
        mutableState.update { it.copy(confirmingSignOut = false, signingOut = true) }
        scope.launch {
            try {
                signOut()
            } finally {
                mutableState.update { it.copy(signingOut = false) }
            }
        }
    }
}
