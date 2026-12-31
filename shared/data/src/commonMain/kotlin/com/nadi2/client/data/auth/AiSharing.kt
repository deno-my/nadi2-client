package com.nadi2.client.data.auth

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import io.ktor.http.URLDecodeException
import io.ktor.http.decodeURLPart
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/** An outside service that gets what the person writes or says. */
@Serializable
data class AiRecipient(
    val key: String,
    val name: String,
    /** [MODEL], [MEMORY] or [VOICE]. */
    val use: String,
    val detail: String = "",
    val privacyUrl: String? = null,
    val allowed: Boolean = false,
    /** The bots do without it when it is not allowed: a helper's or a backup model. */
    val optional: Boolean = false,
    /** "Not now" was the answer for an [optional] one. */
    val declined: Boolean = false,
) {
    companion object {
        const val MODEL = "model"
        const val MEMORY = "memory"
        const val VOICE = "voice"
    }
}

/** The services of one space. [scope] and [version] name exactly this list. */
@Serializable
data class AiSharing(val scope: String, val version: String, val recipients: List<AiRecipient> = emptyList(), val privacyUrl: String? = null)

/** The App API's account of who gets the person's content. */
class AiSharingApi(private val transport: AppApiTransport) {
    /** All of them, or with [uses] only what a request for them reaches, of the chat or routine [target] names. A page in [target] goes alone, without [uses]. */
    suspend fun read(uses: List<String>? = null, target: Map<String, String> = emptyMap()): Nadi2Result<AiSharing> =
        send("", buildMap { uses?.let { put("uses", JsonArray(it.map(::JsonPrimitive))) } } + target.mapValues { JsonPrimitive(it.value) }, AiSharing.serializer())

    /** Answers the list as it is now; 409 when it is no longer the one the person was asked about. */
    suspend fun allow(sharing: AiSharing, key: String, routineId: String? = null, pageId: String? = null): Nadi2Result<AiSharing> =
        send("/allow", review(sharing, key) + listOfNotNull(routineId?.let { "routineId" to JsonPrimitive(it) }, pageId?.let { "pageId" to JsonPrimitive(it) }), AiSharing.serializer())

    suspend fun decline(sharing: AiSharing, key: String, target: Map<String, String>): Nadi2Result<Unit> =
        send("/decline", review(sharing, key) + target.mapValues { JsonPrimitive(it.value) }, JsonObject.serializer()).map { }

    /** Withdraws the permission of [key], or every one. */
    suspend fun revoke(key: String?): Nadi2Result<AiSharing> = send("/revoke", mapOf("key" to (key?.let(::JsonPrimitive) ?: JsonNull)), AiSharing.serializer())

    private fun review(sharing: AiSharing, key: String) =
        mapOf("scope" to JsonPrimitive(sharing.scope), "version" to JsonPrimitive(sharing.version), "keys" to JsonArray(listOf(JsonPrimitive(key))))

    private suspend fun <T> send(path: String, body: Map<String, kotlinx.serialization.json.JsonElement>, answer: kotlinx.serialization.KSerializer<T>): Nadi2Result<T> =
        transport.send("POST", "/ai-consent$path", emptyList(), JsonObject(body), JsonObject.serializer(), answer)
}

/**
 * Asks the person before a request sends what they wrote or said to an outside service for the first
 * time. [check] runs before every request, so nothing is sent without it; [question] is what to show.
 */
class AiConsent(private val now: () -> Instant = Clock.System::now) {
    /** [forPage] is a question about one page and its comment, not about chats. */
    class Question(val recipient: AiRecipient, internal val key: String, val forPage: Boolean = false) {
        internal val answered = CompletableDeferred<Boolean>()
        internal var waiting = 0

        fun answer(allow: Boolean) {
            answered.complete(allow)
        }
    }

    private val mutableQuestions = MutableStateFlow(emptyList<Question>())

    /** The open questions; the first is the one to show. */
    val questions: StateFlow<List<Question>> = mutableQuestions.asStateFlow()

    /** How many screens show [questions]. With none, a request nobody allowed yet is refused. */
    private var screens = 0

    /** What was allowed lately, so speech in many parts asks the server once. */
    private var lately = emptyMap<String, Instant>()

    fun shown(shown: Boolean) {
        screens += if (shown) 1 else -1
        if (screens == 0) mutableQuestions.value.forEach { it.answer(false) }
    }

    /** A permission was withdrawn: the next request asks the server again. */
    fun forget() {
        lately = emptyMap()
    }

    /** Asks about [recipient], for the page [pageId] when there is one, and waits for the answer. Two requests that need the same one ask once. */
    suspend fun ask(recipient: AiRecipient, scope: String = "", pageId: String? = null): Boolean {
        if (screens == 0) return false
        val key = if (pageId == null) "$scope ${recipient.key}" else "$scope page $pageId ${recipient.key}"
        val question = mutableQuestions.value.firstOrNull { it.key == key } ?: Question(recipient, key, forPage = pageId != null).also { new -> mutableQuestions.update { it + new } }
        question.waiting++
        try {
            return question.answered.await()
        } finally {
            if (--question.waiting == 0 || question.answered.isCompleted) mutableQuestions.update { it - question }
        }
    }

    /** What keeps the request from being sent, or null when it may go. [transport] reaches the space it is for. */
    suspend fun check(transport: AppApiTransport, space: String?, method: String, path: String, body: JsonObject): Nadi2Error? {
        val need = needOf(method, path, body) ?: return null
        val seen = "$space ${need.uses}".takeIf { need.uses == listOf(AiRecipient.VOICE) }
        if (seen != null && lately[seen]?.let { now() - it < LATELY } == true) return null
        val api = AiSharingApi(transport)
        val sharing = when (val read = api.read(need.named, need.target)) {
            // A server that does not ask yet.
            is Nadi2Result.Failure -> return read.error.takeUnless { (it as? Nadi2Error.Http)?.status == 404 }
            is Nadi2Result.Success -> read.value
        }
        for (recipient in sharing.recipients) {
            if (recipient.allowed || recipient.use !in need.uses || recipient.optional && recipient.declined) continue
            val saved = when {
                ask(recipient, sharing.scope, need.pageId) -> api.allow(sharing, recipient.key, need.target["routineId"], need.pageId)
                // The server takes no page here.
                recipient.optional -> api.decline(sharing, recipient.key, need.target - PAGE)
                else -> return Nadi2Error.Http(403, NEEDED, CODE)
            }
            if (saved is Nadi2Result.Failure) return saved.error
        }
        if (seen != null) lately = lately + (seen to now())
        return null
    }

    internal class Need(val uses: List<String>, val target: Map<String, String> = emptyMap()) {
        val pageId: String? get() = target[PAGE]

        /** The uses to read consent for. A page's is read by its id alone, as it may go to a service of the page's owner. */
        val named: List<String>? get() = uses.takeIf { pageId == null }
    }

    companion object {
        /** The code of the error for a request the person did not allow. */
        const val CODE = "AI_CONSENT_REQUIRED"
        const val NEEDED = "Review AI data sharing in Account settings before continuing."
        private const val PAGE = "pageId"
        private val LATELY = 30.seconds
        private val CHAT = setOf("/thread/send", "/thread/react", "/thread/answer", "/calls/follow-up", "/approvals/rules/save-and-allow")

        /** A ticket opens the line of a call, over which the person's voice goes. */
        private val SPEECH = setOf("/voice/speak", "/voice/transcribe", "/calls/ticket")
        private val NEW_ROUTINE = Regex("/bots/([^/]+)/routines")
        private val ROUTINE = Regex("/routines/([^/]+)(/run)?")
        private val PAGE_ASK = Regex("/pages/[^/]+/ask")
        private val PAGE_ROUTINE = Regex("/pages/[^/]+/routine-action/run")
        private val PAGE_REVISION = Regex("/page-reviews/([^/]+)/comments/[^/]+/ask-revision")

        /** What a request sends to outside services; null for one that sends nothing. */
        internal fun needOf(method: String, path: String, body: JsonObject): Need? {
            if (method != "POST") return null
            val runs = listOf(AiRecipient.MODEL, AiRecipient.MEMORY)
            if (path in SPEECH) return Need(listOf(AiRecipient.VOICE))
            if (path in CHAT) {
                fun of(name: String) = (body[name] as? JsonPrimitive)?.contentOrNull?.let { mapOf(name to it) }
                return Need(runs, of("groupId") ?: of("botId") ?: emptyMap())
            }
            NEW_ROUTINE.matchEntire(path)?.let { return Need(runs, mapOf("botId" to it.groupValues[1])) }
            ROUTINE.matchEntire(path)?.let {
                // Turning one off sends nothing.
                if ((body["active"] as? JsonPrimitive)?.booleanOrNull == false) return null
                return Need(runs, mapOf("routineId" to it.groupValues[1]))
            }
            // The server knows the chat of a page, and names what a question in it reaches.
            if (PAGE_ASK.matches(path)) return Need(runs)
            if (PAGE_ROUTINE.matches(path)) return Need(runs, (body["routineId"] as? JsonPrimitive)?.contentOrNull?.let { mapOf("routineId" to it) } ?: emptyMap())
            PAGE_REVISION.matchEntire(path)?.let { return Need(listOf(AiRecipient.MODEL), mapOf(PAGE to decoded(it.groupValues[1]))) }
            return null
        }

        private fun decoded(part: String): String = try {
            part.decodeURLPart()
        } catch (_: URLDecodeException) {
            part
        }
    }
}
