package com.nadi2.client.data.watch

import kotlin.io.encoding.Base64
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json

/*
 * What the Apple Watch asks the iPhone, and what it answers, as JSON. The Watch's side is
 * `apps/ios/Shared/WatchExchange.swift`; both read the samples in `src/jvmTest/resources/watch`.
 *
 * A Watch can keep an older app for weeks after the iPhone has a new one. So a field is never
 * renamed or made required, and a word is never added to an answer that an older Watch reads: Swift
 * drops a whole answer over one word it does not know. [WatchRequest.version] tells them apart.
 */

/** The version of the Watch app that came with the native iPhone app. The one before it names none. */
internal const val WATCH_VERSION = 2

internal val WatchJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

/** Bytes as Swift writes them: Base64 text. */
internal object WatchBytes : KSerializer<ByteArray> {
    override val descriptor = PrimitiveSerialDescriptor("WatchBytes", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: ByteArray) = encoder.encodeString(Base64.encode(value))
    override fun deserialize(decoder: Decoder): ByteArray = Base64.decode(decoder.decodeString())
}

@Serializable
internal enum class WatchChatKind {
    @SerialName("bot")
    BOT,

    @SerialName("group")
    GROUP,
}

/** A chat as requests name it. [spaceId] is where they go. */
@Serializable
internal data class WatchChat(val kind: WatchChatKind, val id: String, val name: String, val spaceId: String? = null)

/** What goes on in a chat, the word that matters most first. */
@Serializable
internal enum class WatchDoing {
    @SerialName("needsYou")
    NEEDS_YOU,

    @SerialName("working")
    WORKING,

    @SerialName("quiet")
    QUIET,
}

/** A chat as the list shows it. */
@Serializable
internal class WatchChatRow(
    val chat: WatchChat,
    /** Always empty. The Watch app before this one needs it. */
    val preview: String,
    /** ISO 8601. */
    val updatedAt: String,
    /** `#RRGGBB`, for a letter in place of a picture. */
    val color: String? = null,
    @Serializable(WatchBytes::class) val avatar: ByteArray? = null,
    /** The name of its Space, when there are several. */
    val space: String? = null,
    // From here on only the Watch app that names a version reads it.
    val doing: WatchDoing? = null,
    val unread: Boolean? = null,
    /** Names the look [avatar] shows, so the Watch keeps the picture until it changes. */
    val picture: String? = null,
    /** The person's own bubbles in this chat, and the words on them: `#RRGGBB`. */
    val bubble: String? = null,
    val bubbleText: String? = null,
)

/** A bot the watch face can offer. */
@Serializable
internal class WatchBot(
    val id: String,
    val name: String,
    val color: String? = null,
    val space: String? = null,
    val spaceId: String? = null,
    /** Names the look of its picture. */
    val picture: String? = null,
)

/** A Space to choose, sent when there are several. */
@Serializable
internal data class WatchSpace(val id: String, val name: String, val unread: Int = 0, /** The account's first one. */ val personal: Boolean? = null)

@Serializable
internal enum class WatchPromptKind {
    @SerialName("question")
    QUESTION,

    /** From the Watch app before this one. No permission is sent to a Watch any more, and no answer to one is taken. */
    @SerialName("approval")
    APPROVAL,

    /** Only the iPhone can show and answer it. Of a permission its title goes to the Watch, of any other nothing does. */
    @SerialName("phone")
    PHONE,
}

@Serializable
internal data class WatchOption(val id: String, val label: String, val outcome: String? = null)

/** A request that waits for the person. The Watch sends it back with the answer, to prove what it showed. */
@Serializable
internal data class WatchPrompt(
    val kind: WatchPromptKind,
    val title: String,
    val detail: String? = null,
    /** Without a default, or an empty list would be left out, which Swift does not take. */
    val options: List<WatchOption>,
    val approvalEffectId: String? = null,
    /** With [WatchPromptKind.PHONE]: the bot asks for something secret, and [title] is empty. A Watch app that does not know this shows its general words. */
    val secret: Boolean? = null,
)

@Serializable
internal class WatchMessage(
    val id: String,
    val fromUser: Boolean,
    /** The other person who wrote it, in a group. */
    val author: String? = null,
    val text: String,
    val prompt: WatchPrompt? = null,
    /** The bot that wrote it, in a group. */
    val bot: String? = null,
    /** Its place in the chat, by which the Watch knows a message it sent itself. */
    val seq: Long? = null,
)

/** Words of [WatchRequest.action]. Anything else is from a newer Watch and is refused. */
internal object WatchAction {
    const val CHATS = "chats"
    const val THREAD = "thread"

    /** Answers once the chat may have changed, so the Watch hears of it while the iPhone app is asleep. */
    const val WAIT = "wait"
    const val SEND = "send"
    const val ANSWER = "answer"
    const val TRANSCRIBE = "transcribe"
    const val PICTURE = "picture"

    /** What the app before this one opened a call with. There are no calls on the Watch any more. */
    const val CALL_ACCESS = "callAccess"
}

@Serializable
internal class WatchRequest(
    val action: String,
    val scope: String? = null,
    val chat: WatchChat? = null,
    val includeVoiceStatus: Boolean? = null,
    val text: String? = null,
    val nonce: String? = null,
    val messageId: String? = null,
    val prompt: WatchPrompt? = null,
    /** A recording comes in parts that each fit one message; [nonce] names the recording. */
    @Serializable(WatchBytes::class) val audio: ByteArray? = null,
    val part: Int? = null,
    val parts: Int? = null,
    /** For `picture`: whose, of which look, and for what ([WatchPictureUse]). */
    val bot: String? = null,
    val pictureKey: String? = null,
    val pictureUse: String? = null,
    val version: Int? = null,
    /** The Space whose chats to list; null for the one the iPhone showed last. */
    val space: String? = null,
    /** The looks the Watch has pictures of. */
    val known: List<String>? = null,
)

/** What a picture is for. */
internal enum class WatchPictureUse(val word: String) {
    FACE("face"),
    ROW("row"),

    /** The bot at work: [WATCH_FRAMES] pictures from left to right, to be shown forth and back. */
    MOVING("moving"),
}

internal const val WATCH_FRAMES = 12

@Serializable
internal enum class WatchFailure {
    @SerialName("unlockPhone")
    UNLOCK_PHONE,

    @SerialName("signIn")
    SIGN_IN,

    @SerialName("consent")
    CONSENT,

    @SerialName("unavailable")
    UNAVAILABLE,

    /** The list the Watch goes by is out of date. */
    @SerialName("reload")
    RELOAD,

    @SerialName("rejected")
    REJECTED,

    @SerialName("sendRejected")
    SEND_REJECTED,

    @SerialName("sendUnconfirmed")
    SEND_UNCONFIRMED,

    @SerialName("answerUnconfirmed")
    ANSWER_UNCONFIRMED,

    @SerialName("noVoice")
    NO_VOICE,

    @SerialName("voiceFailed")
    VOICE_FAILED,

    @SerialName("voiceAccount")
    VOICE_ACCOUNT,

    /** The account has no plan, not even the free one. Only a Watch that names a version knows the word. */
    @SerialName("choosePlan")
    CHOOSE_PLAN,

    /** The voice service has too much to do. Known like [CHOOSE_PLAN]. */
    @SerialName("voiceBusy")
    VOICE_BUSY,
}

internal class WatchRefusal(val failure: WatchFailure) : Exception(failure.name)

@Serializable
internal class WatchReply(
    /** Names the sign-in every other request is for. */
    val scope: String? = null,
    val chats: List<WatchChatRow>? = null,
    val bots: List<WatchBot>? = null,
    val messages: List<WatchMessage>? = null,
    val botWorking: Boolean? = null,
    val transcribe: Boolean? = null,
    /** Empty for the app before this one: no Space takes calls, so it offers none and forgets its key. */
    val liveSpace: String? = null,
    val text: String? = null,
    val changed: Boolean? = null,
    @Serializable(WatchBytes::class) val picture: ByteArray? = null,
    val error: WatchFailure? = null,
    /** The Space of [chats]. */
    val space: String? = null,
    /** Every Space, when there are several. */
    val spaces: List<WatchSpace>? = null,
    /** The place in the chat of the message just sent. */
    val seq: Long? = null,
)
