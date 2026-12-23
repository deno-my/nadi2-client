package com.nadi2.client.data.bots

import com.nadi2.client.api.app.BotsCreateFromTemplateRequest
import com.nadi2.client.api.app.BotsTemplatesItem
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.api.app.PreferencesUpdateRequest
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.core.map
import com.nadi2.client.core.said
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * A ready-made bot. [name], [summary] and [sample] (markdown) are in the account's language; the
 * instructions, skills and routines stay as written.
 */
data class BotTemplate(
    val id: String,
    val version: Long,
    val name: String,
    val summary: String,
    val sample: String,
    val instructions: String,
    val skills: List<Skill>,
    val routines: List<Routine>,
    val apps: List<App>,
    /** The bot an earlier create made, while it exists: Open, not Create. */
    val botId: String?,
) {
    data class Skill(val name: String, val description: String, val body: String)

    data class Routine(val name: String, val prompt: String, val crons: List<String>)

    data class App(val slug: String, val name: String, val connected: Boolean)
}

/** The bot to open after a create: the one just made, or the one the template made before. */
data class TemplateBot(
    val id: String,
    val name: String,
    /** The bot's stored avatar value; null when only its id is known. */
    val color: String?,
    val logoAvatar: Boolean,
    val spaceId: String?,
)

/** What a create came to. */
sealed interface CreateOutcome {
    /** [created] is false when the template's bot already existed, and [bot] is that one. */
    data class Made(val bot: TemplateBot, val created: Boolean) : CreateOutcome

    /** The template changed since it was read: read the list again. */
    data object Changed : CreateOutcome

    data class Failed(val error: Nadi2Error) : CreateOutcome
}

/** The templates on the App API. */
class BotTemplatesApi(
    private val api: Nadi2AppApi,
    /** The device's time zone id, for an account that has none saved. */
    private val deviceZone: () -> String,
) {
    suspend fun list(): Nadi2Result<List<BotTemplate>> = api.botsTemplates().map { items -> items.map { it.toTemplate() } }

    /**
     * Makes [template]'s bot, with the [version] and [name][BotTemplate.name] shown. The server saves
     * its routines in the account's time zone, so an account without one gets the device's first,
     * as the home does when it finds none.
     */
    suspend fun create(template: BotTemplate): CreateOutcome {
        val me = api.me().getOrNull()
        if (me != null && me.timezone.isNullOrBlank()) api.preferencesUpdate(PreferencesUpdateRequest(timezone = deviceZone()))
        return when (val result = api.botsCreateFromTemplate(BotsCreateFromTemplateRequest(template.version, template.name), template.id)) {
            is Nadi2Result.Success -> result.value.let { answer ->
                val bot = answer.bot
                CreateOutcome.Made(TemplateBot(bot.id, bot.name, bot.color, isLogoAvatarSet(bot.avatarSet), bot.spaceId), answer.created)
            }
            is Nadi2Result.Failure -> {
                val error = result.error
                if (error is Nadi2Error.Http && error.status == 412 && error.reason == TEMPLATE_CHANGED) CreateOutcome.Changed else CreateOutcome.Failed(error)
            }
        }
    }

    private companion object {
        const val TEMPLATE_CHANGED = "template_changed"
    }
}

/** Why the open template's button did not work, shown under it. */
enum class TemplateProblem { CHANGED, CREATE_FAILED, OPEN_FAILED }

data class TemplatesState(
    val templates: List<BotTemplate> = emptyList(),
    /** True once the server has answered. */
    val loaded: Boolean = false,
    /** Why the list could not be read, while it shows nothing. */
    val error: String? = null,
    /** The template whose bot is being made. */
    val creating: String? = null,
    /** The template the last press failed on, and why. */
    val problem: Pair<String, TemplateProblem>? = null,
)

/**
 * The ready-made bots, read when the list opens and again when a create finds the template
 * changed. One create goes at a time.
 */
class BotTemplatesStore(private val api: BotTemplatesApi) {
    private val mutableState = MutableStateFlow(TemplatesState())
    val state: StateFlow<TemplatesState> = mutableState.asStateFlow()

    fun template(id: String): BotTemplate? = state.value.templates.firstOrNull { it.id == id }

    suspend fun refresh() {
        when (val result = api.list()) {
            is Nadi2Result.Success -> mutableState.update { it.copy(templates = result.value, loaded = true, error = null) }
            is Nadi2Result.Failure -> mutableState.update { it.copy(error = if (it.templates.isEmpty()) result.error.said else null) }
        }
    }

    /**
     * Makes the template's bot and answers the bot to open, or null when there is none: then
     * [TemplatesState.problem] says why, and a changed template has been read again.
     */
    suspend fun create(templateId: String): TemplateBot? {
        val template = template(templateId) ?: return null
        if (state.value.creating != null) return null
        mutableState.update { it.copy(creating = templateId, problem = null) }
        val outcome = api.create(template)
        if (outcome == CreateOutcome.Changed) refresh()
        mutableState.update {
            it.copy(
                creating = null,
                problem = when (outcome) {
                    is CreateOutcome.Made -> null
                    CreateOutcome.Changed -> templateId to TemplateProblem.CHANGED
                    is CreateOutcome.Failed -> templateId to TemplateProblem.CREATE_FAILED
                },
            )
        }
        return (outcome as? CreateOutcome.Made)?.bot
    }

    /** The bot the template made before could not be opened. */
    fun openFailed(templateId: String) = mutableState.update { it.copy(problem = templateId to TemplateProblem.OPEN_FAILED) }

    fun clearProblem() = mutableState.update { it.copy(problem = null) }
}

private fun BotsTemplatesItem.toTemplate() = BotTemplate(
    id = id,
    version = version,
    name = name,
    summary = summary,
    sample = sample,
    instructions = instructions,
    skills = skills.map { BotTemplate.Skill(it.name, it.description, it.body) },
    routines = routines.map { BotTemplate.Routine(it.name, it.prompt, it.crons) },
    apps = apps.map { BotTemplate.App(it.slug, it.name, it.connected) },
    botId = botId,
)
