package com.nadi2.client.data.thread

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlin.time.Instant

/** One button or option of an ask card. [outcome] is `created` or `cancelled` where the server names one. */
data class AskAction(val id: String, val label: String, val outcome: String? = null)

/** An email or message a bot wants to send. The server takes [values] back as the approval. */
data class OutgoingDraft(val source: String, val to: String, val subject: String?, val body: String, val values: JsonObject)

/** One change to a routine, as the server names its [field]. */
data class RoutineChange(val field: String, val before: JsonPrimitive?, val after: JsonPrimitive?)

/** What a purchase card lists: names and amounts, and the total when known. */
data class AskReceipt(val items: List<Pair<String, String>>, val total: String?, val more: Int = 0)

/** A computer call another of the person's bots asked for. */
data class ComputerAsk(val fromBot: String, val toBot: String, val computer: String, val app: String?, val ownerRequest: String?)

/** The server's word for how a card's answer was recorded. */
const val ANSWER_ALLOW = "allow"
const val ANSWER_ALWAYS = "always"
const val ANSWER_ALLOW_RUN = "run"
const val ANSWER_DENY = "deny"

/** The answer that allows every site, which the server records for an "Always allow" on any site. */
const val ANSWER_ALLOW_ANY_SITE = "always_any_site"

private val APPROVAL_IDS = setOf(ANSWER_ALLOW, ANSWER_ALWAYS, ANSWER_ALLOW_RUN, ANSWER_DENY)

/** An option that opens a screen only the web app has, so it is not offered here. */
private const val IMPORT_ACTION = "agent-import"

/** A field of a tool's form. Every word in it is the tool server's own, so it is shown as plain text. */
sealed interface ToolField {
    val name: String
    val label: String
    val description: String?
    val required: Boolean

    data class Text(
        override val name: String,
        override val label: String,
        override val description: String?,
        override val required: Boolean,
        /** `email`, `uri`, `date`, `date-time`, or null for plain text. */
        val format: String?,
        val maxLength: Int,
        val default: String?,
    ) : ToolField

    data class Number(
        override val name: String,
        override val label: String,
        override val description: String?,
        override val required: Boolean,
        val integer: Boolean,
        val default: String?,
    ) : ToolField

    data class YesNo(
        override val name: String,
        override val label: String,
        override val description: String?,
        override val required: Boolean,
        val default: Boolean?,
    ) : ToolField

    data class Choice(
        override val name: String,
        override val label: String,
        override val description: String?,
        override val required: Boolean,
        /** Value and label. */
        val options: List<Pair<String, String>>,
        val default: String?,
    ) : ToolField
}

enum class ToolQuestionStatus { PENDING, ACCEPTED, DECLINED, EXPIRED }

/** What a person has filled in for one field. A date-time keeps its date in [text] and its time in [time]. */
data class FieldDraft(val text: String = "", val time: String = "", val on: Boolean? = null)

enum class FieldProblem { REQUIRED, NOT_A_NUMBER, NOT_A_TIME }

/** The form as it is sent, or what has to be put right first, by field name. */
data class ToolFormResult(val values: JsonObject, val problems: Map<String, FieldProblem>)

/**
 * What a field starts with, as on the other Nadi2 apps: the server's default; a required yes or no
 * starts off and a required choice on its first option. Others start empty, and an untouched
 * optional field sends nothing.
 */
fun ToolField.initialDraft(zone: TimeZone): FieldDraft = when (this) {
    is ToolField.YesNo -> FieldDraft(on = default ?: if (required) false else null)
    is ToolField.Choice -> FieldDraft(text = default ?: if (required) options.first().first else "")
    is ToolField.Number -> FieldDraft(text = default.orEmpty())
    is ToolField.Text -> if (format == "date-time") {
        val local = default?.let { localDateTime(it, zone) }
        if (local == null) FieldDraft() else FieldDraft(local.date.toString(), formatTime(local.time))
    } else {
        FieldDraft(text = default.orEmpty())
    }
}

private fun localDateTime(value: String, zone: TimeZone): LocalDateTime? =
    runCatching { Instant.parse(value).toLocalDateTime(zone) }.getOrNull() ?: runCatching { LocalDateTime.parse(value) }.getOrNull()

private fun formatTime(time: LocalTime) = "${time.hour.toString().padStart(2, '0')}:${time.minute.toString().padStart(2, '0')}"

private val TIME = Regex("""(\d{1,2})[:.]?(\d{2})""")
private val NUMBER = Regex("""-?(\d+([.,]\d+)?|[.,]\d+)""")

/** A typed time: `19:30`, `9:05` or `1930`. */
fun parseTime(text: String): LocalTime? = TIME.matchEntire(text.trim())?.let { match ->
    val (hour, minute) = match.destructured
    runCatching { LocalTime(hour.toInt(), minute.toInt()) }.getOrNull()
}

/** The values to send for [drafts]: empty fields left out, numbers parsed, and a date-time with its offset. */
fun toolFormValues(fields: List<ToolField>, drafts: Map<String, FieldDraft>, zone: TimeZone): ToolFormResult {
    val problems = LinkedHashMap<String, FieldProblem>()
    val values = buildJsonObject {
        for (field in fields) {
            val draft = drafts[field.name] ?: FieldDraft()
            val text = draft.text.trim()
            when {
                field is ToolField.YesNo -> when {
                    draft.on != null -> put(field.name, JsonPrimitive(draft.on))
                    field.required -> problems[field.name] = FieldProblem.REQUIRED
                }
                field is ToolField.Text && field.format == "date-time" -> {
                    val date = runCatching { LocalDate.parse(text) }.getOrNull()
                    val time = parseTime(draft.time)
                    when {
                        date == null && draft.time.isBlank() -> if (field.required) problems[field.name] = FieldProblem.REQUIRED
                        date == null -> problems[field.name] = FieldProblem.REQUIRED
                        time == null -> problems[field.name] = FieldProblem.NOT_A_TIME
                        else -> put(field.name, JsonPrimitive(LocalDateTime(date, time).toInstant(zone).toString()))
                    }
                }
                text.isEmpty() -> if (field.required) problems[field.name] = FieldProblem.REQUIRED
                field is ToolField.Number -> {
                    // A comma-decimal keyboard types 1,5.
                    val number = text.takeIf { NUMBER.matches(it) }?.replace(',', '.')
                    when {
                        number == null -> problems[field.name] = FieldProblem.NOT_A_NUMBER
                        number.toLongOrNull() != null -> put(field.name, JsonPrimitive(number.toLong()))
                        else -> put(field.name, JsonPrimitive(number.toDouble()))
                    }
                }
                field is ToolField.Choice -> put(field.name, JsonPrimitive(draft.text))
                // Plain text goes as typed; addresses and dates without stray spaces.
                else -> put(field.name, JsonPrimitive(if ((field as ToolField.Text).format == null) draft.text else text))
            }
        }
    }
    return ToolFormResult(values, problems)
}

/**
 * An `ask` block as a card, or null for the kinds that are not a question or a permission: what
 * [secretPart] reads, and notes about a change already made.
 */
internal fun askPart(o: JsonObject): MessagePart.Ask? {
    if (o.str("input") == "secret" || o["settingsUpdate"] is JsonObject) return null
    val instructions = o["instructionUpdate"] as? JsonObject
    if (instructions?.str("undoVersionId") != null) return null
    val actions = o.objects("actions").mapNotNull { a ->
        AskAction(a.str("id") ?: return@mapNotNull null, a.str("label").orEmpty(), a.str("outcome"))
    }
    val ids = actions.map { it.id }.toSet()
    val effect = o.str("approvalEffectId") != null
    val approval = effect && ANSWER_ALLOW in ids && ANSWER_DENY in ids && APPROVAL_IDS.containsAll(ids)
    // A permission in a shape this app does not know is never offered as a plain question.
    if (!approval && (effect || instructions != null)) return null
    val text = unescaped(o.str("text").orEmpty())
    val detail = o.str("detail")?.takeIf { it.isNotBlank() }
    if (text.isBlank() && detail == null) return null
    return MessagePart.Ask(
        text = text,
        approval = approval,
        actions = if (approval) actions else actions.filter { it.id != IMPORT_ACTION },
        detail = detail,
        detailIsCode = o.str("detailFormat")?.let { it == "code" } ?: approval,
        site = o.str("site"),
        answered = o.str("status") == "answered",
        answer = o.str("answer")?.takeIf { it.isNotEmpty() },
        answeredByMessage = o.str("answerMessageId") != null,
        dismissed = o.bool("dismissed"),
        expired = o.bool("expired"),
        staysOpen = o.bool("staysOpen"),
        instructionUpdate = instructions != null,
        draft = (o["outgoingDraft"] as? JsonObject)?.let(::draftOf),
        routine = (o["routineUpdate"] as? JsonObject)?.objects("changes").orEmpty().map {
            RoutineChange(it.str("field").orEmpty(), it["before"] as? JsonPrimitive, it["after"] as? JsonPrimitive)
        },
        receipt = (o["receipt"] as? JsonObject)?.let { r ->
            AskReceipt(
                r.objects("items").map { it.str("name").orEmpty() to it.str("amount").orEmpty() },
                r.str("total") ?: r.str("amount"),
                ((r["more"] as? JsonObject)?.get("count") as? JsonPrimitive)?.intOrNull ?: 0,
            )
        },
        computer = (o["botComputerAsk"] as? JsonObject)?.let {
            ComputerAsk(it.str("fromBotName").orEmpty(), it.str("toBotName").orEmpty(), it.str("computerName").orEmpty(), it.str("app"), it.str("ownerRequest"))
        },
        readOutsideContent = o["outsideContent"] is JsonObject,
    )
}

/** A card's words without the server's markdown escapes: they are drawn as plain text. */
internal fun unescaped(text: String): String = text.replace(ESCAPED, "$1")

private val ESCAPED = Regex("""\\([\\`*_{}\[\]()#+\-.!|>~<])""")

private fun draftOf(o: JsonObject): OutgoingDraft? {
    val values = o["values"] as? JsonObject ?: return null
    return OutgoingDraft(o.str("source").orEmpty(), values.str("to").orEmpty(), values.str("subject"), values.str("body").orEmpty(), values)
}

/** A `tool_question` block as a card, or null when its form holds a field this app does not know. */
internal fun toolQuestionPart(o: JsonObject): MessagePart.ToolQuestion? {
    val question = o["question"] as? JsonObject ?: return null
    val fields = question.objects("fields").map { fieldOf(it) ?: return null }
    return MessagePart.ToolQuestion(
        source = question.str("source").orEmpty(),
        message = question.str("message").orEmpty(),
        fields = fields,
        status = when (o.str("status")) {
            "pending" -> ToolQuestionStatus.PENDING
            "accepted" -> ToolQuestionStatus.ACCEPTED
            "declined" -> ToolQuestionStatus.DECLINED
            else -> ToolQuestionStatus.EXPIRED
        },
        expiresAt = o.str("expiresAt")?.let { runCatching { Instant.parse(it) }.getOrNull() },
    )
}

private fun fieldOf(o: JsonObject): ToolField? {
    val name = o.str("name") ?: return null
    val label = o.str("label")?.takeIf { it.isNotBlank() } ?: name
    val description = o.str("description")?.takeIf { it.isNotBlank() }
    val required = o.bool("required")
    val default = o["default"] as? JsonPrimitive
    return when (o.str("type")) {
        "text" -> ToolField.Text(name, label, description, required, o.str("format"), (o["maxLength"] as? JsonPrimitive)?.intOrNull ?: 2_000, default?.contentOrNull)
        "number" -> ToolField.Number(name, label, description, required, o.bool("integer"), default?.let(::plainNumber))
        "boolean" -> ToolField.YesNo(name, label, description, required, default?.booleanOrNull)
        "choice" -> {
            val options = o.objects("options").mapNotNull { (it.str("value") ?: return@mapNotNull null) to it.str("label").orEmpty() }
            if (options.isEmpty()) null else ToolField.Choice(name, label, description, required, options, default?.contentOrNull)
        }
        else -> null
    }
}

/** A default as a person would type it: `3`, not `3.0`. */
private fun plainNumber(value: JsonPrimitive): String? = value.doubleOrNull?.let { number ->
    if (number % 1.0 == 0.0 && number > -1e15 && number < 1e15) number.toLong().toString() else value.contentOrNull
}

private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
private fun JsonObject.bool(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true
private fun JsonObject.objects(key: String): List<JsonObject> = (this[key] as? JsonArray).orEmpty().mapNotNull { it: JsonElement -> it as? JsonObject }

/** Why an answer did not go through. */
sealed interface CardError {
    /** The server could not be reached. */
    data object Offline : CardError

    /** The question was answered elsewhere, or its reply ended. */
    data object Closed : CardError

    /** The server refused it and said why, such as a field that is not valid. */
    data class Refused(val reason: String) : CardError

    /** The saved login or key this replaces is blocked for bots. */
    data object VaultBlocked : CardError

    /** The saved login or key this replaces is kept for other bots. */
    data object VaultOtherBots : CardError

    /** The Vault has no room for another item. */
    data object VaultFull : CardError
}

/**
 * An answer on its way from a card. It stays after it was sent ([error] null), so the card cannot
 * be answered twice before the chat shows the recorded answer. [answer] is empty for a secret.
 */
data class CardSend(val answer: String, val error: CardError? = null) {
    val busy: Boolean get() = error == null
}

/** Whether a card that has no answer yet can take one. */
enum class CardAccess {
    OPEN,

    /** Its reply is still getting ready to wait, or is going on after an answer. */
    BUSY,

    /** It waits for another person, whose request it was. */
    SOMEONE_ELSE,

    /** Its reply ended without an answer. */
    CLOSED,
}

/**
 * An answered permission that shrinks to one quiet line, as the current app shows it: any approval
 * but a drafted email or message, a routine's changes, a purchase, or a change to instructions.
 */
val MessagePart.Ask.isSettled: Boolean
    get() = answered && approval && draft == null && routine.isEmpty() && receipt == null && !instructionUpdate

/** It ended in a yes: not denied, cancelled or expired. */
val MessagePart.Ask.accepted: Boolean
    get() = !expired && answer != ANSWER_DENY && actions.firstOrNull { it.id == answer }?.outcome != "cancelled"

/** A settled permission's line: the question as a statement, "Allow" and the question mark taken off. */
fun settledApprovalTitle(text: String): String = text.trim().replace(LEADING_ALLOW, "").removeSuffix("?")

private val LEADING_ALLOW = Regex("^Allow\\s+", RegexOption.IGNORE_CASE)
