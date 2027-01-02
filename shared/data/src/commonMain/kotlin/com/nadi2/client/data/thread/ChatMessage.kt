package com.nadi2.client.data.thread

import com.nadi2.client.core.Nadi2Error
import kotlin.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** Who wrote a message. */
enum class MessageRole {
    USER, BOT, SYSTEM;

    companion object {
        fun of(value: String?): MessageRole = when (value) {
            "user" -> USER
            "bot" -> BOT
            else -> SYSTEM
        }
    }
}

/** One piece of a message, as the chat shows it. Block kinds the app does not show yet are left out. */
sealed interface MessagePart {
    /** Shown as a card of its own under the message's bubble. */
    val isCard: Boolean get() = this is Ask || this is Secret || this is ToolQuestion || this is Choice || this is AppConnect ||
        this is SkillInstall || this is SkillDraft || this is ServerApproval || this is Computer

    /** Markdown text. */
    data class Text(val text: String) : MessagePart

    /** An attached image. The App API does not serve the file itself yet, so it shows as a tile. */
    data class Image(val artifactId: String, val name: String, val mimeType: String, /** The sender keeps it from the bot from now on. */ val skipped: Boolean = false) : MessagePart

    /** An attached file. [size] in bytes, when known. */
    data class File(val artifactId: String, val name: String, val mimeType: String, val size: Long?) : MessagePart

    /** A page the bot saved, at the [version] it had then; 0 when the server did not say. */
    data class Page(val pageId: String, val title: String, val version: Int = 0) : MessagePart

    /** A small key and value table, such as a receipt. */
    data class Card(val lines: List<Pair<String, String>>) : MessagePart

    /** The tools the bot used for a reply, in order. [durationMillis] is how long the whole reply took, when known. */
    data class Steps(val steps: List<ToolStep>, val durationMillis: Long? = null) : MessagePart

    /** A line about the chat rather than a message: a hand-off, a note from another bot, a card the app cannot answer yet. */
    data class Notice(val text: String) : MessagePart

    /** A message from a connected chat app such as Telegram: [app]'s name, who wrote it, and what. */
    data class ChannelMessage(val app: String, val from: String, val text: String) : MessagePart

    /** What the person pointed at on their computer to ask about: the [app], what it is there, and its [details]. */
    data class PointedAt(val app: String, val label: String, val details: List<String>) : MessagePart

    /** A change to a bot that was made from the chat, and can be undone while nothing changed it since. */
    data class BotChange(val botId: String, val undo: BotUndo) : MessagePart

    /**
     * A bot's question or request for permission, waiting for the person. An [approval] is answered
     * with one of its [actions]; a question with one of its options or with typed words, or it is
     * dismissed without an answer.
     */
    data class Ask(
        val text: String,
        val approval: Boolean = false,
        val actions: List<AskAction> = emptyList(),
        val detail: String? = null,
        val detailIsCode: Boolean = false,
        /** The site "Always allow" covers, when it covers one. */
        val site: String? = null,
        val answered: Boolean = false,
        /** Another ask of its message comes first: an answer now would go to that one. */
        val held: Boolean = false,
        val answer: String? = null,
        /** It takes several of its [actions] at once. */
        val multiple: Boolean = false,
        /** The actions picked in answer to one that takes [multiple]; null while the server names none. */
        val selectedIds: List<String>? = null,
        /** The person's own words beside [selectedIds]. */
        val otherAnswer: String? = null,
        /** The answer is a message of its own in the chat. */
        val answeredByMessage: Boolean = false,
        val dismissed: Boolean = false,
        val expired: Boolean = false,
        val instructionUpdate: Boolean = false,
        val draft: OutgoingDraft? = null,
        val routine: List<RoutineChange> = emptyList(),
        val receipt: AskReceipt? = null,
        val computer: ComputerAsk? = null,
        val readOutsideContent: Boolean = false,
        /** Why the approval check asked about what was read, in its own words. */
        val outsideReason: String? = null,
        /** What the bot says its command does; the command itself is [detail]. */
        val commandPurpose: String? = null,
        /** [detail] is Markdown. Only ever a question's, never what a permission covers. */
        val detailIsMarkdown: Boolean = false,
        /** Why no rule lets it through, whatever the person has saved. */
        val ruleLimit: RuleLimit? = null,
        /** The commands no rule covers, where rules cover the others. */
        val uncovered: List<String> = emptyList(),
        val unapprovedRoutine: UnapprovedRoutine? = null,
        /** It can also be answered to allow every site. */
        val anySite: Boolean = false,
        /** The instructions an [instructionUpdate] proposes. */
        val newInstructions: String? = null,
        /** Why it asks although the person has an allowing rule for it, as the server names the reason. */
        val existingRule: String? = null,
        /** What a rule for it can be drafted from; null where it takes none. */
        val ruleDraft: RuleDraft? = null,
        /** An email to addresses the bot has not written to before; [detail] is its subject and text. */
        val email: EmailAsk? = null,
    ) : MessagePart

    /**
     * A request for a login, a key, a one-time code, a payment card or a contact. What is typed goes
     * only to the server's answer route: the chat and this app keep no copy.
     */
    data class Secret(
        val kind: SecretKind,
        val text: String,
        /** The site it is for, such as `https://api.example.com`. */
        val origin: String? = null,
        /** What a login asks for; empty for the other kinds. */
        val fields: List<LoginField> = emptyList(),
        /** The bot's own words about a code, such as where it was sent. */
        val detail: String? = null,
        /** The site of the saved login this one replaces. */
        val replaces: String? = null,
        /** The site stays signed in for everyone in the bot's space. */
        val sharedBrowser: Boolean = false,
        val answered: Boolean = false,
        /** Another ask of its message comes first: an answer now would go to that one. */
        val held: Boolean = false,
        val dismissed: Boolean = false,
        /** False when a login was used once instead of saved. */
        val remembered: Boolean = true,
    ) : MessagePart {
        /** The site as a person knows it, such as `penanghotels.example`. */
        val site: String? get() = origin?.let { siteHost(it, full = kind == SecretKind.CODE) }
    }

    /**
     * The first bot's question, "What do you want me on first?", with its lettered options. The
     * server keeps the answer on it, so every device shows the same.
     */
    data class Choice(
        val question: String,
        val options: List<ChoiceOption>,
        val subtitle: String? = null,
        /** The chosen option's id, once there is one. */
        val answerId: String? = null,
    ) : MessagePart

    /** An app the bot suggests connecting. */
    data class AppConnect(
        val name: String,
        /** What the app does, when the server says. */
        val description: String? = null,
        /** The app's id in the Connect apps list, for one that is in it. The server does not say whether such an app is connected. */
        val appId: String? = null,
        val connected: Boolean = false,
    ) : MessagePart

    /** A chart the bot drew: an Observable Plot [spec] and its rows of [data], as the server keeps them. */
    data class Chart(val name: String, val spec: JsonObject, val data: JsonArray) : MessagePart

    /** Products the bot found, shown side by side. */
    data class Products(val items: List<Product>) : MessagePart

    /** A helper the bot started for part of the work, and how it is going. */
    data class Helper(
        val name: String,
        val task: String,
        val status: HelperStatus,
        val body: String,
        val agentId: String = "",
        /** The tools it used. */
        val steps: List<ToolStep> = emptyList(),
        /** The message with the files it made. */
        val filesMessageId: String? = null,
    ) : MessagePart

    /** A remote coding agent's work: its [title], [status] as the server says it, branch and pull request. */
    data class CloudAgent(val title: String, val status: String, val url: String?, val branch: String?, val prUrl: String?) : MessagePart

    /** A routine was created, changed, switched on or off, deleted or ended: [change] is the server's word for which. */
    data class RoutineEvent(
        val change: String,
        val name: String,
        /** The bot changed what it does, and the person has yet to approve that. */
        val needsApproval: Boolean = false,
        /** A webhook starts it. */
        val webhook: Boolean = false,
    ) : MessagePart

    /** Feedback or a bug report the person sent through the bot. */
    data class FeedbackReceipt(val bug: Boolean, val description: String, val reportId: String) : MessagePart

    /** A computer's credit notice: running [low], or out of credit and paused. [text] is the server's sentence. */
    data class CreditNotice(val low: Boolean, val text: String) : MessagePart

    /** A bot this bot made, archived or deleted. [status] is the server's word. */
    data class ChildBot(val botId: String, val name: String, val status: String) : MessagePart

    /** What is left to set up after a bot was brought in from elsewhere. */
    data class ImportSetup(val items: List<SetupItem>) : MessagePart

    /** A ready-made skill the bot offers, by the name the server knows it by. */
    data class SkillInstall(val name: String) : MessagePart

    /** A skill the person taught the bot, to look over and save. */
    data class SkillDraft(val skillId: String, val name: String, val goal: String, val playbook: SkillPlaybook, val saved: Boolean) : MessagePart

    /** A tool server the bot wants to use. [address] is where it is, and with [signIn] the person signs in to it first. */
    data class ServerApproval(val serverId: String, val name: String, val address: String, val signIn: Boolean, val status: ServerCardStatus) : MessagePart

    /** A bot that needs the person at its computer, for what [text] says. [state] is the server's word for how it stands. */
    data class Computer(val request: ComputerRequest, val state: String, val text: String) : MessagePart

    /**
     * The end of a call the person made to the bot. The words of the call are messages of their own,
     * which PhoneCall puts together with this. [title] is what the bot called it, when the bot hung up,
     * and [farewell] what it says before it does.
     */
    data class VoiceCall(val callId: String?, val title: String, val seconds: Int?, val farewell: String = "") : MessagePart

    /**
     * A connected app's own card for what one of its tools did. Its document is the hidden file
     * [artifactId], which is not to be trusted, and it gets [arguments] and [result] to draw.
     */
    data class AppCard(
        val artifactId: String,
        /** The app and its account, such as `Notion (Work)`; empty when the account has no name of its own. */
        val app: String,
        /** What the tool does, in words. */
        val action: String,
        /** The account the tool ran with, as App Connect lists it. */
        val serverId: String? = null,
        val arguments: JsonObject = JsonObject(emptyMap()),
        val result: JsonObject = JsonObject(emptyMap()),
        /** The addresses the app says its card needs, as it wrote them. */
        val csp: JsonObject? = null,
        /** The tool's own description, for the card. */
        val toolInfo: JsonObject? = null,
    ) : MessagePart

    /** A card this app cannot show yet (the calls of bots). [kind] is the block's kind. */
    data class WebOnly(val kind: String) : MessagePart

    /** A small form a connected tool asks to have filled in while it works. */
    data class ToolQuestion(
        val source: String,
        val message: String,
        val fields: List<ToolField>,
        val status: ToolQuestionStatus,
        val expiresAt: Instant?,
    ) : MessagePart
}

/** One product of a [MessagePart.Products] card. [image] is the first picture's address. */
data class Product(
    val title: String,
    val href: String?,
    val image: String?,
    val price: String?,
    val badge: String?,
    val store: String?,
    val rating: Double?,
    val reviews: Int?,
)

/** How a helper stands. A helper the person stopped is stored as failed with the result "stopped". */
enum class HelperStatus { RUNNING, COMPLETED, FAILED, STOPPED }

internal const val STOPPED_HELPER_RESULT = "stopped"

/** The server's notices about a computer's credit, word for word, as its own client reads them. */
internal const val CREDIT_PAUSED_NOTICE = "Out of credit. Your computer was saved and paused."
internal val CREDIT_LOW_NOTICE = Regex("""^Credit runs out in about (\d+) minutes? \((\$\d+\.\d\d) left\)\. The computer will save and pause then\.$""")

/** Cards that need what this app does not have yet: they say to use the web. */
internal val WEB_ONLY_KINDS = setOf("call_request", "phone_call")

private fun productOf(element: JsonElement): Product? {
    val o = element as? JsonObject ?: return null
    fun str(key: String) = (o[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    val title = str("title") ?: return null
    return Product(
        title = title,
        href = str("href"),
        image = (o["images"] as? JsonArray)?.firstNotNullOfOrNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { url -> url.isNotBlank() } },
        price = str("price"),
        badge = str("badge"),
        store = str("store"),
        rating = (o["rating"] as? JsonPrimitive)?.doubleOrNull,
        reviews = (o["reviews"] as? JsonPrimitive)?.intOrNull,
    )
}

/** Whether a message of yours reached the server. */
enum class Delivery { SENT, SENDING, FAILED }

/**
 * What a message answers: the [text] of message [messageId], a passage picked in it or, when [whole], its first line.
 * A message that is only pictures has no text; [picture] is its first one.
 */
data class ReplyQuote(val messageId: String, val text: String, val whole: Boolean = false, val picture: MessagePart.Image? = null) {
    /** [text] as the server takes it: at most 2,000 characters, and no half of a surrogate pair at the end. */
    internal val sent: String? get() = if (whole) null else quoted(text)
}

/** One of the passages a message quotes, and what it says about that one. */
data class QuotedPassage(val messageId: String, val text: String, val comment: String? = null) {
    internal val sent: String? get() = quoted(text)
}

private const val QUOTE_MAX_LENGTH = 2_000

private fun quoted(text: String): String? =
    text.trim().take(QUOTE_MAX_LENGTH).let { if (it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1) else it }.ifEmpty { null }

/** One message of a chat. */
data class ChatMessage(
    val id: String,
    /** Position in the chat; older messages have lower numbers. */
    val seq: Long,
    val role: MessageRole,
    val parts: List<MessagePart>,
    val createdAt: Instant?,
    /** The bot that wrote it, for bot messages. */
    val botId: String? = null,
    /** The person or bot named as author, when the server names one. */
    val authorName: String? = null,
    /** The id of the person or bot named as author, when the server names one. */
    val authorId: String? = null,
    val runId: String? = null,
    val delivery: Delivery = Delivery.SENT,
    /** For a message being sent: the id the app gave it, so the server's copy can replace it. */
    val clientNonce: String? = null,
    /** For a message that could not be sent: why. */
    val sendError: Nadi2Error? = null,
    /** For a message that could not be sent: the server was not reached. It goes out by itself once it is. */
    val unreached: Boolean = false,
    /** For a message being sent: its place in the chat, once the server has it and its own copy is still to come. */
    val acceptedSeq: Long? = null,
    /** The file that did not upload, when that is what [sendError] is about. */
    val failedFile: String? = null,
    /** The message, or the passage of it, this message answers. */
    val reply: ReplyQuote? = null,
    /** The passages it quotes, each with its comment; [parts] do not repeat those. */
    val quotes: List<QuotedPassage> = emptyList(),
    /** The message this one answers or reacts to, as the server links them. */
    val replyToMessageId: String? = null,
    /** The call it was said in. A bot's answer in a call can have only the [runId] of what it answers. */
    val callId: String? = null,
    /** What the transcript's rules read from the raw blocks, which [parts] leave out. */
    val blocks: BlockFacts = BlockFacts(),
) {
    /** On its way: the server has not said that it has it. */
    val beingSent: Boolean get() = delivery == Delivery.SENDING && acceptedSeq == null

    /** The message's text parts joined, for matching and previews. */
    val plainText: String get() = parts.filterIsInstance<MessagePart.Text>().joinToString("\n") { it.text }

    /** It quotes one or more passages, so even one emoji is a message and not a reaction. */
    val hasReplyQuotes: Boolean get() = quotes.isNotEmpty()

    val isEmpty: Boolean get() = parts.isEmpty() && quotes.isEmpty()

    /** What copying it takes: each passage as a Markdown quote with its comment, then the rest. */
    val copyText: String
        get() = (quotes.map { q -> listOfNotNull(q.text.asMarkdownQuote(), q.comment).joinToString("\n\n") } + parts.copyText()).filter { it.isNotBlank() }.joinToString("\n\n")

    companion object {
        /** Builds a message from the App API's message fields; [blocks] are the raw blocks. */
        fun from(
            id: String,
            seq: Long,
            role: String,
            blocks: List<JsonElement>,
            createdAt: String?,
            botId: String? = null,
            authorName: String? = null,
            runId: String? = null,
            replyToMessageId: String? = null,
            /** The one passage an older message answers. */
            replyQuote: String? = null,
            quotes: List<QuotedPassage> = emptyList(),
            authorId: String? = null,
            /** What the server says the answered message is, from [previewLine]. */
            preview: String? = null,
            /** The picture of the answered message, when it has no words. */
            previewPicture: MessagePart.Image? = null,
            callId: String? = null,
        ): ChatMessage = ChatMessage(
            id = id,
            seq = seq,
            role = MessageRole.of(role),
            parts = partsOf(blocks).withoutComments(quotes),
            createdAt = createdAt?.let { runCatching { Instant.parse(it) }.getOrNull() },
            botId = botId,
            authorName = authorName,
            authorId = authorId,
            runId = runId,
            reply = replyOf(replyToMessageId.orEmpty(), replyQuote, quotes, preview, previewPicture),
            quotes = quotes,
            replyToMessageId = replyToMessageId?.takeIf { it.isNotEmpty() },
            callId = callId?.takeIf { it.isNotEmpty() },
            blocks = BlockFacts.of(blocks),
        )

        /**
         * What the message answers, when it does not quote passages. A passage the server did not
         * find in its message is left out of its copy; what is answered still shows then, as the
         * [preview] of that message.
         */
        private fun replyOf(messageId: String, quote: String?, quotes: List<QuotedPassage>, preview: String?, picture: MessagePart.Image?): ReplyQuote? = when {
            quotes.isNotEmpty() -> null
            !quote.isNullOrBlank() -> ReplyQuote(messageId, quote)
            messageId.isNotEmpty() && picture != null -> ReplyQuote(messageId, "", whole = true, picture)
            messageId.isNotEmpty() && !preview.isNullOrBlank() -> ReplyQuote(messageId, preview, whole = true)
            else -> null
        }

        /** The line for an answered message from the server's preview of it: its [text], or the name of its [file]. A message sent from an open [page] shows none. */
        internal fun previewLine(text: String?, file: String?, page: Boolean): String? = if (page) null else text?.ifBlank { null } ?: file?.ifBlank { null }

        /** The picture an answered message is, from the server's preview of it; null when it has words to show, or is no picture. */
        internal fun previewPicture(text: String?, kind: String?, artifactId: String?, name: String?, mimeType: String?, page: Boolean): MessagePart.Image? =
            if (page || !text.isNullOrBlank() || kind != "image" || artifactId.isNullOrEmpty()) null else MessagePart.Image(artifactId, name.orEmpty(), mimeType.orEmpty())

        /** One block as a part, or null for kinds the chat does not show (live progress, internals). */
        /**
         * A message's blocks as parts. The server gives an answer to the first ask that is open, also
         * when this version cannot draw that one, so the asks after it are held until it is answered.
         */
        fun partsOf(blocks: List<JsonElement>): List<MessagePart> {
            var asked = false
            return blocks.mapNotNull { block ->
                val held = asked
                val o = block as? JsonObject
                if ((o?.get("kind") as? JsonPrimitive)?.contentOrNull == "ask" && (o["status"] as? JsonPrimitive)?.contentOrNull != "answered") asked = true
                when (val part = partOf(block)) {
                    is MessagePart.Ask if held && !part.answered -> part.copy(held = true)
                    is MessagePart.Secret if held && !part.answered -> part.copy(held = true)
                    else -> part
                }
            }
        }

        fun partOf(block: JsonElement): MessagePart? {
            val o = block as? JsonObject ?: return null
            fun str(key: String) = (o[key] as? JsonPrimitive)?.contentOrNull
            return when (str("kind")) {
                "text" -> str("text")?.takeIf { it.isNotBlank() }?.let { MessagePart.Text(it) }
                "image" -> MessagePart.Image(str("artifactId").orEmpty(), str("name").orEmpty().ifBlank { "Image" }, str("mimeType").orEmpty(), skipped = o.bool("skipModel"))
                "file" -> MessagePart.File(
                    str("artifactId").orEmpty(),
                    str("name").orEmpty().ifBlank { "File" },
                    str("mimeType").orEmpty(),
                    (o["size"] as? JsonPrimitive)?.longOrNull,
                )
                "page" -> MessagePart.Page(str("pageId").orEmpty(), str("title").orEmpty().ifBlank { "Untitled page" }, (o["version"] as? JsonPrimitive)?.intOrNull ?: 0)
                "card" -> (o["lines"] as? JsonArray)?.mapNotNull { line ->
                    val l = line as? JsonObject ?: return@mapNotNull null
                    val k = l["k"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    k to (l["v"]?.jsonPrimitive?.contentOrNull ?: "")
                }?.takeIf { it.isNotEmpty() }?.let { MessagePart.Card(it) }
                "steps" -> stepsPart(o)
                "ask" -> secretPart(o) ?: botChangePart(o) ?: askPart(o) ?: str("text")?.takeIf { it.isNotBlank() }?.let { MessagePart.Notice(it) }
                "tool_question" -> toolQuestionPart(o)
                    ?: (o["question"] as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { MessagePart.Notice(it) }
                "choice" -> choicePart(o)
                "chart" -> MessagePart.Chart(
                    str("name").orEmpty(),
                    o["spec"] as? JsonObject ?: JsonObject(emptyMap()),
                    o["data"] as? JsonArray ?: JsonArray(emptyList()),
                )
                "products" -> (o["items"] as? JsonArray)?.mapNotNull { productOf(it) }?.takeIf { it.isNotEmpty() }?.let { MessagePart.Products(it) }
                "subagent" -> {
                    val status = str("status")
                    val result = str("result")
                    val stopped = status == "failed" && result == STOPPED_HELPER_RESULT
                    MessagePart.Helper(
                        str("name").orEmpty(),
                        str("task").orEmpty(),
                        when {
                            status == "running" -> HelperStatus.RUNNING
                            stopped -> HelperStatus.STOPPED
                            status == "failed" -> HelperStatus.FAILED
                            else -> HelperStatus.COMPLETED
                        },
                        if (stopped) "" else result?.takeIf { it.isNotBlank() } ?: str("progress").orEmpty(),
                        agentId = str("agentId").orEmpty(),
                        steps = toolSteps(o["activity"]),
                        filesMessageId = str("filesMessageId")?.takeIf { it.isNotBlank() },
                    )
                }
                "cloud_agent" -> MessagePart.CloudAgent(
                    str("title").orEmpty(), str("status").orEmpty(), str("url")?.takeIf { it.isNotBlank() },
                    str("branch")?.takeIf { it.isNotBlank() }, str("prUrl")?.takeIf { it.isNotBlank() },
                )
                "routine_event" -> MessagePart.RoutineEvent(str("change").orEmpty(), str("name").orEmpty(), o.bool("needsApproval"), o.bool("webhook"))
                "feedback_receipt" -> MessagePart.FeedbackReceipt(str("reportKind") == "bug", str("description").orEmpty(), str("reportId").orEmpty())
                "child_bot" -> str("botId")?.let { MessagePart.ChildBot(it, str("name").orEmpty(), str("status").orEmpty()) }
                "import_setup" -> if (str("undone") == "true") null else (o["items"] as? JsonArray)?.mapNotNull { item ->
                    (item as? JsonObject)?.let(::setupItemOf)
                }?.takeIf { it.isNotEmpty() }?.let { MessagePart.ImportSetup(it) }
                "skill_install", "skill_draft", "mcp_approval", "computer" -> chatCardPart(o)
                "voice_call" -> MessagePart.VoiceCall(str("callId")?.takeIf { it.isNotEmpty() }, str("title").orEmpty().trim(), (o["durationSeconds"] as? JsonPrimitive)?.intOrNull?.takeIf { it >= 0 }, str("farewell").orEmpty().trim())
                // Without its document there is nothing to open, and it stays a line.
                "app" -> appCard(o) ?: MessagePart.WebOnly("app")
                in WEB_ONLY_KINDS -> MessagePart.WebOnly(str("kind")!!)
                "meta" -> str("text")?.takeIf { it.isNotBlank() }?.let { text ->
                    when {
                        text == CREDIT_PAUSED_NOTICE -> MessagePart.CreditNotice(low = false, text)
                        CREDIT_LOW_NOTICE.matches(text) -> MessagePart.CreditNotice(low = true, text)
                        else -> MessagePart.Notice(text)
                    }
                }
                "app_connect", "curated_app_connect" -> str("name")?.takeIf { it.isNotBlank() }?.let { name ->
                    MessagePart.AppConnect(name, str("description")?.takeIf { it.isNotBlank() }, str("appId"), connected = str("status") == "connected")
                }
                "point_source" -> pointedAtPart(o)
                "channel_message" -> str("text")?.takeIf { it.isNotBlank() }?.let { MessagePart.ChannelMessage(chatAppName(str("provider").orEmpty(), str("transport")), str("fromLabel").orEmpty(), it) }
                "handoff" -> str("text")?.takeIf { it.isNotBlank() }?.let { MessagePart.Notice(it) }
                // A peer receipt is a line of its own (see PeerExchange): what one bot said to another is not a bubble of the chat.
                "bot_message_sent", "bot_message_received" -> null
                else -> null
            }
        }

        /** Reads the blocks of an event payload, which hold the same shapes as messages. */
        fun blocksOf(payload: JsonObject): List<JsonElement> = (payload["blocks"] as? JsonArray)?.toList().orEmpty()
    }
}

/** [this] with a `>` before each line. */
fun String.asMarkdownQuote(): String = trim().lineSequence().joinToString("\n") { "> $it".trimEnd() }

/** The server stores the comments ahead of a message's own words, for older apps and search; here each shows under its passage. */
private fun List<MessagePart>.withoutComments(quotes: List<QuotedPassage>): List<MessagePart> {
    val first = firstOrNull() as? MessagePart.Text ?: return this
    val comments = quotes.mapNotNull { it.comment }.joinToString("\n\n").ifEmpty { return this }
    return when {
        first.text == comments -> drop(1)
        first.text.startsWith("$comments\n\n") -> listOf(MessagePart.Text(first.text.removePrefix("$comments\n\n"))) + drop(1)
        else -> this
    }
}

/** What copying a reply takes: everything its bubble says, with the Markdown as the bot wrote it. Empty when it has no bubble. */
fun List<MessagePart>.copyText(): String = mapNotNull { part ->
    when (part) {
        is MessagePart.Text -> part.text
        is MessagePart.Notice -> part.text
        is MessagePart.ChannelMessage -> "${part.from} (${part.app}): ${part.text}"
        is MessagePart.PointedAt -> "${part.app}: ${part.details.firstOrNull() ?: part.label}"
        is MessagePart.Card -> part.lines.joinToString("\n") { (name, value) -> "$name: $value" }
        else -> null
    }
}.filter { it.isNotBlank() }.joinToString("\n\n")

/**
 * What the transcript's rules need from a message's raw blocks: their kinds in order, and the few
 * fields of them that decide whether the message shows, folds or counts as a reaction.
 */
data class BlockFacts(
    /** Each block's `kind`, in order, including kinds the chat does not draw. */
    val kinds: List<String> = emptyList(),
    /** For a message of exactly one text block, its text as stored. */
    val soleText: String? = null,
    /** The `intent` of each `bot_message_received` block, null where it has none. */
    val receivedIntents: List<String?> = emptyList(),
    /** A peer receipt the sender saved as unread. */
    val markUnread: Boolean = false,
    /** A received peer receipt that says files came with it. */
    val sharedFiles: Boolean = false,
    /** A text block another bot's run wrote for the person, shown in line. */
    val peerInlineText: Boolean = false,
    /** A steps block another bot's run wrote for the person, shown in line. */
    val peerInlineSteps: Boolean = false,
    /** The messages that answered this message's answered questions. */
    val answerMessageIds: List<String> = emptyList(),
    /** Each `bot_message_sent` and `bot_message_received` block, in order. */
    val peerReceipts: List<PeerReceipt> = emptyList(),
    /** Each block a peer's reply shows the person (see `isPeerReplyBlock`): its text, null where it is not a text block. */
    val peerReplyTexts: List<String?> = emptyList(),
) {
    /** The receipt the message's line is about. */
    val peerReceipt: PeerReceipt? get() = peerReceipts.firstOrNull()

    fun has(kind: String): Boolean = kind in kinds

    companion object {
        fun of(blocks: List<JsonElement>): BlockFacts {
            val objects = blocks.map { it as? JsonObject }
            fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
            fun JsonObject.isTrue(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull == "true"
            val kinds = objects.map { it?.str("kind").orEmpty() }
            return BlockFacts(
                kinds = kinds,
                soleText = objects.singleOrNull()?.takeIf { it.str("kind") == "text" }?.str("text"),
                receivedIntents = objects.filter { it?.str("kind") == "bot_message_received" }.map { it?.str("intent") },
                markUnread = objects.any { it != null && it.str("kind") in PEER_RECEIPT_KINDS && it.isTrue("markUnread") },
                sharedFiles = objects.any { it?.str("kind") == "bot_message_received" && it.isTrue("hasSharedFiles") },
                peerInlineText = objects.any { it?.str("kind") == "text" && it.isTrue("peerInline") },
                peerInlineSteps = objects.any { it?.str("kind") == "steps" && it.isTrue("peerInline") },
                peerReceipts = objects.filterNotNull().filter { it.str("kind") in PEER_RECEIPT_KINDS }.map { o ->
                    val sent = o.str("kind") == "bot_message_sent"
                    PeerReceipt(
                        o.str(if (sent) "toBotId" else "fromBotId").orEmpty(),
                        o.str(if (sent) "toBotName" else "fromBotName").orEmpty(),
                        sent,
                        o.str("text").orEmpty(),
                    )
                },
                peerReplyTexts = objects.filter { it?.str("kind") in PEER_REPLY_BLOCK_KINDS }.map { o -> if (o?.str("kind") == "text") o.str("text").orEmpty() else null },
                answerMessageIds = objects.mapNotNull { o ->
                    o?.takeIf { it.str("kind") == "ask" && it.str("status") == "answered" }?.str("answerMessageId")?.takeIf { it.isNotEmpty() }
                },
            )
        }
    }
}

internal val PEER_RECEIPT_KINDS = setOf("bot_message_sent", "bot_message_received")

/** The blocks of another bot's reply that its conversation shows: words, files, pictures, charts, products, pages. */
internal val PEER_REPLY_BLOCK_KINDS = setOf("text", "file", "image", "chart", "products", "page")

/** What this bot [sent] another one, or got from it: the other bot, and the message's [text]. */
data class PeerReceipt(val botId: String, val botName: String, val sent: Boolean, val text: String = "")
