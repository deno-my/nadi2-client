package com.nadi2.client.data.memory

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * One field of a memory provider's form, as the server describes it. Every value is text: a toggle
 * is "true" or "false", and a list is names with commas between them.
 */
@Serializable
data class ProviderSetting(
    /** Two fields may share a key when [visibleWhen] shows one of them at a time. */
    val key: String,
    val label: String,
    /** `text`, `secret`, `url`, `select`, `toggle` or `list`. */
    val kind: String,
    val required: Boolean = false,
    val options: List<Option> = emptyList(),
    val default: String? = null,
    val placeholder: String? = null,
    val description: String? = null,
    val advanced: Boolean = false,
    val visibleWhen: Condition? = null,
    val minLength: Int? = null,
    val maxLength: Int? = null,
    val checks: List<Check> = emptyList(),
    /** Said when the form is sent without this field, which then never holds the form back. */
    val requiredMessage: String? = null,
    /** The saved secrets reach only what this names, so another value asks for them again. */
    val scopesSecrets: Boolean = false,
) {
    @Serializable
    data class Option(val value: String, val label: String)

    /** Shown while the field [key] holds [equals], or anything at all when that is null. */
    @Serializable
    data class Condition(val key: String, val equals: String? = null)

    @Serializable
    data class Check(val pattern: String, val message: String)

    val isSecret: Boolean get() = kind == "secret"
    val isToggle: Boolean get() = kind == "toggle"
    val isSelect: Boolean get() = kind == "select"
}

/** A memory service the account can connect. */
@Serializable
data class MemoryProviderOption(val id: String, val displayName: String, val fields: List<ProviderSetting> = emptyList())

/** The memory service that is connected. */
@Serializable
data class MemoryProviderConfig(
    val provider: String,
    val settings: Map<String, String> = emptyMap(),
    /** [SHARED] or [ISOLATED]. */
    val defaultMemoryScope: String = ISOLATED,
    val connectionLabel: String? = null,
) {
    companion object {
        const val ISOLATED = "isolated"
        const val SHARED = "shared"
    }
}

/** What a form sends: its settings, with the secrets apart. */
data class ProviderSubmission(val settings: Map<String, String>, val credentials: Map<String, String>)

/** Connects the account, or one space, to a memory service of its own. */
interface MemoryProviderApi {
    suspend fun options(): Nadi2Result<List<MemoryProviderOption>>

    /** Null while none is connected. */
    suspend fun connected(): Nadi2Result<MemoryProviderConfig?>

    suspend fun connect(provider: String, form: ProviderSubmission, scope: String): Nadi2Result<MemoryProviderConfig?>

    suspend fun update(form: ProviderSubmission): Nadi2Result<MemoryProviderConfig?>

    suspend fun setScope(scope: String): Nadi2Result<MemoryProviderConfig?>

    suspend fun disconnect(): Nadi2Result<Unit>
}

/**
 * [MemoryProviderApi] over the App API, on a server with [com.nadi2.client.data.ServerRoute.MEMORY].
 * With [ofSpace] it is about the space [transport] acts in, whose owner alone may ask, and not the account.
 */
class AppApiMemoryProvider(private val transport: AppApiTransport, ofSpace: Boolean = false) : MemoryProviderApi {
    private val whose = if (ofSpace) "space" else "account"
    private val config: KSerializer<MemoryProviderConfig?> = MemoryProviderConfig.serializer().nullable

    override suspend fun options() = transport.get("/memory-provider/options", emptyList(), ListSerializer(MemoryProviderOption.serializer()))

    override suspend fun connected() = transport.get("/memory-provider", listOf("scope" to whose), config)

    override suspend fun connect(provider: String, form: ProviderSubmission, scope: String) =
        post("/memory-provider", mapOf("provider" to JsonPrimitive(provider), "defaultMemoryScope" to JsonPrimitive(scope)) + form.json(), config)

    override suspend fun update(form: ProviderSubmission) = post("/memory-provider/settings", form.json(), config)

    override suspend fun setScope(scope: String) = post("/memory-provider/scope", mapOf("defaultMemoryScope" to JsonPrimitive(scope)), config)

    override suspend fun disconnect() = post("/memory-provider/disconnect", emptyMap(), JsonElement.serializer()).map { }

    private fun ProviderSubmission.json(): Map<String, JsonElement> = mapOf("settings" to settings.json(), "credentials" to credentials.json())

    private fun Map<String, String>.json() = JsonObject(mapValues { JsonPrimitive(it.value) })

    private suspend fun <T> post(path: String, body: Map<String, JsonElement>, answer: KSerializer<T>): Nadi2Result<T> =
        transport.send("POST", path, emptyList(), JsonObject(mapOf("scope" to JsonPrimitive(whose)) + body), JsonObject.serializer(), answer)
}

/** The rules of a provider's form: which fields show, what is wrong with one, and what is sent. */
class ProviderFormRules(
    val fields: List<ProviderSetting>,
    /** The connected provider's settings while editing it. The server never sends a saved secret back. */
    private val saved: Map<String, String>? = null,
) {
    sealed interface Problem {
        /** Nothing in a field that needs something; [message] is the field's own words for it. */
        data class Missing(val message: String?) : Problem

        data class Refused(val message: String) : Problem

        /** Too short, too long, or not one of the choices. */
        data object Unfit : Problem
    }

    /** What the form starts with: each saved setting whose field still shows, or else the field's default. */
    fun start(): Map<String, String> = buildMap {
        val before = saved.orEmpty()
        for (field in fields) {
            if (field.isSecret) continue
            val applies = shows(field, before)
            if (applies || field.key !in this) put(field.key, value(field, if (applies) before else emptyMap()))
        }
    }

    fun visible(values: Map<String, String>): List<ProviderSetting> = fields.filter { shows(it, values) }

    /** The saved secrets still count: nothing they can reach has changed. */
    fun keepsSecrets(values: Map<String, String>): Boolean = saved != null && fields.filter { it.scopesSecrets }.all { reach(it, values) == reach(it, saved) }

    fun problem(field: ProviderSetting, values: Map<String, String>): Problem? {
        val raw = values[field.key].orEmpty()
        if (field.isToggle && raw !in listOf("", "true", "false") || field.isSelect && raw.isNotEmpty() && field.options.none { it.value == raw }) return Problem.Unfit
        val value = value(field, values)
        if (value.isEmpty()) return if (!field.required || field.isSecret && keepsSecrets(values)) null else Problem.Missing(field.requiredMessage)
        if (value.length < (field.minLength ?: 0) || value.length > (field.maxLength ?: Int.MAX_VALUE)) return Problem.Unfit
        // A pattern this platform cannot read is left to the server.
        return field.checks.firstOrNull { check -> runCatching { !Regex(check.pattern).containsMatchIn(value) }.getOrDefault(false) }?.let { Problem.Refused(it.message) }
    }

    /** The form can be sent. A field with its own words for being empty says them then. */
    fun ready(values: Map<String, String>): Boolean = visible(values).all { field -> problem(field, values).let { it == null || it is Problem.Missing && it.message != null } }

    /** The visible fields that hold something. */
    fun submission(values: Map<String, String>): ProviderSubmission {
        val (secrets, settings) = visible(values).map { it to value(it, values) }.filter { it.second.isNotEmpty() }.partition { it.first.isSecret }
        return ProviderSubmission(settings.associate { it.first.key to it.second }, secrets.associate { it.first.key to it.second })
    }

    private fun shows(field: ProviderSetting, values: Map<String, String>): Boolean {
        val condition = field.visibleWhen ?: return true
        val value = fields.firstOrNull { it.key == condition.key }?.let { value(it, values) } ?: values[condition.key].orEmpty().trim()
        return if (condition.equals == null) value.isNotEmpty() else value == condition.equals
    }

    private fun value(field: ProviderSetting, values: Map<String, String>): String {
        val raw = values[field.key].orEmpty()
        return when (field.kind) {
            "select" -> raw.takeIf { field.options.any { option -> option.value == raw } } ?: field.default.orEmpty()
            "toggle" -> raw.takeIf { it == "true" || it == "false" } ?: field.default ?: "false"
            "list" -> raw.items().joinToString(",")
            else -> raw.trim()
        }
    }

    private fun reach(field: ProviderSetting, values: Map<String, String>): String = if (!shows(field, values)) "" else value(field, values).let {
        when (field.kind) {
            "url" -> it.trimEnd('/')
            "list" -> it.items().distinct().sorted().joinToString(",")
            else -> it
        }
    }

    private fun String.items() = split(',').map { it.trim() }.filter { it.isNotEmpty() }
}
