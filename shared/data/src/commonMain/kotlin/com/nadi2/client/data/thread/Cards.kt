package com.nadi2.client.data.thread

import kotlin.time.Instant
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

/** One button or option of an ask card. [outcome] is `created` or `cancelled` where the server names one. */
data class AskAction(val id: String, val label: String, val outcome: String? = null)

/** One change to a routine, as the server names its [field]. */
data class RoutineChange(val field: String, val before: JsonPrimitive?, val after: JsonPrimitive?)

/** One line of a receipt. [key] is the server's word for a line the app names itself, such as `length`. */
data class ReceiptItem(val name: String, val amount: String, val key: String? = null, /** The service's cheapest choice, as none was picked. */ val cheapest: Boolean = false)

/** A purchase as the page shows it, or a paid job as its service quoted it. Nothing in it is checked. */
data class AskReceipt(
    val items: List<ReceiptItem> = emptyList(),
    /** What is paid. */
    val amount: String? = null,
    /** The page's total, beside a button that names an amount of its own. */
    val total: String? = null,
    val more: Int = 0,
    /** The page may list even more than [more]. */
    val moreAtLeast: Boolean = false,
    /** The pay button's words. */
    val button: String? = null,
    /** [amount] is what the button says, and not the page's total. */
    val amountOnButton: Boolean = false,
    val quote: JobQuote? = null,
)

/** What a service asks for a job: [credits], or null when it did not say. [earlier] when it is priced by a quote it gave before. */
data class JobQuote(val service: String, val credits: Double?, val earlier: Boolean = false)

/** Why a command asks every time: it is one that [ALWAYS] does, or no rule can speak for it. */
enum class RuleLimit { ALWAYS, NO_RULE }

/**
 * The [action] of a permission as the server describes it, sent back as it is for a rule to edit.
 * Only the server knows whether one can be written from it.
 */
data class RuleDraft(val action: JsonObject) {
    /** The computer the rule is for. */
    val deviceId: String? get() = action.str("deviceId")

    val isCommand: Boolean get() = action.str("command") != null
}

/** What became of a rule saved from a permission. */
enum class SavedRule { NEW, ALREADY }

/**
 * The routines a card's call is part of, which the person has yet to approve: the bot wrote or
 * changed them, [afterOutsideContent] after reading something from outside.
 */
data class UnapprovedRoutine(val afterOutsideContent: Boolean, val routines: List<Pair<String, String>>)

/** How to undo a change to a bot. The server refuses it when the bot was changed since. */
sealed interface BotUndo {
    data class Instructions(val versionId: String, val expected: String) : BotUndo

    /** Settings as the server wrote them, sent back as they are. */
    data class Settings(val before: JsonObject, val expected: JsonObject) : BotUndo
}

/** Something to finish after a bot was brought in from elsewhere. */
data class SetupItem(val name: String, val needs: List<SetupNeed>, val place: SetupPlace? = null, /** Nobody but the person can tell when it is done. */ val checkYourself: Boolean = false)

/** What an item needs, by the server's [kind], and the names that go with it. */
data class SetupNeed(val kind: String, val names: String = "")

/** Where an item is finished. */
sealed interface SetupPlace {
    data object Models : SetupPlace
    data class Server(val serverId: String) : SetupPlace
    data class Routine(val routineId: String) : SetupPlace
}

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
 * [secretPart] and [botChangePart] read.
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
    val text = o.str("text").orEmpty().let { if (approval) plainTitle(it) else unescaped(it) }
    val receipt = (o["receipt"] as? JsonObject)?.let(::receiptOf)
    // The same job in words, where the service's own code for an earlier quote says nothing to a person.
    val detail = o.str("detail")?.let { if (receipt?.quote?.earlier == true) it.replace(QUOTE_CODE, "") else it }?.takeIf { it.isNotBlank() }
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
        instructionUpdate = instructions != null,
        draft = (o["outgoingDraft"] as? JsonObject)?.let(::draftOf),
        routine = (o["routineUpdate"] as? JsonObject)?.objects("changes").orEmpty().map {
            RoutineChange(it.str("field").orEmpty(), it["before"] as? JsonPrimitive, it["after"] as? JsonPrimitive)
        },
        receipt = receipt,
        computer = (o["botComputerAsk"] as? JsonObject)?.let {
            ComputerAsk(it.str("fromBotName").orEmpty(), it.str("toBotName").orEmpty(), it.str("computerName").orEmpty(), it.str("app"), it.str("ownerRequest"))
        },
        readOutsideContent = o["outsideContent"] is JsonObject,
        outsideReason = (o["outsideContent"] as? JsonObject)?.str("reason")?.let(::plainReason),
        commandPurpose = o.str("commandPurpose")?.trim()?.takeIf { it.isNotEmpty() },
        detailIsMarkdown = !approval && o.bool("detailMarkdown") && o.str("detailFormat") != "code",
        ruleLimit = when {
            o.bool("alwaysAsks") -> RuleLimit.ALWAYS
            o.bool("rulesCannotApprove") -> RuleLimit.NO_RULE
            else -> null
        },
        uncovered = (o["uncovered"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull },
        unapprovedRoutine = (o["unapprovedRoutine"] as? JsonObject)?.let { r ->
            r.objects("routines").mapNotNull { routine -> routine.str("id")?.let { it to routine.str("name").orEmpty() } }.takeIf { it.isNotEmpty() }
                ?.let { UnapprovedRoutine(afterOutsideContent = r.str("approval") == "outside", it) }
        },
        anySite = approval && ANSWER_ALWAYS in ids && o.bool("anySite"),
        newInstructions = instructions?.str("after"),
        existingRule = (o["existingRule"] as? JsonPrimitive)?.contentOrNull,
        ruleDraft = if (approval && ANSWER_ALWAYS !in ids) ruleDraftOf(o) else null,
        email = if (approval) emailOf(o, detail) else null,
    )
}

/**
 * What "Always allow..." starts from, under the web app's conditions: the server says the action can
 * have a rule, rules can judge the command, and the person has approved the routines it is part of.
 * The server leaves the draft out where the person has the rule already.
 */
private fun ruleDraftOf(o: JsonObject): RuleDraft? {
    if (!o.bool("standingAllowed") || o["unapprovedRoutine"] is JsonObject) return null
    if (o.bool("rulesCannotApprove") && o.bool("rulesCannotCover") && !o.bool("alwaysAsks")) return null
    return (o["ruleDraft"] as? JsonObject)?.let(::RuleDraft)
}

/** Who an email goes to, and what it says. */
data class EmailAsk(
    val to: List<String>,
    val cc: List<String>,
    /** The addresses the question is about. */
    val new: Set<String>,
    val subject: String,
    val body: String,
)

private fun emailOf(o: JsonObject, detail: String?): EmailAsk? {
    val envelope = o["emailEnvelope"] as? JsonObject ?: return null
    fun strings(from: JsonObject, key: String) = (from[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    val to = strings(envelope, "to")
    val cc = strings(envelope, "cc")
    if (to.isEmpty() && cc.isEmpty()) return null
    // The subject comes first, apart from the text by an empty line.
    val text = detail.orEmpty()
    val apart = text.indexOf("\n\n")
    return EmailAsk(to, cc, strings(o, "emailRecipients").toSet(), if (apart < 0) "" else text.substring(0, apart), if (apart < 0) text else text.substring(apart + 2))
}

private fun receiptOf(r: JsonObject): AskReceipt {
    val more = r["more"] as? JsonObject
    val quoted = r.str("amountSource") == "quote"
    val (earlier, items) = r.objects("items").partition { quoted && it.str("key") == EARLIER_QUOTE }
    return AskReceipt(
        items = items.map { ReceiptItem(it.str("name").orEmpty(), it.str("amount").orEmpty(), it.str("key"), it.bool("cheapest")) },
        amount = r.str("amount"),
        total = r.str("total"),
        more = (more?.get("count") as? JsonPrimitive)?.intOrNull ?: 0,
        moreAtLeast = more?.bool("atLeast") == true,
        button = r.str("button")?.takeIf { it.isNotBlank() },
        amountOnButton = r.str("amountSource") == "button",
        quote = if (quoted) JobQuote(r.str("quotedBy").orEmpty(), (r["credits"] as? JsonPrimitive)?.doubleOrNull, earlier = earlier.isNotEmpty()) else null,
    )
}

/** The server's word for the line that holds a service's code for a quote it gave before. */
private const val EARLIER_QUOTE = "earlierQuote"
private val QUOTE_CODE = Regex(""":?\s*\bquote:\S+""")

/** The lines of a page's order, without those that pose as the card's own, such as "Total due" for [own] "Total". */
fun List<ReceiptItem>.withoutOwnRows(own: List<String>): List<ReceiptItem> = filterNot { item ->
    val name = item.name.trim().lowercase()
    own.map { it.trim().lowercase() }.any { it.isNotEmpty() && name.startsWith(it) && name.getOrNull(it.length)?.isLetterOrDigit() != true }
}

/** The approval check's reason as one plain line. */
private fun plainReason(reason: String): String? = reason.replace(DASHES, "-").replace(SPACES, " ").trim().ifEmpty { null }

private val DASHES = Regex("[\u2010-\u2015\u2212]")
private val SPACES = Regex("\\s+")

/** A note that a bot's instructions or settings were changed from the chat; null for any other `ask` block. */
internal fun botChangePart(o: JsonObject): MessagePart.BotChange? {
    val instructions = o["instructionUpdate"] as? JsonObject
    val version = instructions?.str("undoVersionId")
    if (version != null) return MessagePart.BotChange(instructions.str("botId") ?: return null, BotUndo.Instructions(version, instructions.str("after").orEmpty()))
    val settings = o["settingsUpdate"] as? JsonObject ?: return null
    val before = settings["before"] as? JsonObject ?: return null
    if (before.isEmpty() || !UNDOABLE.containsAll(before.keys)) return null
    return MessagePart.BotChange(settings.str("botId") ?: return null, BotUndo.Settings(before, settings["after"] as? JsonObject ?: return null))
}

/** The settings the App API writes. It drops a bot's voice without a word, so a change of that has no Undo here. */
private val UNDOABLE = setOf("modelProvider", "modelId", "thinkingLevel")

/** A `point_source` block; null without the app it is in. */
internal fun pointedAtPart(o: JsonObject): MessagePart.PointedAt? {
    val app = o.str("app")?.takeIf { it.isNotBlank() } ?: return null
    return MessagePart.PointedAt(app, o.str("label").orEmpty(), listOf("text", "context", "windowTitle", "pageTitle", "pageUrl").mapNotNull { key -> o.str(key)?.takeIf { it.isNotBlank() } })
}

/** One line of an `import_setup` block's list. */
internal fun setupItemOf(o: JsonObject): SetupItem? {
    val name = (o.str("title") ?: o.str("name"))?.takeIf { it.isNotBlank() } ?: return null
    val needs = o.objects("needs").map { need ->
        val names = (need["names"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        val provider = need.str("provider")
        val name = if (need.str("kind") == "chat_app" && provider != null) chatAppName(provider) else provider ?: need.str("name").orEmpty()
        SetupNeed(need.str("kind").orEmpty(), if (names.isEmpty()) name else names.joinToString(", "))
    }
    return when (o.str("kind")) {
        "model" -> SetupItem(name, listOf(SetupNeed("api_key", o.str("providerName") ?: o.str("provider").orEmpty())), SetupPlace.Models)
        "routine" -> SetupItem(name, listOf(SetupNeed("turn_on")), o.str("routineId")?.let(SetupPlace::Routine))
        "mcp" -> SetupItem(name, needs, o.str("serverId")?.let(SetupPlace::Server), checkYourself = needs.any { it.kind == "program" || it.kind == "local_paths" })
        else -> SetupItem(name, needs, checkYourself = true)
    }
}

/** A card's words without the server's markdown escapes: they are drawn as plain text. */
internal fun unescaped(text: String): String = text.replace(ESCAPED, "$1")

private val ESCAPED = Regex("""\\([\\`*_{}\[\]()#+\-.!|>~<])""")

/**
 * A permission's title as plain words: the server sets names in bold and escapes the Markdown in
 * them, so a star that is part of a name stays.
 */
internal fun plainTitle(text: String): String = text.replace(ESCAPED_OR_BOLD) { found ->
    val bold = found.groups[1]?.value ?: return@replace unescaped(found.value)
    // Stars around spaces are not bold.
    if (bold.last().isWhitespace()) "**${unescaped(bold)}**" else unescaped(bold)
}

private val ESCAPED_OR_BOLD = Regex("""\\.|\*\*(?![\s*])((?:\\.|[^\\])+?)\*\*""")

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

internal fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
internal fun JsonObject.bool(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true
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

    /** The card before it in the message is answered first. */
    HELD,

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

/** An answer to its message goes to a card before it. */
val MessagePart.isHeld: Boolean
    get() = this is MessagePart.Ask && held || this is MessagePart.Secret && held

/** A card without an answer, on which a reply waits. Of several asks in a message only the first does. */
val MessagePart.waitsForPerson: Boolean
    get() = this is MessagePart.Ask && !answered && !held || this is MessagePart.Secret && !answered && !held ||
        this is MessagePart.ToolQuestion && status == ToolQuestionStatus.PENDING || this is MessagePart.Computer && request == ComputerRequest.WAITING

/** It ended in a yes: not denied, cancelled or expired. */
val MessagePart.Ask.accepted: Boolean
    get() = !expired && answer != ANSWER_DENY && actions.firstOrNull { it.id == answer }?.outcome != "cancelled"

/** A settled permission's line: the question as a statement, "Allow" and the question mark taken off. */
fun settledApprovalTitle(text: String): String = text.trim().replace(LEADING_ALLOW, "").removeSuffix("?")

private val LEADING_ALLOW = Regex("^Allow\\s+", RegexOption.IGNORE_CASE)
