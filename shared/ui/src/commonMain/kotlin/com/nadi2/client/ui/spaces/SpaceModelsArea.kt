package com.nadi2.client.ui.spaces

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.data.models.ProviderRepository
import com.nadi2.client.ui.KeepOwnNotice
import com.nadi2.client.ui.LocalProviderConnect
import com.nadi2.client.ui.ManageModels
import com.nadi2.client.ui.ProviderConnect
import com.nadi2.client.ui.ProviderPageContent
import com.nadi2.client.ui.ProvidersViewModel
import com.nadi2.client.ui.SettingsArea
import com.nadi2.client.ui.SettingsAreaPage
import com.nadi2.client.ui.SpaceModelsContent
import com.nadi2.client.ui.SpaceModelsViewModel
import com.nadi2.client.ui.providerPageTitle
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.own_models
import kotlinx.coroutines.CoroutineScope
import org.jetbrains.compose.resources.stringResource

/** The providers and models a space has of its own, as Settings, Models has the account's. */
internal class SpaceModelsArea(repository: ProviderRepository, private val models: SpaceModelsViewModel, private val spaceId: String, scope: CoroutineScope) : SettingsArea {
    private val providers = ProvidersViewModel(repository, scope = scope)

    /** "+ Provider" in a picker connects for this space, and stays on its page. */
    private val connect = ProviderConnect(repository).apply { openSettings = providers::startConnecting }

    override fun open() {
        providers.load()
        models.load(spaceId)
    }

    override fun back(): Boolean = providers.back()

    @Composable
    override fun pages(): List<SettingsAreaPage> {
        val state by providers.state.collectAsStateWithLifecycle()
        val modelsState by models.state.collectAsStateWithLifecycle()
        val content: @Composable () -> Unit = {
            CompositionLocalProvider(LocalProviderConnect provides connect) {
                ProviderPageContent(providers, state) { SpaceModelsContent(models, modelsState, remember(providers) { ManageModels(providers) }) }
            }
            if (state.atRoot) KeepOwnNotice(models, modelsState)
        }
        val first = SettingsAreaPage("space-models", stringResource(Res.string.own_models)) { if (state.atRoot) content() }
        return if (state.atRoot) listOf(first) else listOf(first, SettingsAreaPage(state.page, providerPageTitle(state), content = content))
    }
}
