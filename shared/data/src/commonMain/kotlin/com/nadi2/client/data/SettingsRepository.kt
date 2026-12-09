package com.nadi2.client.data

import com.nadi2.client.core.Nadi2Config
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** User settings the apps keep between screens. */
data class Settings(
    val config: Nadi2Config = Nadi2Config(),
    val apiKey: String? = null,
)

/**
 * Reads and writes [Settings].
 *
 * Platform apps will provide persistent implementations later (for example
 * the Keychain on Apple platforms). API keys must never be written to plain
 * files or logs.
 */
interface SettingsRepository {
    val settings: StateFlow<Settings>

    fun setServerUrl(url: String)

    fun setApiKey(key: String?)
}

/** Keeps settings in memory only. Used by tests and by the first app shells. */
class InMemorySettingsRepository(initial: Settings = Settings()) : SettingsRepository {
    private val state = MutableStateFlow(initial)

    override val settings: StateFlow<Settings> = state.asStateFlow()

    override fun setServerUrl(url: String) {
        val config = Nadi2Config.fromUserInput(url)
        state.update { it.copy(config = config) }
    }

    override fun setApiKey(key: String?) {
        state.update { it.copy(apiKey = key?.trim()?.ifEmpty { null }) }
    }
}
