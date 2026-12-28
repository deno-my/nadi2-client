package com.nadi2.client.ui

import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.settings.AppLanguage
import com.nadi2.client.data.settings.AppSettingsStore
import com.nadi2.client.data.settings.Appearance
import com.nadi2.client.data.settings.ChatChoices
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

private val AINA = Account("Aina Rahman", "aina@example.com", "127.0.0.1:3100")

class SettingsViewModelTest {
    private val prefs = InMemoryLocalPreferences()
    private val store = AppSettingsStore(prefs, "en-US")
    private var signOuts = 0

    private fun TestScope.model(
        loadAccount: suspend () -> Account? = { AINA },
        signOut: suspend () -> Unit = { signOuts++ },
        saveZone: suspend (String) -> Boolean = { true },
        saveLanguage: suspend (AppLanguage) -> Boolean = { true },
        saveChat: suspend (AccountChat) -> Boolean = { true },
    ) = SettingsViewModel(store, "127.0.0.1:3100", loadAccount, signOut, saveZone, saveLanguage, saveChat, { "Asia/Kuala_Lumpur" }, backgroundScope)

    @Test
    fun showsTheServerUntilTheAccountLoads() = runTest {
        val me = CompletableDeferred<Account?>()
        val vm = model(loadAccount = { me.await() })
        runCurrent()
        assertEquals(Account(null, null, "127.0.0.1:3100"), vm.state.value.account)
        assertEquals("127.0.0.1:3100", vm.state.value.account.displayName)
        me.complete(AINA)
        runCurrent()
        assertEquals(AINA, vm.state.value.account)
        assertEquals("Aina Rahman", vm.state.value.account.displayName)
    }

    @Test
    fun keepsTheServerWhenTheAccountCannotLoad() = runTest {
        val failing = model(loadAccount = { error("offline") })
        val missing = model(loadAccount = { null })
        advanceUntilIdle()
        assertEquals("127.0.0.1:3100", failing.state.value.account.displayName)
        assertEquals("127.0.0.1:3100", missing.state.value.account.displayName)
    }

    @Test
    fun startsFromTheSavedChoices() = runTest {
        prefs.setString(AppSettingsStore.KEY_APPEARANCE, "dark")
        prefs.setString(AppSettingsStore.KEY_LANGUAGE, "ms")
        val vm = SettingsViewModel(AppSettingsStore(prefs, "en"), "s", { null }, {}, scope = backgroundScope)
        assertEquals(Appearance.DARK, vm.state.value.appearance)
        assertEquals(AppLanguage.MALAY, vm.state.value.language)
        assertEquals(listOf(AppLanguage.ENGLISH, AppLanguage.MALAY), vm.state.value.languages)
    }

    @Test
    fun themeAndLanguageApplyAtOnceAndAreSaved() = runTest {
        val vm = model()
        runCurrent()
        vm.setAppearance(Appearance.DARK)
        vm.setLanguage(AppLanguage.MALAY)
        runCurrent()
        // The whole app reads the store, so the change applies everywhere at once.
        assertEquals(Appearance.DARK, store.settings.value.appearance)
        assertEquals(AppLanguage.MALAY, store.settings.value.language)
        assertEquals(Appearance.DARK, vm.state.value.appearance)
        assertEquals(AppLanguage.MALAY, vm.state.value.language)
        assertEquals("dark", prefs.string(AppSettingsStore.KEY_APPEARANCE))
        assertEquals("ms", prefs.string(AppSettingsStore.KEY_LANGUAGE))
    }

    @Test
    fun theLanguageIsSavedToTheAccount() = runTest {
        val saved = mutableListOf<AppLanguage>()
        var works = false
        val vm = model(loadAccount = { AINA.copy(language = "en") }, saveLanguage = { saved += it; works })
        runCurrent()
        // The account has it already.
        assertEquals(emptyList(), saved)
        vm.setLanguage(AppLanguage.MALAY)
        runCurrent()
        assertEquals(listOf(AppLanguage.MALAY), saved)
        // It failed, so it is sent again on coming back, until it is saved.
        works = true
        vm.returned()
        runCurrent()
        vm.returned()
        runCurrent()
        assertEquals(listOf(AppLanguage.MALAY, AppLanguage.MALAY), saved)
    }

    @Test
    fun theAccountGetsTheLanguageTheAppIsIn() = runTest {
        val saved = mutableListOf<AppLanguage>()
        model(loadAccount = { AINA }, saveLanguage = { saved += it; true })
        model(loadAccount = { AINA.copy(language = "ms") }, saveLanguage = { saved += it; true })
        runCurrent()
        assertEquals(listOf(AppLanguage.ENGLISH, AppLanguage.ENGLISH), saved)
    }

    @Test
    fun aLanguageThisAppIsNotWrittenInStaysUntilOneIsChosen() = runTest {
        val saved = mutableListOf<AppLanguage>()
        val vm = model(loadAccount = { AINA.copy(language = "de") }, saveLanguage = { saved += it; true })
        runCurrent()
        assertEquals(emptyList(), saved)
        vm.setLanguage(AppLanguage.ENGLISH)
        runCurrent()
        assertEquals(listOf(AppLanguage.ENGLISH), saved)
    }

    @Test
    fun theAccountsChatSwitchesComeFromItAndAreSavedToIt() = runTest {
        val saved = mutableListOf<AccountChat>()
        val vm = model(loadAccount = { AINA.copy(chat = AccountChat(streamReplies = false)) }, saveChat = { saved += it; true })
        runCurrent()
        assertEquals(ChatChoices(streamReplies = false), vm.state.value.chat)

        vm.setChat(vm.state.value.chat.copy(modelPicker = false))
        vm.setChat(vm.state.value.chat.copy(toolActivity = false))
        vm.setChat(vm.state.value.chat.copy(enterSends = false))
        runCurrent()
        assertEquals(listOf(AccountChat(modelPicker = false)), saved)
        assertEquals(ChatChoices(enterSends = false, modelPicker = false, streamReplies = false, toolActivity = false), AppSettingsStore(prefs, "en").settings.value.chat)
    }

    @Test
    fun aChatSwitchThatCouldNotBeSavedGoesBack() = runTest {
        val vm = model(loadAccount = { AINA.copy(chat = AccountChat()) }, saveChat = { false })
        runCurrent()
        vm.setChat(vm.state.value.chat.copy(streamReplies = false))
        assertFalse(vm.state.value.chatFailed)
        runCurrent()
        assertTrue(vm.state.value.chatFailed)
        assertTrue(vm.state.value.chat.streamReplies)
    }

    @Test
    fun theSoundAndTheInboxAreTheAccountsAndGoBackWhenNotSaved() = runTest {
        val saved = mutableListOf<AccountChat>()
        val vm = model(loadAccount = { AINA.copy(chat = AccountChat(sounds = true, unifiedInbox = false)) }, saveChat = { saved += it; it.sounds != null })
        runCurrent()
        vm.setSounds(false)
        vm.setUnifiedInbox(true)
        assertEquals(AccountChat(sounds = false, unifiedInbox = true), vm.state.value.account.chat)
        runCurrent()
        assertEquals(listOf(AccountChat(sounds = false), AccountChat(unifiedInbox = true)), saved)
        assertEquals(AccountChat(sounds = false, unifiedInbox = false), vm.state.value.account.chat)
        assertFalse(vm.state.value.soundsFailed)
        assertTrue(vm.state.value.inboxFailed)
    }

    @Test
    fun shortRepliesAreSavedByThemselvesAndGoBackWhenRefused() = runTest {
        val saved = mutableListOf<AccountChat>()
        val vm = model(loadAccount = { AINA.copy(chat = AccountChat(sounds = true, shortReplies = false)) }, saveChat = { saved += it; saved.size == 1 })
        runCurrent()
        vm.setShortReplies(true)
        runCurrent()
        assertEquals(AccountChat(sounds = true, shortReplies = true), vm.state.value.account.chat)
        vm.setShortReplies(false)
        runCurrent()
        assertEquals(listOf(AccountChat(shortReplies = true), AccountChat(shortReplies = false)), saved)
        assertEquals(true, vm.state.value.account.chat?.shortReplies)
    }

    @Test
    fun aSwitchChangedWhileTheAccountIsReadStays() = runTest {
        val me = CompletableDeferred<Account?>()
        val vm = model(loadAccount = { me.await() })
        runCurrent()
        vm.setChat(vm.state.value.chat.copy(modelPicker = false))
        me.complete(AINA.copy(chat = AccountChat(modelPicker = true)))
        runCurrent()
        assertFalse(vm.state.value.chat.modelPicker)
    }

    @Test
    fun aServerThatKeepsNoSwitchesLeavesThemOnTheDevice() = runTest {
        val saved = mutableListOf<AccountChat>()
        val vm = model(saveChat = { saved += it; false })
        runCurrent()
        vm.setChat(vm.state.value.chat.copy(modelPicker = false))
        runCurrent()
        assertEquals(emptyList(), saved)
        assertFalse(vm.state.value.chat.modelPicker)
    }

    @Test
    fun theDevicesZoneIsOfferedWhileTheAccountHasAnother() = runTest {
        val vm = model(loadAccount = { AINA.copy(timeZone = "Asia/Tokyo") })
        assertNull(vm.state.value.otherZone)
        runCurrent()
        assertEquals("Asia/Kuala_Lumpur", vm.state.value.otherZone)
        vm.setTimeZone("Asia/Kuala_Lumpur")
        runCurrent()
        assertNull(vm.state.value.otherZone)
    }

    @Test
    fun theTimeZoneIsSavedToTheAccount() = runTest {
        val saved = mutableListOf<String>()
        val vm = model(loadAccount = { AINA.copy(timeZone = "Asia/Tokyo") }, saveZone = { saved += it; true })
        runCurrent()
        vm.setTimeZone("Asia/Tokyo")
        vm.setTimeZone("Asia/Kuala_Lumpur")
        runCurrent()
        assertEquals(listOf("Asia/Kuala_Lumpur"), saved)
        assertEquals("Asia/Kuala_Lumpur", vm.state.value.account.timeZone)
        assertFalse(vm.state.value.zoneFailed)
    }

    @Test
    fun aTimeZoneThatCouldNotBeSavedGoesBack() = runTest {
        val answer = CompletableDeferred<Boolean>()
        val vm = model(loadAccount = { AINA.copy(timeZone = "Asia/Tokyo") }, saveZone = { if (it == "Europe/Paris") true else answer.await() })
        runCurrent()
        vm.setTimeZone("Asia/Kuala_Lumpur")
        runCurrent()
        assertEquals("Asia/Kuala_Lumpur", vm.state.value.account.timeZone)
        // The older save fails after a newer choice, which stays.
        vm.setTimeZone("Europe/Paris")
        answer.complete(false)
        runCurrent()
        assertEquals("Europe/Paris", vm.state.value.account.timeZone)
        assertFalse(vm.state.value.zoneFailed)
        vm.setTimeZone("Asia/Kuala_Lumpur")
        runCurrent()
        assertEquals("Europe/Paris", vm.state.value.account.timeZone)
        assertTrue(vm.state.value.zoneFailed)
    }

    @Test
    fun theAccountIsReadAgainWhenSettingsOpens() = runTest {
        var account = AINA
        var gate = CompletableDeferred(Unit)
        val vm = model(loadAccount = { account.also { gate.await() } })
        runCurrent()
        // The app gave the account the computer's zone meanwhile.
        account = AINA.copy(timeZone = "Asia/Tokyo")
        vm.readAccount()
        runCurrent()
        assertEquals("Asia/Tokyo", vm.state.value.account.timeZone)
        // A zone chosen while it is being read stays.
        gate = CompletableDeferred()
        vm.readAccount()
        runCurrent()
        vm.setTimeZone("Europe/Paris")
        gate.complete(Unit)
        runCurrent()
        assertEquals("Europe/Paris", vm.state.value.account.timeZone)
    }

    @Test
    fun theZonesHaveTheirNamesAndTheChosenOne() {
        val options = timeZoneOptions("Asia/Kuala_Lumpur", "Not set")
        assertEquals("Asia/Kuala Lumpur", options.single { it.value == "Asia/Kuala_Lumpur" }.label)
        assertTrue(options.any { it.value == "UTC" })
        assertFalse(options.any { it.value.isEmpty() || it.value.startsWith("Etc/") })
        assertEquals("Not set", timeZoneOptions(null, "Not set").first().label)
        // One the device does not list is still shown as the account's.
        assertTrue(timeZoneOptions("Etc/GMT-9", "Not set").any { it.value == "Etc/GMT-9" })
    }

    @Test
    fun signOutAsksFirst() = runTest {
        val vm = model()
        vm.requestSignOut()
        assertTrue(vm.state.value.confirmingSignOut)
        vm.cancelSignOut()
        advanceUntilIdle()
        assertFalse(vm.state.value.confirmingSignOut)
        assertEquals(0, signOuts, "cancelling does not sign out")
    }

    @Test
    fun confirmedSignOutRevokesOnce() = runTest {
        val done = CompletableDeferred<Unit>()
        val vm = model(signOut = { signOuts++; done.await() })
        vm.requestSignOut()
        vm.confirmSignOut()
        runCurrent()
        assertFalse(vm.state.value.confirmingSignOut)
        assertTrue(vm.state.value.signingOut)
        // A second tap while the server is revoking does nothing.
        vm.requestSignOut()
        vm.confirmSignOut()
        runCurrent()
        assertFalse(vm.state.value.confirmingSignOut)
        assertEquals(1, signOuts)
        done.complete(Unit)
        runCurrent()
        assertFalse(vm.state.value.signingOut)
    }

    @Test
    fun listsItsSectionsAndOpensTheirPages() = runTest {
        val vm = model()
        assertEquals(listOf(SettingsPage.GENERAL, SettingsPage.MODELS, SettingsPage.BILLING), vm.state.value.pages)
        // A phone starts on the sections list; a computer shows the first section beside it.
        assertEquals(null, vm.state.value.openPage)
        assertEquals(SettingsPage.GENERAL, vm.state.value.shownPage)
        vm.openPage(SettingsPage.GENERAL)
        assertEquals(SettingsPage.GENERAL, vm.state.value.openPage)
        vm.closePage()
        assertEquals(null, vm.state.value.openPage)
    }

    @Test
    fun aPhoneRowOpensItsPageOrComingSoon() = runTest {
        val vm = model()
        vm.openRow(PhoneSettingsRow.MODEL)
        assertEquals(SettingsPage.MODELS, vm.state.value.openPage)
        assertEquals(null, vm.state.value.openSoon)
        vm.openRow(PhoneSettingsRow.VAULT)
        assertEquals(null, vm.state.value.openPage)
        assertEquals(PhoneSettingsRow.VAULT, vm.state.value.openSoon)
        vm.closePage()
        assertEquals(null, vm.state.value.openSoon)
        // "+ Provider" leads to Models whatever was open.
        vm.openRow(PhoneSettingsRow.VAULT)
        vm.openPage(SettingsPage.MODELS)
        assertEquals(SettingsPage.MODELS, vm.state.value.openPage)
        assertEquals(null, vm.state.value.openSoon)
    }

    @Test
    fun aSectionShowsOnlyWhereTheServerHasIt() = runTest {
        val vm = model()
        assertEquals(listOf(SettingsPage.GENERAL, SettingsPage.MODELS, SettingsPage.BILLING), vm.state.value.pages)
        vm.serve(setOf(SettingsPage.MEMORY, SettingsPage.VAULT))
        assertEquals(listOf(SettingsPage.GENERAL, SettingsPage.MODELS, SettingsPage.VAULT, SettingsPage.MEMORY, SettingsPage.BILLING), vm.state.value.pages)
        vm.openRow(PhoneSettingsRow.VAULT)
        assertEquals(SettingsPage.VAULT, vm.state.value.openPage)
        vm.openRow(PhoneSettingsRow.APPROVALS)
        assertEquals(PhoneSettingsRow.APPROVALS, vm.state.value.openSoon)
    }
}

class PhoneSettingsRowTest {
    @Test
    fun theListHasItsGroupsInOrder() {
        assertEquals(
            listOf(
                listOf("APP_CONNECT", "ARTIFACTS", "BOARDS", "IMPORT"),
                listOf("GENERAL", "MODEL", "APPROVALS", "VAULT", "SPACES", "ORGANIZATION", "MEMORY", "VOICE", "COMPUTERS"),
                listOf("USAGE", "BILLING", "STORAGE", "ACTIVITY_LOG"),
            ),
            PhoneSettingsGroups.map { group -> group.map { it.name } },
        )
    }

    @Test
    fun theRowsWithAPageOpenIt() {
        assertEquals(
            mapOf(PhoneSettingsRow.USAGE to SettingsPage.USAGE, PhoneSettingsRow.ARTIFACTS to SettingsPage.ARTIFACTS, PhoneSettingsRow.GENERAL to SettingsPage.GENERAL, PhoneSettingsRow.MODEL to SettingsPage.MODELS, PhoneSettingsRow.BILLING to SettingsPage.BILLING, PhoneSettingsRow.PROFILE to SettingsPage.ACCOUNT, PhoneSettingsRow.APPROVALS to SettingsPage.APPROVALS, PhoneSettingsRow.VAULT to SettingsPage.VAULT, PhoneSettingsRow.SPACES to SettingsPage.SPACES, PhoneSettingsRow.MEMORY to SettingsPage.MEMORY, PhoneSettingsRow.VOICE to SettingsPage.VOICE, PhoneSettingsRow.ACTIVITY_LOG to SettingsPage.ACTIVITY_LOG, PhoneSettingsRow.COMPUTERS to SettingsPage.COMPUTERS, PhoneSettingsRow.ORGANIZATION to SettingsPage.ORGANIZATION, PhoneSettingsRow.STORAGE to SettingsPage.STORAGE, PhoneSettingsRow.IMPORT to SettingsPage.IMPORT),
            PhoneSettingsRow.entries.mapNotNull { row -> row.page?.let { row to it } }.toMap(),
        )
    }

    @Test
    fun aBotStyleTriedAgainAsksForTheSameBot() = runTest {
        val asked = mutableListOf<String>()
        var works = false
        val model = SettingsViewModel(
            AppSettingsStore(InMemoryLocalPreferences(), null), "nadi2.test", loadAccount = { null }, signOut = {},
            loadCustomStyle = { true }, designBots = { asked += it; works }, scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
        )
        assertEquals(true, model.state.value.customStyle)
        model.makeCustomStyle()
        assertEquals(true, model.state.value.styleFailed)
        works = true
        model.makeCustomStyle()
        model.makeCustomStyle()
        assertEquals(asked[0], asked[1])
        assertEquals(2, asked.toSet().size)
        assertEquals(false, model.state.value.styleFailed)
    }
}
