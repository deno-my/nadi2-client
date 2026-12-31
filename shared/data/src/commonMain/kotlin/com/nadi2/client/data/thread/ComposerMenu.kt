package com.nadi2.client.data.thread

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.api.app.ThreadsSendRequest
import com.nadi2.client.api.app.ThreadsSendResponse
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import io.ktor.http.encodeURLPathPart
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/** A skill the person's bots can use, as `GET /skills` lists it. */
@Serializable
data class Skill(val id: String, val name: String, val description: String = "")

/** A connected app `@` can name. [connectionId] is set for one the server knows as a connection, which it names to the bot itself. */
data class MentionApp(val id: String, val name: String, val connected: Boolean, val appId: String? = null, val logo: String? = null, val connectionId: String? = null)

/** What `/` does besides skills. */
enum class SlashAction { CHAT_SETTINGS, GENERAL, USAGE, SIDE_CHAT, COMPACT }

/** The message that has a bot sum up the chat so far. The server takes it only as a message of its own. */
const val COMPACT_COMMAND = "/compact"

/** The `/` or `@` being typed: the range a pick replaces, and the words after the sign. */
data class MenuQuery(val start: Int, val end: Int, val query: String)

/** The most skills the `/` menu lists. */
const val SLASH_SKILLS_SHOWN = 8

private val WORD_GOES_ON = Regex("""^(?:[\p{L}\p{N}_-]|\.[\p{L}\p{N}_])""")
private val SLASH_WORD = Regex("""^[^\s/]+$""")
private val TYPED_NAME = Regex("""(?:^|\s)@([\p{L}\p{M}\p{N}_-]*)$""")
private val NAME_PART = Regex("""^[\p{L}\p{M}\p{N}_-]*""")

/**
 * The `/query` before the caret: a `/` at the start or after a space on the caret's line, so paths
 * and web addresses never open the menu. In the middle of a message it is one word, so "yes / no"
 * stays as written. With only spaces before the `/` the query starts at 0, the start of the message.
 */
fun slashQuery(text: CharSequence, caret: Int = text.length): MenuQuery? {
    if (caret !in 0..text.length || WORD_GOES_ON.containsMatchIn(text.substring(caret))) return null
    var slash = caret - 1
    while (slash >= 0 && text[slash] != '\n') {
        if (text[slash] == '/' && (slash == 0 || text[slash - 1].isWhitespace())) {
            val query = text.substring(slash + 1, caret)
            val start = if (text.substring(0, slash).isBlank()) 0 else slash
            val opensLine = text.substring(text.lastIndexOf('\n', slash) + 1, slash).isBlank()
            val word = SLASH_WORD.matches(query) || (opensLine && query.isEmpty())
            if (if (start > 0) !word else query.firstOrNull()?.isWhitespace() == true) return null
            return MenuQuery(start, caret, query)
        }
        slash--
    }
    return null
}

/** The `@name` being typed at the caret, or null when there is none or the name is one [picked] in full. */
fun mentionQuery(text: CharSequence, caret: Int = text.length, picked: List<String> = emptyList()): MenuQuery? {
    if (caret !in 0..text.length) return null
    val before = text.substring(0, caret)
    val match = TYPED_NAME.find(before) ?: return null
    val query = match.groupValues[1]
    val start = caret - query.length - 1
    if (picked.any { text.startsWith("@$it", start) }) return null
    return MenuQuery(start, caret + NAME_PART.find(text.substring(caret))!!.value.length, query)
}

/**
 * The skills for [query]: in the middle of a message only by name, as a description would match
 * ordinary words. Those already [picked] are left out.
 */
fun slashSkills(query: MenuQuery, skills: List<Skill>, picked: List<Skill> = emptyList()): List<Skill> {
    val needle = query.query.trim()
    val taken = picked.mapTo(HashSet()) { it.id }
    return skills.filter {
        it.id !in taken && (needle.isEmpty() || it.name.contains(needle, ignoreCase = true) || (query.start == 0 && it.description.contains(needle, ignoreCase = true)))
    }.take(SLASH_SKILLS_SHOWN)
}

/** The actions for [query], which only the start of a message offers. [labels] are their names as shown and in English. */
fun slashActions(query: MenuQuery, offered: List<SlashAction>, labels: (SlashAction) -> List<String>): List<SlashAction> {
    if (query.start != 0) return emptyList()
    val needle = query.query.trim()
    return offered.filter { needle.isEmpty() || labels(it).any { label -> label.contains(needle, ignoreCase = true) } }
}

/** The [targets] for a typed name, each called by its [name]: every word must be in the name, and one that starts a word of it comes first. */
fun <T> mentionOptions(targets: List<T>, query: String, name: (T) -> String): List<T> {
    val words = query.lowercase().split(' ').filter { it.isNotBlank() }
    if (words.isEmpty()) return targets
    return targets.mapNotNull { target ->
        val whole = name(target).lowercase()
        val parts = whole.split(' ')
        var score = 0
        for (word in words) score += if (parts.any { it.startsWith(word) }) 2 else if (word in whole) 1 else return@mapNotNull null
        target to score
    }.sortedByDescending { it.second }.map { it.first }
}

/** A message as it goes to the server: its text, and the connections and bots it names. */
data class OutgoingText(val text: String, val connectionIds: List<String> = emptyList(), val botIds: List<String> = emptyList())

/**
 * [draft] with its picked [skills] as leading `/name` lines and its [apps] taken out of the text:
 * the server names a connection to the bot, and the message itself names any other app. The names
 * of the picked [bots] stay in the text.
 */
fun outgoingText(
    draft: String,
    skills: List<Skill> = emptyList(),
    apps: List<MentionApp> = emptyList(),
    /** What it says about the passages it quotes, which may name apps too and stays as written. */
    comments: List<String> = emptyList(),
    bots: List<ChatMember> = emptyList(),
): OutgoingText {
    val prefix = skills.joinToString("\n") { "/${it.name}" }
    var text = draft.trimStart()
    val kept = bots.map { it.mentionName }
    fun String.names(app: MentionApp) = mentionAt(app.name, kept.filter { it.length > app.name.length }) >= 0
    val named = apps.distinctBy { it.id }.filter { app -> text.names(app) || comments.any { it.names(app) } }
    // The longest name first, so "Google Drive" is not taken for "Google".
    for (app in named.sortedByDescending { it.name.length }) {
        while (true) {
            val at = text.mentionAt(app.name, kept)
            if (at < 0) break
            text = text.withoutToken(at, at + app.name.length + 1)
        }
    }
    text = text.trim()
    val (known, others) = named.partition { it.connected && it.connectionId != null }
    if (others.isNotEmpty()) {
        val line = "Use these connectors if relevant: ${others.map { it.name }.distinct().joinToString(", ")}."
        text = if (text.isEmpty()) line else "$text\n\n$line"
    }
    if (text.isEmpty() && known.isNotEmpty() && comments.isEmpty()) text = known.joinToString(" ") { "@${it.name}" }
    return OutgoingText(listOf(prefix, text).filter { it.isNotEmpty() }.joinToString("\n"), known.mapNotNull { it.connectionId }, bots.map { it.botId }.distinct())
}

/** Where the text names an app called [name], outside the names of the picked [bots]. */
private fun String.mentionAt(name: String, bots: List<String>): Int {
    val taken = mentionSpans(this, bots).mapTo(HashSet()) { it.start }
    var at = indexOf("@$name", ignoreCase = true)
    while (at >= 0) {
        val end = at + name.length + 1
        val starts = at == 0 || !this[at - 1].isLetterOrDigit()
        if (at !in taken && starts && (end == length || !(this[end].isLetterOrDigit() || this[end] == '_'))) return at
        at = indexOf("@$name", at + 1, ignoreCase = true)
    }
    return -1
}

/** Without the characters from [start] to [end] and one of the spaces that stood around them. */
private fun String.withoutToken(start: Int, end: Int): String {
    val before = getOrNull(start - 1)
    val after = getOrNull(end)
    return when {
        after == ' ' && (before == null || before == ' ' || before == '\n') -> removeRange(start, end + 1)
        before == ' ' && (after == null || after == '\n' || after == '\r') -> removeRange(start - 1, end)
        else -> removeRange(start, end)
    }
}

/** What a chat asks of the server besides its messages. */
class ChatApi(private val transport: AppApiTransport) {
    /** The skills for the `/` menu. */
    suspend fun skills(): Nadi2Result<List<Skill>> = transport.get("/skills", emptyList(), ListSerializer(Skill.serializer()))

    suspend fun sideChats(botId: String): Nadi2Result<List<SideChat>> =
        transport.get("/thread/side-chats", listOf("botId" to botId), ListSerializer(SideChat.serializer()))

    /** Starts a side chat at [messageId]. A repeat with the same [clientNonce] answers the same one. */
    suspend fun startSideChat(botId: String, messageId: String, clientNonce: String): Nadi2Result<String> = transport.send(
        "POST", "/thread/side-chats", emptyList(), StartSideChat(botId, messageId, clientNonce), StartSideChat.serializer(), StartedSideChat.serializer(),
    ).map { it.id }

    /** The ready-made skills a bot can offer, and which are added. */
    suspend fun curatedSkills(): Nadi2Result<List<CuratedSkill>> = transport.get("/skills/curated", emptyList(), ListSerializer(CuratedSkill.serializer()))

    suspend fun addCuratedSkill(name: String): Nadi2Result<Unit> = post("/skills/curated/${name.encodeURLPathPart()}/add")

    /** Changes a taught skill. A blank [name] keeps the one it has. */
    suspend fun updateSkillDraft(skillId: String, name: String, playbook: SkillPlaybook): Nadi2Result<Unit> = transport.send(
        "POST", skillDraft(skillId), emptyList(), SkillDraftBody(name, playbook), SkillDraftBody.serializer(), JsonElement.serializer(),
    ).map { }

    suspend fun saveSkillDraft(skillId: String, name: String): Nadi2Result<Unit> = post("${skillDraft(skillId)}/save", "name" to name)

    /** Runs the skill once in its bot's chat. */
    suspend fun trySkillDraft(skillId: String): Nadi2Result<Unit> = post("${skillDraft(skillId)}/try")

    /** Lets [botId] use the server a card asks about. */
    suspend fun approveServer(botId: String, serverId: String, threadId: String?, messageId: String): Nadi2Result<Unit> =
        post("${server(botId, serverId)}/use", "threadId" to threadId, "messageId" to messageId)

    suspend fun dismissServer(botId: String, serverId: String, threadId: String?, messageId: String): Nadi2Result<Unit> =
        post("${server(botId, serverId)}/dismiss", "threadId" to threadId, "messageId" to messageId)

    /** Answers the bot whose reply [runId] waits for the person at its computer. */
    suspend fun answerComputer(botId: String, runId: String, skipped: Boolean): Nadi2Result<Unit> =
        post("/bots/${botId.encodeURLPathPart()}/computer/release", "runId" to runId, "reason" to if (skipped) "skipped" else "done")

    /** A picture of the bot's screen while [runId] waits; null when there is none. */
    @OptIn(ExperimentalEncodingApi::class)
    suspend fun computerScreen(botId: String, runId: String): Nadi2Result<ByteArray?> =
        transport.get("/bots/${botId.encodeURLPathPart()}/computer/preview", listOf("runId" to runId), ScreenPicture.serializer())
            .map { it.image?.substringAfter("base64,", "")?.ifEmpty { null }?.let { data -> runCatching { Base64.decode(data) }.getOrNull() } }

    /** The parts [text] is spoken in; null when there is no voice for [botId]. */
    suspend fun prepareSpeech(text: String, botId: String?): Nadi2Result<List<String>?> =
        transport.send("POST", "/voice/prepare", emptyList(), Speak(text.take(MAX_SPOKEN_CHARS), botId), Speak.serializer(), SpeechParts.serializer())
            .map { if (it.ready) it.utterances else null }

    /** One part of [prepareSpeech] in the bot's voice, for the call [callId] if it is said in one. */
    suspend fun speak(text: String, botId: String?, callId: String? = null): Nadi2Result<AudioClip> =
        withTimeoutOrNull(SPEAK_TIMEOUT) { transport.sendForBytes("/voice/speak", Speak(text, botId, callId), Speak.serializer(), MAX_CLIP_BYTES) }
            ?.map { (bytes, type) -> AudioClip(bytes, type) }
            ?: Nadi2Result.Failure(Nadi2Error.Network("The voice took too long."))

    /** Undoes a change to [botId] made from the chat. The server refuses it when the bot was changed since. */
    suspend fun undoBotChange(botId: String, undo: BotUndo): Nadi2Result<Unit> {
        val bot = "/bots/${botId.encodeURLPathPart()}"
        return when (undo) {
            is BotUndo.Instructions -> send("$bot/instructions/restore", JsonObject(mapOf("versionId" to JsonPrimitive(undo.versionId), "expectedInstructions" to JsonPrimitive(undo.expected), "undo" to JsonPrimitive(true))))
            is BotUndo.Settings -> send(bot, JsonObject(undo.before + ("expectedSettings" to undo.expected)))
        }
    }

    /**
     * Runs [tool] for the connected app's card [artifactId] in message [messageId]. The server checks
     * that the message holds the card, runs only what a card may run, and refuses the rest.
     */
    suspend fun callCardTool(chat: ChatTarget, messageId: String, artifactId: String, tool: String, arguments: JsonObject): Nadi2Result<JsonObject> {
        val at = if (chat.groupId != null) "groupId" to chat.groupId else "botId" to chat.botId.orEmpty()
        val fields = listOf(at, "messageId" to messageId, "artifactId" to artifactId, "name" to tool).associate { (k, v) -> k to JsonPrimitive(v) }
        return transport.send("POST", "/thread/app-card/call-tool", emptyList(), JsonObject(fields + ("arguments" to arguments)), JsonObject.serializer(), JsonObject.serializer())
    }

    private suspend fun send(path: String, body: JsonObject): Nadi2Result<Unit> =
        transport.send("POST", path, emptyList(), body, JsonObject.serializer(), JsonElement.serializer()).map { }

    private suspend fun post(path: String, vararg fields: Pair<String, String?>): Nadi2Result<Unit> = transport.send(
        "POST", path, emptyList(), JsonObject(fields.mapNotNull { (k, v) -> v?.let { k to JsonPrimitive(it) } }.toMap()), JsonObject.serializer(), JsonElement.serializer(),
    ).map { }

    private fun skillDraft(id: String) = "/skill-drafts/${id.encodeURLPathPart()}"

    private fun server(botId: String, serverId: String) = "/bots/${botId.encodeURLPathPart()}/apps/${serverId.encodeURLPathPart()}"

    /** Sends [message], the answer to a helper at work, to that helper. The server refuses it once the helper has ended. */
    suspend fun sendToHelper(message: ThreadsSendRequest): Nadi2Result<ThreadsSendResponse> = transport.send(
        "POST", "/thread/send", emptyList(),
        JsonObject(Nadi2Json.encodeToJsonElement(ThreadsSendRequest.serializer(), message).jsonObject + ("helperReply" to JsonPrimitive(true))),
        JsonObject.serializer(), ThreadsSendResponse.serializer(),
    )
}

@Serializable
private data class StartSideChat(val botId: String, val messageId: String, val clientNonce: String)

@Serializable
private data class StartedSideChat(val id: String)

@Serializable
private data class SkillDraftBody(val name: String, val playbook: SkillPlaybook)

@Serializable
private data class Speak(val text: String, val botId: String? = null, val callId: String? = null)

@Serializable
private data class SpeechParts(val ready: Boolean, val utterances: List<String> = emptyList())

private val SPEAK_TIMEOUT = 70.seconds

@Serializable
private data class ScreenPicture(val image: String? = null)
