package com.nadi2.client.data.bots

/** The most backups a bot can have, as the server allows (`MAX_BOT_MODEL_FALLBACKS`). */
const val MAX_BACKUP_MODELS: Int = 5

/** The most backups one of the default models can have, as the server allows. */
const val MAX_ROLE_BACKUPS: Int = 10

/** A model a bot is set to: the main one or a backup. */
data class BotModel(
    val provider: String,
    val modelId: String,
    /** The connection the server runs it on. Kept as it came, so a save does not move a model to another key. */
    val credentialId: String? = null,
    /** How hard it thinks; null leaves it to the model. */
    val thinking: String? = null,
    /** The Nadi Bot Credit that pays for it; it then has no [credentialId]. Only a space's default models name one. */
    val creditOfferingId: String? = null,
) {
    /** True when both name one model, whatever connection or thinking level each has. */
    fun sameModel(other: BotModel): Boolean =
        modelId == other.modelId && canonicalProvider(provider) == canonicalProvider(other.provider)

    /** It names the connection or the credit that pays, rather than leaving that to the server. */
    val namesPayer: Boolean get() = credentialId != null || creditOfferingId != null

    fun paidAs(other: BotModel): BotModel = copy(credentialId = other.credentialId, creditOfferingId = other.creditOfferingId)
}

/** The server knows Azure's OpenAI service by two ids. */
internal fun canonicalProvider(provider: String): String = if (provider == "azure-openai-responses") "azure" else provider

/**
 * The models of one bot: the main one, and the backups tried in order when it fails. Saving
 * replaces the whole list on the server, so every change here keeps what it does not touch.
 */
data class BotModels(
    /** Null when the bot follows the person's default; it then has no backups of its own. */
    val main: BotModel?,
    val backups: List<BotModel> = emptyList(),
    /** The thinking level of a bot that follows the default. */
    val defaultThinking: String? = null,
    val maxBackups: Int = MAX_BACKUP_MODELS,
    /** Something runs without a [main], so backups can stand behind it: the server's own model for one of the default models. */
    val runsWithoutMain: Boolean = false,
) {
    val followsDefault: Boolean get() = main == null

    val thinking: String? get() = if (main == null) defaultThinking else main.thinking

    val canAddBackup: Boolean get() = (main != null || runsWithoutMain) && backups.size < maxBackups

    /** What a save sends: the main model, then the backups. Empty puts the bot back on the default. */
    val toSave: List<BotModel> get() = if (main == null) emptyList() else listOf(main) + backups

    /** True when [model] is the main model or a backup. */
    operator fun contains(model: BotModel): Boolean = (listOfNotNull(main) + backups).any { it.sameModel(model) }

    /**
     * [model] becomes the main model and the backups stay. If it was a backup it leaves them and
     * keeps its connection, as the server refuses a model listed twice. It starts at its own
     * thinking level. Picking the main model again changes nothing.
     */
    fun withMain(model: BotModel): BotModels {
        if (main != null && main.sameModel(model)) {
            // The same model paid for another way keeps everything else.
            return if (!model.namesPayer) this else copy(main = main.paidAs(model))
        }
        val at = backups.indexOfFirst { it.sameModel(model) }
        val payer = if (model.namesPayer) model else backups.getOrNull(at) ?: model
        return copy(
            main = model.paidAs(payer).copy(thinking = null),
            backups = backups.filterIndexed { index, _ -> index != at },
            defaultThinking = null,
        )
    }

    /** Back on the person's default, which drops the model, its thinking level and the backups. */
    fun withDefault(): BotModels = if (main == null) this else BotModels(main = null)

    fun withThinking(level: String?): BotModels =
        if (main == null) copy(defaultThinking = level) else copy(main = main.copy(thinking = level))

    /** Adds [model] last; no change when the list is full, the bot follows the default or the model is in use. */
    fun addBackup(model: BotModel): BotModels = if (!canAddBackup || model in this) this else copy(backups = backups + model)

    /** Puts [model] in place of a backup. No change when another entry already is that model. */
    fun replaceBackup(index: Int, model: BotModel): BotModels {
        val old = backups.getOrNull(index) ?: return this
        if (!old.sameModel(model) && model in this) return this
        return copy(backups = backups.mapIndexed { i, entry -> if (i == index) model else entry })
    }

    fun moveBackup(from: Int, to: Int): BotModels {
        if (from == to || from !in backups.indices || to !in backups.indices) return this
        return copy(backups = backups.toMutableList().apply { add(to, removeAt(from)) })
    }

    fun removeBackup(index: Int): BotModels =
        if (index !in backups.indices) this else copy(backups = backups.filterIndexed { i, _ -> i != index })
}

/** Where models come from in the picker: Nadi Bot Credit, or a provider used with the person's own key. */
data class ModelAccount(
    /** [CREDIT] or the provider's id. */
    val id: String,
    val name: String,
    val models: List<ModelChoice>,
    /** The provider's id, when [id] names one of its connections. */
    val provider: String = id,
    /** The connection its models run on; null when the provider has only one. */
    val credentialId: String? = null,
    /** What its connection is called, when it has a name of its own: "Work". */
    val label: String? = null,
    /** Tells a provider's second and later connections apart on their logo. */
    val badge: String? = null,
    /** The server runs a model saved without a connection on this one. */
    val runsUnnamed: Boolean = true,
) {
    val isCredit: Boolean get() = id == CREDIT

    companion object {
        const val CREDIT: String = "nadi2-credit"
    }
}

/** Every level the server knows, weakest first. */
private val AllThinkingLevels = listOf("off", "minimal", "low", "medium", "high", "xhigh", "max")

/** The levels the apps offer, in order. */
val ThinkingLevels: List<String> = listOf("off", "low", "medium", "high")

/** The level a model thinks at when nothing is saved: medium, or the nearest one it has, the higher first. */
fun ModelChoice.defaultThinking(): String? {
    if (thinkingLevels.isEmpty()) return null
    val medium = AllThinkingLevels.indexOf("medium")
    val on = thinkingLevels.filter { it != "off" && it in AllThinkingLevels }
    return on.filter { AllThinkingLevels.indexOf(it) >= medium }.minByOrNull(AllThinkingLevels::indexOf)
        ?: on.maxByOrNull(AllThinkingLevels::indexOf)
        ?: "off"
}

/**
 * The levels to offer for a model: Off, Low, Medium and High where it has them, with its default
 * and the [saved] one always among them. Empty when it has no choice of levels.
 */
fun ModelChoice.thinkingOptions(saved: String?): List<String> {
    val offered = AllThinkingLevels.filter { it in thinkingLevels && (it in ThinkingLevels || it == defaultThinking() || it == saved) }
    return if (offered.size > 1) offered else emptyList()
}

/** The level to save for a pick: none for the model's own default, so the bot keeps following it. */
fun ModelChoice.savedThinking(level: String?): String? = level?.takeIf { it != defaultThinking() }
