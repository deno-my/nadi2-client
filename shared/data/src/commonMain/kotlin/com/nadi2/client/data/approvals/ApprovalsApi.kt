package com.nadi2.client.data.approvals

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.RuleDraft
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** When bots check with the person before acting. */
enum class ApprovalMode(val wire: String) {
    NEVER("never"),

    /** A model approves what is routine. */
    AUTO("auto"),
    ASK("ask"),
}

/** How bots ask. [checkerAvailable] says a model is there to approve in [ApprovalMode.AUTO]. */
data class ApprovalReview(val mode: ApprovalMode?, val checkerAvailable: Boolean)

/** One approval rule, in words. */
@Serializable
data class ApprovalRule(
    val id: String,
    /** `sentence` for a rule in the person's words, `exact`, `recipient`, or `shell_grant` for one from before. */
    val kind: String,
    val sentence: String,
    val interpretation: String = "",
    /** [ALLOW], [ASK] or [DENY]. */
    val effect: String,
    /** Lets through much more than one kind of action. */
    val broad: Boolean = false,
    val deviceId: String? = null,
    val deviceName: String? = null,
    val spaceId: String? = null,
    val createdAt: String,
    val lastUsedAt: String? = null,
    val useCount: Int = 0,
    /** The modes it does something in. */
    val appliesIn: List<String> = emptyList(),
    /** In Ask, the same command still goes ahead. */
    val repeatsInAsk: Boolean = false,
    val botName: String? = null,
) {
    /** In the person's words, or a broad older one that can be written again in words. */
    val editable: Boolean get() = isSentence || broad

    val isSentence: Boolean get() = kind == "sentence"

    fun appliesIn(mode: ApprovalMode): Boolean = mode.wire in appliesIn

    val everyMode: Boolean get() = ApprovalMode.entries.all(::appliesIn)

    companion object {
        const val ALLOW = "always_allow"
        const val ASK = "require_approval"
        const val DENY = "deny"
        const val MAX_LENGTH = 500
    }
}

/** How the approval model reads a rule before it is saved. */
@Serializable
data class RuleReading(
    /** False when the model could not be asked. */
    val checked: Boolean = false,
    val interpretation: String = "",
    val effect: String? = null,
    val tooBroad: Boolean = false,
    /** What in it asks whatever the rules say. */
    val alwaysAsks: List<String> = emptyList(),
    /** The rule the way an allowing one has to start. */
    val suggestedSentence: String? = null,
) {
    /** The parts an allowing rule cannot allow. */
    val stops: List<String> get() = if (effect == ApprovalRule.ALLOW) alwaysAsks else emptyList()

    val blocksSaving: Boolean get() = !suggestedSentence.isNullOrEmpty() || stops.isNotEmpty()
}

/** An action a rule decided. */
@Serializable
data class RuleUse(
    val id: String,
    /** Null once the rule is deleted. */
    val ruleId: String? = null,
    val ruleSentence: String,
    val summary: String,
    val decision: String,
    val deviceId: String? = null,
    /** The parts of one chained command share it, and [chainSummary] is the whole line. */
    val chainId: String? = null,
    val chainSummary: String? = null,
    val createdAt: String,
)

@Serializable
data class RuleUsePage(val uses: List<RuleUse>, val nextCursor: String? = null)

/** One entry of the log: an action, or a chained command [line] with its [parts] in order. */
data class RuleUseEntry(val key: String, val line: String?, val parts: List<RuleUse>)

/** Puts the parts of a chained command, which come newest first, together. */
fun List<RuleUse>.entries(): List<RuleUseEntry> {
    val byChain = LinkedHashMap<String, MutableList<RuleUse>>()
    for (use in this) byChain.getOrPut(use.chainId ?: use.id) { mutableListOf() }.add(0, use)
    return byChain.map { (key, parts) -> RuleUseEntry(key, parts.last().chainSummary, parts) }
}

/** How much bots may spend, in cents or the like, before a payment is refused. */
@Serializable
data class SpendingLimit(val amount: Long, val currency: String, val period: SpendingPeriod) {
    companion object {
        val CURRENCIES = listOf("usd", "eur", "gbp", "ils")
        const val MAX = 100_000_000L
    }
}

@Serializable
enum class SpendingPeriod {
    @SerialName("day") DAY,
    @SerialName("week") WEEK,
    @SerialName("month") MONTH,

    /** Counts from when the limit was set. */
    @SerialName("none") NONE,
}

/** [shown] once the account has a way to pay. */
@Serializable
data class SpendingStatus(val limit: SpendingLimit? = null, val spent: Long = 0, val shown: Boolean = false)

@Serializable
data class SpendingPayment(val id: String, val site: String, val amount: Long, val currency: String, val botName: String? = null, val createdAt: String)

/** Whole units grouped in threes by one mark, then up to two decimals after another. */
private val Grouped = Regex("""^(\d{1,3}(?:([.,\s])\d{3})(?:\2\d{3})*)(?:([.,])(\d{1,2}))?$""")
private val Plain = Regex("""^(?=[.,]?\d)(\d*)(?:[.,](\d{1,2}))?$""")

/** "200", "1,000", "12,50" or ".99" in cents; null for anything else, nothing, or more than a limit can be. */
fun parseSpendingAmount(typed: String): Long? {
    val text = typed.replace('\u00a0', ' ').replace('\u202f', ' ').trim().let { if (it.length > 1 && it.last() in ".,") it.dropLast(1) else it }
    val grouped = Grouped.matchEntire(text)?.groupValues
    if (grouped != null && grouped[3].isNotEmpty() && grouped[3] == grouped[2]) return null
    val plain = if (grouped == null) Plain.matchEntire(text)?.groupValues ?: return null else null
    val whole = grouped?.get(1)?.filter { it.isDigit() } ?: plain!![1]
    val cents = (grouped?.get(4) ?: plain!![2]).padEnd(2, '0')
    if (whole.length > 9) return null
    return ((whole.ifEmpty { "0" }).toLong() * 100 + cents.toLong()).takeIf { it in 1..SpendingLimit.MAX }
}

/** Approvals: the mode and the rules, of the account or of one space, and what rules approved and the spending limit, which only the account has. */
interface ApprovalsApi {
    suspend fun review(): Nadi2Result<ApprovalReview>

    suspend fun setMode(mode: ApprovalMode): Nadi2Result<ApprovalReview>

    suspend fun rules(): Nadi2Result<List<ApprovalRule>>

    /** Answers whether the same rule was there already. */
    suspend fun create(sentence: String, deviceId: String? = null): Nadi2Result<Boolean>

    /** Only a rule in words can be changed. */
    suspend fun update(id: String, sentence: String): Nadi2Result<Unit>

    suspend fun remove(rule: ApprovalRule): Nadi2Result<Unit>

    suspend fun preview(sentence: String, deviceId: String? = null): Nadi2Result<RuleReading>

    /** A rule for the action of a card, or nothing where the server cannot write one. */
    suspend fun draft(from: RuleDraft): Nadi2Result<String>

    /** Saves a rule and allows the request of [messageId], which the reply [runId] waits on. Answers whether the same rule was there already. */
    suspend fun saveAndAllow(chat: ChatTarget, runId: String, messageId: String, sentence: String, deviceId: String? = null): Nadi2Result<Boolean>

    suspend fun uses(cursor: String? = null): Nadi2Result<RuleUsePage>

    suspend fun spending(): Nadi2Result<SpendingStatus>

    suspend fun setSpendingLimit(limit: SpendingLimit?): Nadi2Result<SpendingStatus>

    suspend fun payments(): Nadi2Result<List<SpendingPayment>>
}

/**
 * [ApprovalsApi] over the App API, on a server with [com.nadi2.client.data.ServerRoute.APPROVAL_RULES]. With [ofSpace]
 * the mode and the rules are the own ones of the space [transport] acts in, and not the account's.
 */
class AppApiApprovals(private val transport: AppApiTransport, ofSpace: Boolean = false) : ApprovalsApi {
    private val whose = if (ofSpace) "space" else "account"
    private val scope = listOf("scope" to whose)
    private val inBody: Map<String, JsonElement> = mapOf("scope" to JsonPrimitive(whose))

    @Serializable
    private class Review(val mode: String, val checkerAvailable: Boolean = true) {
        fun toReview() = ApprovalReview(ApprovalMode.entries.firstOrNull { it.wire == mode }, checkerAvailable)
    }

    @Serializable
    private class Rules(val rules: List<ApprovalRule>)

    @Serializable
    private class Saved(val alreadySaved: Boolean = false)

    @Serializable
    private class Drafted(val sentence: String)

    @Serializable
    private class Allowed(val rule: Saved)

    override suspend fun review() = transport.get("/approvals/mode", scope, Review.serializer()).map { it.toReview() }

    override suspend fun setMode(mode: ApprovalMode) = post("/approvals/mode", inBody + ("mode" to JsonPrimitive(mode.wire)), Review.serializer()).map { it.toReview() }

    override suspend fun rules() = transport.get("/approvals/rules", scope, Rules.serializer()).map { it.rules }

    override suspend fun create(sentence: String, deviceId: String?) = post("/approvals/rules", inBody + words(sentence, deviceId), Saved.serializer()).map { it.alreadySaved }

    /** The [id] says whose rule it is; the route takes no scope. */
    override suspend fun update(id: String, sentence: String) = post("/approvals/rules/${id.encodeURLPathPart()}", words(sentence, null), JsonElement.serializer()).map { }

    override suspend fun remove(rule: ApprovalRule) =
        post("/approvals/rules/${rule.id.encodeURLPathPart()}/remove", inBody + ("kind" to JsonPrimitive(rule.kind)), JsonElement.serializer()).map { }

    override suspend fun preview(sentence: String, deviceId: String?) = post("/approvals/rules/preview", words(sentence, deviceId), RuleReading.serializer())

    override suspend fun draft(from: RuleDraft) = post("/approvals/rules/draft", from.action, Drafted.serializer()).map { it.sentence }

    override suspend fun saveAndAllow(chat: ChatTarget, runId: String, messageId: String, sentence: String, deviceId: String?): Nadi2Result<Boolean> {
        val card = listOfNotNull(chat.botId?.let { "botId" to it }, chat.groupId?.let { "groupId" to it }, "runId" to runId, "messageId" to messageId)
        return post("/approvals/rules/save-and-allow", card.associate { (key, id) -> key to JsonPrimitive(id) } + words(sentence, deviceId), Allowed.serializer()).map { it.rule.alreadySaved }
    }

    override suspend fun uses(cursor: String?) = transport.get("/approvals/uses", listOf("limit" to PAGE, "cursor" to cursor), RuleUsePage.serializer())

    override suspend fun spending() = transport.get("/approvals/spending-limit", emptyList(), SpendingStatus.serializer())

    override suspend fun setSpendingLimit(limit: SpendingLimit?) =
        post("/approvals/spending-limit", mapOf("limit" to (limit?.let { Json.encodeToJsonElement(SpendingLimit.serializer(), it) } ?: JsonNull)), SpendingStatus.serializer())

    override suspend fun payments() = transport.get("/approvals/payments", emptyList(), ListSerializer(SpendingPayment.serializer()))

    private fun words(sentence: String, deviceId: String?): Map<String, JsonElement> = buildMap {
        put("sentence", JsonPrimitive(sentence))
        deviceId?.let { put("deviceId", JsonPrimitive(it)) }
    }

    private suspend fun <T> post(path: String, body: Map<String, JsonElement>, answer: KSerializer<T>): Nadi2Result<T> =
        transport.send("POST", path, emptyList(), JsonObject(body), JsonObject.serializer(), answer)

    private companion object {
        const val PAGE = "50"
    }
}
