package com.nadi2.client.data.chats

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.Serializable

/** Something a search found in one space: a chat, a message, a file, a link or a routine. */
@Serializable
data class SearchHit(
    val kind: String,
    val title: String,
    val snippet: String = "",
    val botId: String? = null,
    val botName: String? = null,
    /** Set for a group chat and what is in one, which has no [botId]. */
    val groupId: String? = null,
    val groupName: String? = null,
    val messageId: String? = null,
    val artifactId: String? = null,
    val routineId: String? = null,
    val url: String? = null,
) {
    /** One per hit. Files sent together share a message, and links in one message differ only by address. */
    val key: String get() = listOf(kind, botId, groupId, messageId, artifactId, routineId, url).joinToString("\u0000") { it.orEmpty() }

    /** One plain line: the chat it is from, unless the title is that chat's name, and the words around the match. */
    val preview: String
        get() {
            val chat = (if (groupId != null) groupName else botName).orEmpty()
            val words = plainSnippet(snippet)
            return if (chat.isEmpty() || chat == title) words else if (words.isEmpty()) chat else "$chat: $words"
        }

    /** Whether [row] is the chat it is, or is in. */
    fun isOf(row: ChatRow): Boolean = row.kind == chatKind && row.id == (groupId ?: botId)

    val chatKind: ChatRow.Kind get() = if (groupId != null) ChatRow.Kind.GROUP else ChatRow.Kind.BOT

    companion object {
        const val CHAT = "conversation"
        const val MESSAGE = "message"
        const val FILE = "file"
        const val LINK = "link"
        const val ROUTINE = "routine"
    }
}

/** What to open for something found: a bot's chat, or a group's with [groupId], at a message or with a routine. */
data class SearchTarget(val spaceId: String, val botId: String, val messageId: String? = null, val routineId: String? = null, val groupId: String? = null) {
    companion object {
        fun of(row: ChatRow, spaceId: String) =
            if (row.kind == ChatRow.Kind.GROUP) SearchTarget(spaceId, "", groupId = row.id) else SearchTarget(spaceId, row.id)

        /** Something found opens its chat where it is; a chat that was found itself opens as it is. */
        fun of(hit: SearchHit, spaceId: String) =
            SearchTarget(spaceId, hit.botId.orEmpty(), hit.messageId.takeIf { hit.kind != SearchHit.CHAT }, hit.routineId, hit.groupId)
    }
}

data class SearchState(
    /** What is looked for; empty while nothing is. */
    val query: String = "",
    val loading: Boolean = false,
    /** What the server found, by space. */
    val hits: Map<String, List<SearchHit>> = emptyMap(),
    /** The spaces of the person's other organizations, which the chat list leaves out. */
    val elsewhere: List<ChatSpace> = emptyList(),
    /** Why some of the spaces could not be searched. */
    val error: Nadi2Error? = null,
)

/**
 * Searches every space of the person, also those of their other organizations. The server searches
 * one space a request, so each is asked on its own and the answers show together.
 */
class ChatSearch(
    private val transportIn: (spaceId: String?) -> AppApiTransport,
    /** Reads the spaces of the other organizations than those given. */
    private val elsewhere: suspend (here: List<ChatSpace>) -> Nadi2Result<List<ChatSpace>>,
    private val scope: CoroutineScope,
    /** Spaces that answer nothing while they are paused, so they are not asked. */
    private val paused: () -> Set<String> = { emptySet() },
) {
    private val mutableState = MutableStateFlow(SearchState())

    val state: StateFlow<SearchState> = mutableState.asStateFlow()

    private var asking: Job? = null

    /** Looks for [text] in [here] and elsewhere, once the person has paused typing. A newer search ends an older one. */
    fun search(text: String, here: List<ChatSpace>) {
        val query = text.trim()
        if (query == state.value.query) return
        ask(query, here)
    }

    fun retry(here: List<ChatSpace>) = ask(state.value.query, here)

    private fun ask(query: String, here: List<ChatSpace>) {
        asking?.cancel()
        // Read again for each new search, and kept while its words change.
        val started = state.value.query.isEmpty() || state.value.error != null
        mutableState.update { SearchState(query, loading = query.isNotEmpty(), elsewhere = if (query.isEmpty()) emptyList() else it.elsewhere) }
        if (query.isEmpty()) return
        asking = scope.launch {
            delay(PAUSE_MS)
            var problem: Nadi2Error? = null
            if (started || state.value.elsewhere.isEmpty()) when (val others = elsewhere(here)) {
                is Nadi2Result.Success -> mutableState.update { it.copy(elsewhere = others.value) }
                is Nadi2Result.Failure -> problem = others.error
            }
            val spaces = (here + state.value.elsewhere).map { it.spaceId }.distinct() - paused()
            val answers = coroutineScope {
                val few = Semaphore(AT_ONCE)
                spaces.map { space -> async { space to few.withPermit { searchIn(space, query) } } }.awaitAll()
            }
            val hits = answers.mapNotNull { (space, answer) -> (answer as? Nadi2Result.Success)?.let { space to it.value } }.toMap()
            val failed = answers.firstNotNullOfOrNull { (it.second as? Nadi2Result.Failure)?.error }
            mutableState.update { it.copy(loading = false, hits = hits, error = problem ?: failed) }
        }
    }

    private suspend fun searchIn(spaceId: String, query: String): Nadi2Result<List<SearchHit>> =
        transportIn(spaceId).get("/search", listOf("q" to query.cut(MAX_QUERY)), Found.serializer()).map { found -> found.hits.filter { !it.groupId.isNullOrEmpty() || !it.botId.isNullOrEmpty() }.distinctBy { it.key } }

    @Serializable
    private class Found(val hits: List<SearchHit> = emptyList())

    private companion object {
        const val PAUSE_MS = 200L
        const val AT_ONCE = 4

        /** The longest query the server takes. */
        const val MAX_QUERY = 200
    }
}

/** The first [length] units, never half of a character that takes two. */
private fun String.cut(length: Int): String = if (this.length <= length) this else take(if (this[length - 1].isHighSurrogate()) length - 1 else length)

/** The spaces of a search, each with the chats and other things found in it. */
data class FoundIn(
    val space: ChatSpace,
    /** What to call the space; null when there is only one. */
    val label: String?,
    val chats: List<ChatRow>,
    val hits: List<SearchHit>,
)

/**
 * What [search] found in [here] and elsewhere, by space. The bots and groups whose name or last message has
 * the words come first, at once; the rest once the server has answered. [organization] is the one
 * of [here], to tell its spaces from those elsewhere.
 */
fun foundIn(here: List<ChatSpace>, search: SearchState, query: String, organization: SpaceOrganization?): List<FoundIn> {
    val needle = query.trim()
    if (needle.isEmpty()) return emptyList()
    val known = here.map { it.spaceId }.toSet()
    val others = search.elsewhere.filter { it.spaceId !in known }
    val all = ChatList(here.map { if (others.isEmpty() || it.organization != null) it else it.copy(organization = organization) } + others)
    val current = search.query == needle
    return all.spaces.map { space ->
        val chats = space.rows.filter { it.name.contains(needle, ignoreCase = true) || it.preview.contains(needle, ignoreCase = true) }
        val hits = if (current) search.hits[space.spaceId].orEmpty().filter { hit -> hit.kind != SearchHit.CHAT || chats.none(hit::isOf) } else emptyList()
        FoundIn(space, if (all.spaces.size > 1) all.origins[space.spaceId] ?: space.title else null, chats, hits)
    }.filter { it.chats.isNotEmpty() || it.hits.isNotEmpty() }
}

private val DATA_IMAGE = Regex("""!\[[^\]]*]\(\s*data:[^)]*$""", RegexOption.IGNORE_CASE)
private val DATA_URI = Regex("""\bdata:[^)\s,]*,[^\s)]*""", RegexOption.IGNORE_CASE)
private val LINK = Regex("""!?\[((?:\\[\\\[\]]|[^\]])*)]\([^)]*\)""")
private val ESCAPED_BRACKET = Regex("""\\([\\\[\]])""")
private val FENCE = Regex("""```[A-Za-z0-9_+-]*""")
private val LINE_START = Regex("""^\s*(?:#{1,6}\s+|>\s?|[-*+]\s+(?:\[[ xX]]\s+)?|\d+[.)]\s+)""", RegexOption.MULTILINE)
private val STRONG = Regex("""(\*\*|~~)(?=\S)(.*?\S)\1""")
private val EMPHASIS = Regex("""(?<![\w*])([*_])(?=\S)([^*_\n]*[^*_\s])\1(?![\w*])""")
private val TABLE_LINE = Regex("""^\s*\|?(?:\s*:?-{3,}:?\s*\|?)+\s*$""", RegexOption.MULTILINE)
private val TABLE_EDGE = Regex("""^\s*\|\s*|\s*\|\s*$""", RegexOption.MULTILINE)
private val SPACES = Regex("""\s+""")

/** [this] with each Markdown link, to a page too, as its words. */
fun String.linksAsLabels(): String = replace(LINK) { it.groupValues[1].replace(ESCAPED_BRACKET, "$1") }

/** [snippet] of a Markdown message as one plain line, without its marks and without embedded data. */
internal fun plainSnippet(snippet: String): String = snippet
    .replace(DATA_IMAGE, " ").replace(DATA_URI, " ").linksAsLabels().replace(FENCE, " ")
    .replace(TABLE_LINE, " ").replace(TABLE_EDGE, " ").replace(LINE_START, "").replace(STRONG, "$2").replace(EMPHASIS, "$2")
    .replace("`", "").replace(" | ", ", ").replace(SPACES, " ").trim()
