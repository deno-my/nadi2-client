package com.nadi2.client.ui.apps

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.core.map
import com.nadi2.client.core.said
import com.nadi2.client.data.apps.AppsApi
import com.nadi2.client.data.apps.PluginList
import com.nadi2.client.data.apps.PluginRow
import com.nadi2.client.data.apps.SpacePlugins
import com.nadi2.client.data.apps.pluginList
import com.nadi2.client.data.apps.spacesToAsk
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.spaces.SpaceItem
import com.nadi2.client.data.spaces.SpacesApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What App Connect needs to say in which Spaces a plugin works: the Space it is open in, and the way to ask in others. */
class PluginSpaces(val spaceId: String, val api: SpacesApi, val appsIn: (spaceId: String) -> AppsApi)

/** A Space by its name. */
class SpaceName(val id: String, val name: String, val icon: ImageVector)

/** The person's Spaces, for the pages of App Connect. [organization] is the one the Space that shows is in. */
class NamedSpaces(
    val shown: SpaceName,
    val all: List<SpaceName>,
    val organization: String? = null,
    /** The server lets the person choose where a plugin works. */
    val chooses: Boolean = false,
)

/** The Spaces there are to name; null for a person with one, who never reads of Spaces. */
val LocalNamedSpaces = compositionLocalOf<NamedSpaces?> { null }

data class PluginPlacesState(
    /** The server was asked, whatever it answered. */
    val read: Boolean = false,
    /** The person's own plugins in all their Spaces; null where the server does not say. */
    val items: List<SpaceItem>? = null,
    /** What other Spaces said of the plugins that are only there. */
    val asked: Map<String, SpacePlugins> = emptyMap(),
    /** The one the person is asked about, before it is added to the Space that shows. */
    val adding: PluginRow? = null,
    /** Those whose Spaces are being changed, by their [PluginRow.key]. */
    val changing: Set<String> = emptySet(),
    /** The one that was just added, which the list lights for a moment. */
    val added: PluginRow? = null,
    val problem: PlaceProblem? = null,
)

/** Why a plugin could not be put where the person wanted it. */
sealed interface PlaceProblem {
    /** Another one there has its name. */
    data class NameTaken(val name: String) : PlaceProblem

    /** It was moved out of the Space [from] elsewhere, which the server tells only with its own [message]. */
    data class Moved(val name: String, val from: String, val message: String) : PlaceProblem

    data class Said(val message: String) : PlaceProblem
}

/** In which Spaces the person's plugins work. */
class PluginPlaces internal constructor(
    private val spaces: PluginSpaces?,
    private val work: CoroutineScope,
    /** Reads what the Space has again, once something was put in it or taken out. */
    private val readAgain: () -> Unit,
    /** A plugin stopped working in the Space that shows. */
    private val onLeft: (PluginRow) -> Unit = {},
) {
    private val mutableState = MutableStateFlow(PluginPlacesState(read = spaces == null))
    val state: StateFlow<PluginPlacesState> = mutableState.asStateFlow()
    val spaceId: String? get() = spaces?.spaceId

    /** How many changes were begun, so that an answer from before one is told apart. */
    private var changes = 0

    private val oneByOne = Mutex()

    fun reload() {
        work.launch { load() }
    }

    suspend fun load() {
        if (spaces == null) return
        var items: List<SpaceItem>?
        while (true) {
            val before = changes
            items = spaces.api.items(spaces.spaceId).getOrNull()
            if (before == changes && state.value.changing.isEmpty()) break
            // What was read while the person changed something may be from before that.
            state.first { it.changing.isEmpty() }
        }
        // What was read before stays when it cannot be read again.
        mutableState.update { it.copy(read = true, items = items ?: it.items) }
        items?.let { ask(it) }
    }

    fun ask(row: PluginRow?) = mutableState.update { it.copy(adding = row) }

    fun dismissProblem() = mutableState.update { it.copy(problem = null) }

    /** Adds [row] to the Space that shows. It keeps working where it does. [alone] is whether the server takes it by itself. */
    fun add(row: PluginRow, alone: Boolean = false) {
        ask(null)
        val item = row.item ?: return
        change(row) {
            // One at a time: each sends the whole choice it read, so a second would take the first out again.
            oneByOne.withLock { spaces!!.api.addTo(spaces.spaceId, item, alone) }.map { all ->
                all.firstOrNull { it.same(item) }?.let { keep(item, it.availability) }
                mutableState.update { it.copy(added = row) }
                light(row)
            }
        }
    }

    /**
     * Makes [row] work in [spaceIds], or in every Space with null. The choice shows at once and goes
     * back when the server refuses it. Only a plugin that leaves the Space that shows waits for the
     * answer, as its row goes.
     */
    fun place(row: PluginRow, spaceIds: List<String>?) {
        val item = row.item ?: return
        val before = item.availability
        val here = spaces?.spaceId ?: return
        // For every Space the server still wants one named, which it is then kept in.
        val where = if (spaceIds == null) SpaceItem.Availability(true, before.spaceIds.ifEmpty { listOf(here) }) else SpaceItem.Availability(false, spaceIds)
        if (!where.allSpaces && where.spaceIds.isEmpty()) return
        val stays = where.allSpaces || here in where.spaceIds
        val from = if (item.worksIn(here)) here else before.spaceIds.first()
        change(row, from) {
            if (stays) keep(item, where)
            when (val answer = spaces.api.place(from, item, where)) {
                is Nadi2Result.Success -> {
                    keep(item, answer.value)
                    if (!item.copy(availability = answer.value).worksIn(here)) {
                        onLeft(row)
                        // Its kind and picture are now read from where it still works.
                        state.value.items?.let { ask(it, moved = true) }
                    }
                    Nadi2Result.Success(Unit)
                }
                is Nadi2Result.Failure -> {
                    if (stays) keep(item, before)
                    answer
                }
            }
        }
    }

    private fun keep(item: SpaceItem, where: SpaceItem.Availability) = mutableState.update { state -> state.copy(items = state.items?.map { if (it.same(item)) it.copy(availability = where) else it }) }

    private fun light(row: PluginRow) {
        work.launch {
            delay(LIT_MS)
            mutableState.update { if (it.added == row) it.copy(added = null) else it }
        }
    }

    /** Runs [block] once for [row], however often it is pressed, and says why when it is refused. [from] is the Space it is moved from. */
    private fun change(row: PluginRow, from: String? = null, block: suspend () -> Nadi2Result<Unit>) {
        if (spaces == null || row.key in state.value.changing) return
        changes++
        mutableState.update { it.copy(changing = it.changing + row.key, problem = null) }
        work.launch {
            try {
                when (val result = block()) {
                    is Nadi2Result.Success -> readAgain()
                    is Nadi2Result.Failure -> {
                        // It was moved or removed elsewhere since the list was read, so every other try would fail too.
                        val gone = (result.error as? Nadi2Error.Http)?.status == 404
                        val problem = if (gone && from != null && left(row, from)) PlaceProblem.Moved(row.name, from, result.error.said) else problem(row, result.error)
                        mutableState.update { it.copy(problem = problem) }
                        if (gone) {
                            readAgain()
                            reload()
                        }
                    }
                }
            } finally {
                mutableState.update { it.copy(changing = it.changing - row.key) }
            }
        }
    }

    /** Whether the server still has [row], but no longer in the Space [from]. */
    private suspend fun left(row: PluginRow, from: String): Boolean {
        val now = spaces!!.api.items(spaces.spaceId).getOrNull()?.firstOrNull { it.same(row.item!!) }
        return now != null && !now.worksIn(from)
    }

    private fun problem(row: PluginRow, error: Nadi2Error) =
        if (error is Nadi2Error.Http && (error.status == 409 || error.code == "CONFLICT")) PlaceProblem.NameTaken(row.name) else PlaceProblem.Said(error.said)

    /** Asks each other Space what its plugins are, after the list shows, as only the picture and the kind wait for it. */
    private suspend fun ask(items: List<SpaceItem>, moved: Boolean = false) = coroutineScope {
        items.spacesToAsk(spaces!!.spaceId).map { (space, withSkills) ->
            async {
                val api = spaces.appsIn(space)
                val accounts = (api.accounts() as? Nadi2Result.Success)?.value?.accounts
                if (accounts == null) {
                    // What it said before is without the one that moved, which would then not be listed at all.
                    if (moved) mutableState.update { it.copy(asked = it.asked - space) }
                    return@async
                }
                val skills = if (withSkills) api.skills.library().getOrNull()?.skills else null
                mutableState.update { it.copy(asked = it.asked + (space to SpacePlugins(accounts, skills))) }
            }
        }.awaitAll()
    }

    private companion object {
        /** How long an added plugin stays lit. */
        const val LIT_MS = 2_500L
    }
}

/** The plugins the page lists, or null until all that decides their order has been read. */
@Composable
internal fun pluginListOf(model: AppsViewModel, bots: List<ChatRow>): PluginList? {
    val apps by model.state.collectAsState()
    val skills by model.skills.state.collectAsState()
    val more by model.more.state.collectAsState()
    val channels by model.channels.state.collectAsState()
    val places by model.places.state.collectAsState()
    if (!apps.ready || !places.read || apps.takesServers && skills.library == null && skills.error == null) return null
    return remember(apps, skills.library, more, channels, places, bots) {
        pluginList(model.places.spaceId, bots.map { it.id }.toSet(), apps, skills.library?.skills, more, channels.channels, places.items, places.asked)
    }
}

/** Whether the server said where the plugins work. */
@Composable
internal fun AppsViewModel.knowsPlaces(): Boolean = places.state.collectAsState().value.items != null

/** Asks again where the plugins work once one was added or removed. */
@Composable
internal fun ReadsPlacesAgain(model: AppsViewModel) {
    val apps by model.state.collectAsState()
    val skills by model.skills.state.collectAsState()
    val now = if (!apps.ready || apps.takesServers && skills.library == null) null else (apps.accounts.map { it.id } + skills.library?.skills.orEmpty().map { it.id }).toSet()
    var before by remember(model) { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(model, now) {
        if (now == null) return@LaunchedEffect
        if (before != null && before != now) model.places.reload()
        before = now
    }
}
