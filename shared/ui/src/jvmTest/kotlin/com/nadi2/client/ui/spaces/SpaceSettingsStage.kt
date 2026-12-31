package com.nadi2.client.ui.spaces

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.AppApiAccountData
import com.nadi2.client.data.auth.AppApiAccountSettings
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.memory.AppApiMemory
import com.nadi2.client.data.memory.AppApiMemoryProvider
import com.nadi2.client.data.memory.MemoryOwner
import com.nadi2.client.data.spaces.AppApiSpaces
import com.nadi2.client.data.vault.AppApiVault
import com.nadi2.client.ui.AccountDataViewModel
import com.nadi2.client.ui.AccountViewModel
import com.nadi2.client.ui.SettingsArea
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MenuHost
import com.nadi2.client.ui.components.MenuLayer
import com.nadi2.client.ui.memory.MemorySettingsViewModel
import com.nadi2.client.ui.memory.MemoryViewModel
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.vault.VaultViewModel
import com.nadi2.client.ui.waitFor
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope

/** The settings of the shown Space of [server], beside their sections on a computer and page by page on a phone. */
@OptIn(ExperimentalTestApi::class)
internal class SpaceSettingsStage(private val server: SpacesServer, private val scope: CoroutineScope, shown: String, parts: SpaceParts, areasOf: ((String, String) -> SettingsArea?)?, catalog: ModelCatalog?) {
    val gone = CopyOnWriteArrayList<Pair<String, String>>()
    var shown by mutableStateOf(shown)
    private val store = ChatListStore(server::transport, scope)
    private val account = AccountViewModel(AppApiAccountSettings(server.transport(null)), { emptySet() }, { Nadi2Result.Success(null) }, {}, {}, {})
    val model = SpaceSettingsViewModel(
        store,
        onRemoved = { from, next ->
            gone += from to next
            this.shown = next
        },
        scope,
        ownSettings = { scope ->
            SpaceOwnSettings(
                AppApiSpaces(server::transport),
                vaultOf = { id -> VaultViewModel(AppApiVault(server.transport(id), { emptyList() }), { AccountDataViewModel(AppApiAccountData(server.transport(null)), { Nadi2Result.Success(null) }, {}, it) }, scope = scope) },
                memoryOf = { id -> MemorySettingsViewModel(AppApiMemoryProvider(server.transport(id), ofSpace = true), scope) },
                scope, parts,
                areasOf = areasOf ?: { _, _ -> null },
            )
        },
        parts = parts,
        catalogOf = { catalog },
        memoryOf = { id -> MemoryViewModel(AppApiMemory(server.transport(id)), MemoryOwner.SPACE, null, scope) },
    )

    fun ComposeUiTest.show(form: Nadi2FormFactor) = setContent {
        Nadi2Theme(darkTheme = false, formFactor = form) {
            val menus = remember { MenuHost() }
            LaunchedEffect(Unit) { store.refresh() }
            val spaces = store.state.collectAsStateWithLifecycle().value.list.spaces
            val space = spaces.firstOrNull { it.spaceId == this@SpaceSettingsStage.shown } ?: return@Nadi2Theme
            LaunchedEffect(space.spaceId) { model.show(space.spaceId!!) }
            CompositionLocalProvider(LocalMenuHost provides menus, LocalSpaceName provides space.title.takeIf { spaces.size > 1 }) {
                if (form == Nadi2FormFactor.DESKTOP) Row {
                    Box(Modifier.width(290.dp)) { SpaceSettingsSidebar(model, space) }
                    SpaceSettingsPane(model, account, space)
                } else {
                    val page = model.state.collectAsStateWithLifecycle().value.page
                    if (page == null) PhoneSpaceSettings(model, space, onUsage = {}, onBack = {})
                    else spaceSettingsPages(model, account, space, page).last().let { PhoneSpaceSettingsPage(it.title, { if (!model.back()) model.open(null) }, it.content) }
                    SpaceSettingsQuestions(model, account, space)
                }
                MenuLayer(menus)
            }
        }
    }
}

/** Presses the section called [name] in the list of them, at the side of a computer's window or the whole of a phone's page. */
@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.openSection(name: String) {
    waitFor(name)
    onAllNodes(hasText(name) and hasClickAction()).onFirst().performScrollTo().performClick()
    waitForIdle()
}
