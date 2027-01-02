package com.nadi2.client.data.watch

import com.nadi2.client.api.app.ThreadsGetResponse
import com.nadi2.client.data.offline.SecretMask
import com.nadi2.client.data.thread.IMPORT_ACTION
import com.nadi2.client.data.thread.askPart
import com.nadi2.client.data.thread.toChatMessage
import com.nadi2.client.data.thread.transcriptView
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/*
 * A chat as the Watch gets it: the last messages as plain words, and the one question it may answer.
 * A question goes to the Watch only when all there is to know about it fits there. Any other request
 * is answered on the iPhone. So is every permission: the server does not say which of them act in a
 * connected app, or which of those cost money. Of a permission the title goes along, to say what the
 * iPhone is needed for, and nothing else. Of any other such request nothing does.
 */

/** What answers on the iPhone alone. */
internal val PHONE_PROMPT = WatchPrompt(WatchPromptKind.PHONE, "", options = emptyList())

/** A secret, a password, a code or a login to type in. Its own words can say what for, so they stay on the iPhone. */
internal val SECRET_PROMPT = PHONE_PROMPT.copy(secret = true)

/**
 * All that a question can carry and still show on the Watch. One with anything else, such as a login
 * or several answers to tick, has a form of its own on the iPhone.
 */
private val QUESTION_FIELDS = setOf(
    "kind", "text", "detail", "detailFormat", "detailMarkdown", "actions", "status", "input", "staysOpen", "narrationBefore",
)

/** The buttons of a permission. A question's own have other names. */
private val PERMISSION_IDS = setOf("allow", "deny")

/** What only a request for something secret carries. */
private val SECRET_FIELDS = setOf("credential", "oneTimeCode", "loginFields", "purpose", "sharedBrowser", "replaces")

/** All that a permission can carry and still be named. One with anything else may be about something this app does not know. */
private val PERMISSION_FIELDS = setOf(
    "kind", "text", "approvalEffectId", "actions", "status", "input", "narrationBefore", "staysOpen",
    "detail", "detailFormat", "detailMarkdown", "commandPurpose", "outgoingDraft", "instructionUpdate", "routineUpdate", "receipt",
    "emailEnvelope", "emailRecipients", "botComputerAsk", "outsideContent", "site", "anySite",
    "standingAllowed", "unapprovedRoutine", "alwaysAsks", "uncovered", "rulesCannotApprove", "rulesCannotCover", "ruleDraft", "existingRule",
)

/** Words of a title that may be about something secret, in English and Malay. Such a title is not sent. */
private val SECRET_WORDS = Regex(
    """(?<!\p{L})(?:secret|key|password|passwd|passcode|passphrase|passkey|pin|otp|tac|cvv|cvc|code|login|log[ -]?in|sign[ -]?in|credential|token|jwt""" +
        """|rahsia|kunci|kata[ -]?(?:laluan|sandi|kunci)|kod|log masuk|daftar masuk)s?(?!\p{L})""",
    RegexOption.IGNORE_CASE,
)
private val BLANKS = Regex("""[\s\p{Cc}]+""")

/** What the iPhone shows and the Watch leaves out. A question after one of these is often about it. */
private val SEEN_ON_PHONE = setOf("image", "file", "page", "chart", "products", "card", "app")

private const val MOST_OPTIONS = 12
private const val PROMPT_BYTES = 8_192
private const val TITLE_LENGTH = 200
private const val MESSAGES = 16
private const val MESSAGE_LENGTH = 1_000

/** Under the 64 KB a Watch message carries, with room for what else is in the answer. */
private const val THREAD_BYTES = 40_000
private val WORKING = setOf("queued", "leased", "running")

private fun JsonObject.text(name: String) = (this[name] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.has(name: String) = this[name].let { it != null && it !is JsonNull }

/** Whether [name] holds something other than words, which [text] would pass over. */
private fun JsonObject.garbles(name: String) = has(name) && (this[name] as? JsonPrimitive)?.isString != true

private val ThreadsGetResponse.MessagesItem.cards: List<JsonObject> get() = blocks.filterIsInstance<JsonObject>()

/** The first request of a bot's message that nobody answered: an answer goes to that one. */
internal val ThreadsGetResponse.MessagesItem.pendingAsk: JsonObject?
    get() = cards.takeIf { role == "bot" }?.firstOrNull { it.text("kind") == "ask" && it.text("status") != "answered" }

private val ThreadsGetResponse.MessagesItem.waitsOnPhone: Boolean
    get() = role == "bot" && cards.any {
        when (it.text("kind")) {
            "mcp_approval" -> it.text("status") in setOf(null, "pending")
            "tool_question" -> it.text("status") == "pending"
            else -> false
        }
    }

/** Whether this asks to allow something, and is no question of the bot's own. */
private val JsonObject.asksPermission: Boolean
    get() = has("approvalEffectId") || (this["actions"] as? JsonArray).orEmpty().any { (it as? JsonObject)?.text("id") in PERMISSION_IDS }

private val JsonObject.asksSecret: Boolean get() = text("input") == "secret" || SECRET_FIELDS.any(::has)

/** The title of a permission, when it is certain that this is one and that its title names nothing secret. */
private val JsonObject.permissionTitle: String?
    get() {
        if (asksSecret || garbles("text") || garbles("input") || text("input") !in setOf(null, "text") || keys.any { it !in PERMISSION_FIELDS && has(it) }) return null
        val title = askPart(this)?.takeIf { it.approval }?.text?.replace(BLANKS, " ")?.trim() ?: return null
        return title.cut(TITLE_LENGTH).takeIf { title.any(Char::isLetterOrDigit) && !SECRET_WORDS.containsMatchIn(title) && !SecretMask().finds(title) }
    }

/** [block] as the Watch shows it when only the iPhone can answer it. */
private fun phonePrompt(block: JsonObject): WatchPrompt =
    if (block.asksSecret) SECRET_PROMPT else block.permissionTitle?.let { PHONE_PROMPT.copy(title = it) } ?: PHONE_PROMPT

/** [block] as the Watch shows it. */
internal fun watchPrompt(block: JsonObject): WatchPrompt {
    if (block.asksPermission || block.asksSecret) return phonePrompt(block)
    if (listOf("text", "detail", "detailFormat", "input").any(block::garbles)) return PHONE_PROMPT
    val title = block.text("text").orEmpty()
    val detail = block.text("detail")?.takeIf { it.isNotBlank() }
    val options = when (val actions = block["actions"]) {
        null, JsonNull -> emptyList()
        is JsonArray -> actions.map { a ->
            val action = a as? JsonObject
            WatchOption(action?.text("id") ?: return PHONE_PROMPT, action.text("label") ?: return PHONE_PROMPT, action.text("outcome"))
        }
        else -> return PHONE_PROMPT
    }
    val ids = options.map { it.id }.toSet()
    if (block.text("input") !in setOf(null, "text") || options.size > MOST_OPTIONS || options.size != ids.size) return PHONE_PROMPT
    if (title.isBlank() && detail == null || block.keys.any { it !in QUESTION_FIELDS && block.has(it) }) return PHONE_PROMPT
    // Moving from another assistant is done in the app, and the iPhone's card leaves it out too.
    val prompt = WatchPrompt(WatchPromptKind.QUESTION, title, detail, options.filter { it.id != IMPORT_ACTION })
    return prompt.takeIf { bytesOf(WatchPrompt.serializer(), it) <= PROMPT_BYTES } ?: PHONE_PROMPT
}

/** Whether [answer] is one this request takes: a button it shows, or for a question without buttons any words. */
internal fun WatchPrompt.takes(answer: String): Boolean = when (kind) {
    WatchPromptKind.PHONE, WatchPromptKind.APPROVAL -> false
    WatchPromptKind.QUESTION -> options.isEmpty() || options.any { it.id == answer }
}

/** Whether the run of [message] is [userId]'s. One that names nobody is, as in the iPhone's chat. */
private fun ThreadsGetResponse.runOf(userId: String, message: ThreadsGetResponse.MessagesItem) =
    activeRuns.orEmpty().firstOrNull { it.id == message.runId && (it.userId == null || it.userId == userId) }

/** Whether [message] waits for an answer of [userId]'s, and not of another person in the chat. */
internal fun ThreadsGetResponse.waitsFor(userId: String, message: ThreadsGetResponse.MessagesItem): Boolean =
    runOf(userId, message)?.status == "waiting_input"

/** The request of [message] that waits for [userId], as the Watch shows it. Null when none does. */
internal fun ThreadsGetResponse.promptFor(userId: String, message: ThreadsGetResponse.MessagesItem): WatchPrompt? {
    val ask = message.pendingAsk?.takeIf { waitsFor(userId, message) } ?: return null
    val before = messages.takeWhile { it.id != message.id }.takeLastWhile { it.role == "bot" }.filter { it.runId == message.runId }
    return if ((before + message).any { m -> m.cards.any { it.text("kind") in SEEN_ON_PHONE } }) phonePrompt(ask) else watchPrompt(ask)
}

internal val ThreadsGetResponse.botWorking: Boolean get() = activeRuns.orEmpty().any { it.status in WORKING }

/** What was said, with questions that were answered. An answered permission leaves no words, nor does a secret. */
private val ThreadsGetResponse.MessagesItem.words: String
    get() = cards.mapNotNull { block ->
        when (block.text("kind")) {
            "text" -> block.text("text")
            "ask" -> block.text("text")?.takeIf { block.text("status") == "answered" && !block.asksSecret && !block.asksPermission }
            else -> null
        }?.takeIf { it.isNotBlank() }
    }.joinToString("\n\n")

/** What a question of this message was answered with, when that is not a message of its own. */
private val ThreadsGetResponse.MessagesItem.cardAnswer: String?
    get() {
        val ask = cards.lastOrNull { it.text("kind") == "ask" && it.text("status") == "answered" } ?: return null
        if (ask.asksPermission || ask.asksSecret || ask.has("answerMessageId") || ask.text("dismissed") == "true") return null
        val answer = ask.text("answer")?.takeIf { it.isNotBlank() } ?: return null
        return (ask["actions"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().firstOrNull { it.text("id") == answer }?.text("label") ?: answer
    }

/** The last messages the iPhone's chat shows, and every request that waits, as many as fit. */
internal fun ThreadsGetResponse.watchMessages(userId: String): List<WatchMessage> {
    val triggers = (listOfNotNull(run?.let { it.id to it.trigger }) + activeRuns.orEmpty().map { it.id to it.trigger }).toMap()
    val shown = transcriptView(messages.map { it.toChatMessage() }, triggers, userId).messages.mapTo(HashSet()) { it.id }
    val names = members.orEmpty().associate { it.botId to it.name }
    val visible = messages.filter { it.id in shown }.flatMap { message ->
        val prompt = promptFor(userId, message) ?: PHONE_PROMPT.takeIf { message.waitsOnPhone && runOf(userId, message) != null }
        val words = message.words
        if (words.isEmpty() && prompt == null) return@flatMap emptyList()
        val byUser = message.role == "user"
        val mine = byUser && message.author.let { it == null || it.id == userId }
        val said = WatchMessage(
            message.id, mine,
            author = message.author?.name?.takeIf { byUser && !mine },
            text = words.cut(MESSAGE_LENGTH),
            prompt = prompt,
            bot = message.botId?.takeIf { groupId != null && message.role == "bot" }?.let(names::get),
            seq = message.seq,
        )
        // An answer given on the card itself is no message, so it is added in its place. In a group nobody can tell whose it was.
        val answer = message.cardAnswer.takeIf { groupId == null } ?: return@flatMap listOf(said)
        listOf(said, WatchMessage("${message.id}-answer", fromUser = true, text = answer.cut(MESSAGE_LENGTH)))
    }
    var left = THREAD_BYTES
    val kept = HashSet<String>()
    for (message in visible.asReversed().filter { it.prompt != null } + visible.takeLast(MESSAGES).asReversed().filter { it.prompt == null }) {
        val size = bytesOf(WatchMessage.serializer(), message) + 1
        if (size > left) continue
        left -= size
        kept += message.id
    }
    return visible.filter { it.id in kept }
}

/** At most [length] characters, with an ellipsis where it was cut, and no half of an emoji. */
internal fun String.cut(length: Int): String =
    if (this.length <= length) this else take(length - 1).let { if (it.last().isHighSurrogate()) it.dropLast(1) else it } + "…"

internal fun <T> bytesOf(serializer: kotlinx.serialization.KSerializer<T>, value: T): Int = WatchJson.encodeToString(serializer, value).encodeToByteArray().size
