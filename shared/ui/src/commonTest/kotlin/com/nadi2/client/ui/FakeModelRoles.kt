package com.nadi2.client.ui

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.bots.BotModel
import com.nadi2.client.data.bots.BotModels
import com.nadi2.client.data.bots.ConnectedAccount
import com.nadi2.client.data.bots.ConnectedProviders
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.ModelChoice
import com.nadi2.client.data.models.MediaChoice
import com.nadi2.client.data.models.MediaKind
import com.nadi2.client.data.models.MediaModel
import com.nadi2.client.data.models.MediaModels
import com.nadi2.client.data.models.ModelRole
import com.nadi2.client.data.models.ModelRolesApi
import com.nadi2.client.data.models.RoleModels
import kotlinx.coroutines.CompletableDeferred

private val LEVELS = listOf("off", "low", "medium", "high")

internal val Sonnet = ModelChoice("anthropic", "sonnet", "Claude Sonnet 5.5", true, credit = true, thinkingLevels = LEVELS, creditOfferingId = "o1")
internal val Opus = ModelChoice("anthropic", "opus", "Claude Opus 5.5", true, credit = true, thinkingLevels = LEVELS, creditOfferingId = "o2")
internal val Haiku = ModelChoice("openrouter", "haiku", "Claude Haiku 5.5", true, thinkingLevels = LEVELS)
internal val Sol = ModelChoice("openrouter", "sol", "GPT-6.1 Sol", true)

/** Only approves, so it is in no other list. */
internal val Jev = ModelChoice("openrouter", "jev", "Jev 1.14", true)

internal val RoleCatalog = ModelCatalog(
    listOf(Sonnet, Opus, Haiku, Sol), "anthropic", "sonnet",
    ConnectedProviders(setOf("openrouter"), known = true, connections = listOf(ConnectedAccount("c1", "openrouter", "Work"))),
)

internal val OnHaiku = BotModel("openrouter", "haiku", "c1")
internal val OnSol = BotModel("openrouter", "sol", "c1")

/** A space's default models, which keeps what is saved. */
internal class FakeModelRoles(main: BotModels = BotModels(BotModel("anthropic", "sonnet", creditOfferingId = "o1"), listOf(OnHaiku, OnSol))) : ModelRolesApi {
    val roles = mutableMapOf(
        ModelRole.MAIN to RoleModels(main, seesImages = true),
        ModelRole.APPROVAL to RoleModels(BotModels(null, runsWithoutMain = true), serverDefault = BotModel("anthropic", "opus")),
        ModelRole.COMPUTER to RoleModels(BotModels(null)),
    )
    val image = MediaModel("c1", "img", "GPT Image 2", "OpenRouter (Work)")
    val otherImage = MediaModel("c1", "img2", "Flux", "OpenRouter (Work)")
    var shownMedia = MediaModels(MediaChoice(listOf(image, otherImage), MediaChoice.Selected("c1", "img")), MediaChoice(emptyList(), null))
    val saves = mutableListOf<Pair<ModelRole, BotModels>>()
    var failure: Nadi2Error? = null

    /** Holds every save until it completes. */
    var gate: CompletableDeferred<Unit>? = null

    private fun <T> answer(value: () -> T): Nadi2Result<T> = failure?.let { Nadi2Result.Failure(it) } ?: Nadi2Result.Success(value())

    var approvesByModel = true

    override suspend fun approvesByModel() = answer { approvesByModel }

    override suspend fun role(role: ModelRole) = answer { roles.getValue(role) }

    override suspend fun options(role: ModelRole) = answer { if (role == ModelRole.APPROVAL) RoleCatalog.models + Jev else RoleCatalog.models }

    override suspend fun save(role: ModelRole, before: BotModels, after: BotModels): Nadi2Result<RoleModels> {
        gate?.await()
        return answer {
            saves += role to after
            roles.getValue(role).copy(chosen = after).also { roles[role] = it }
        }
    }

    override suspend fun media() = answer { shownMedia }

    override suspend fun setMedia(kind: MediaKind, model: MediaModel?) = answer { shownMedia.with(kind, shownMedia[kind].choose(model)).also { shownMedia = it } }
}
