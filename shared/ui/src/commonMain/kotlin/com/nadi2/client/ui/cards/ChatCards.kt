package com.nadi2.client.ui.cards

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.approvals.ApprovalsApi
import com.nadi2.client.data.apps.ConnectOutcome
import com.nadi2.client.data.thread.ChatApi
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.CuratedSkill
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.SkillPlaybook
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.thread.skillRunPrompt
import com.nadi2.client.ui.apps.AppsViewModel
import com.nadi2.client.ui.photo.decodePhoto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

/** What a card is doing, and why the last try did not work. */
@Stable
class CardWork {
    var busy by mutableStateOf(false)
        internal set

    /** The last try failed; [reason] is the server's sentence, when it gave one. */
    var failed by mutableStateOf(false)
        internal set
    var reason by mutableStateOf<String?>(null)
        internal set

    internal fun fail(why: String?) {
        failed = true
        reason = why?.ifBlank { null }
    }
}

/** The routine a skill's card starts: its [name], and what it is asked to do. */
data class NewRoutine(val name: String, val prompt: String)

/** Where a card leads outside the chat. */
sealed interface CardPlace {
    data object Models : CardPlace
    data object Approvals : CardPlace

    /** The bot's routines, where the address and key of its webhook are. */
    data object Routines : CardPlace
    data class Routine(val routineId: String) : CardPlace

    /** A tool server, in App Connect. */
    data class Server(val serverId: String) : CardPlace
}

/**
 * What a chat's cards about skills, tool servers and the bot's computer do. Their state is kept
 * here by message, so a card scrolled out of view loses nothing and its work goes on.
 */
@Stable
class ChatCards(
    private val api: ChatApi,
    private val store: ThreadStore,
    private val scope: CoroutineScope,
    routes: Set<ServerRoute>,
    /** App Connect, which signs in to a server. */
    private val apps: AppsViewModel? = null,
    /** Opens a new routine of the bot; null where there are no routines. */
    val onAddRoutine: ((botId: String, NewRoutine) -> Unit)? = null,
    /** Opens the bot's chat on the web, where its computer can be controlled. */
    val onOpenWeb: ((botId: String) -> Unit)? = null,
    val onOpenPlace: ((botId: String, CardPlace) -> Unit)? = null,
    /** Writes rules from permissions; null where the server cannot in this chat. */
    approvals: ApprovalsApi? = null,
) {
    /** The routes the server has. A chat can open before they are known; its cards and their state stay as they come. */
    internal var routes: Set<ServerRoute> by mutableStateOf(routes)

    private val cardRules = approvals?.let { CardRules(it, store, scope) }

    /** "Always allow..." on the chat's permissions; null where it is not offered. */
    val rules: CardRules? get() = cardRules?.takeIf { ServerRoute.RULE_FROM_CARD in routes }

    private val works = HashMap<String, CardWork>()
    private val skills = HashMap<String, SkillForm>()

    /** The messages whose change to a bot was undone here. The server keeps no mark of it on them. */
    private val undone = mutableStateMapOf<String, Unit>()

    /** The ready-made skills; null until they are read. */
    var curated: List<CuratedSkill>? by mutableStateOf(null)
        private set
    private var readingCurated = false

    /** Whether the server has what [part]'s card needs. Without it the card says to use the web. */
    fun can(part: MessagePart): Boolean = when (part) {
        is MessagePart.SkillInstall -> ServerRoute.CURATED_SKILLS in routes
        is MessagePart.SkillDraft -> ServerRoute.SKILL_DRAFTS in routes
        is MessagePart.ServerApproval -> ServerRoute.CARD_SIGN_IN in routes && (apps != null || !part.signIn)
        is MessagePart.Computer -> ServerRoute.COMPUTER_ANSWER in routes
        else -> true
    }

    /** Runs the tools of [card], in message [messageId], through the server; null where it does not take them. */
    internal fun toolOf(messageId: String, card: MessagePart.AppCard): (suspend (name: String, arguments: JsonObject) -> Nadi2Result<JsonObject>)? =
        if (ServerRoute.CALL_CARD_TOOL !in routes || card.serverId == null) null
        else { name, arguments -> api.callCardTool(store.target, messageId, card.artifactId, name, arguments) }

    fun work(messageId: String): CardWork = works.getOrPut(messageId) { CardWork() }

    fun readCurated() {
        if (curated != null || readingCurated) return
        readingCurated = true
        scope.launch {
            curated = api.curatedSkills().getOrNull()
            readingCurated = false
        }
    }

    fun install(messageId: String, name: String) = run(messageId) {
        api.addCuratedSkill(name).also { if (it is Nadi2Result.Success) curated = curated?.map { s -> if (s.name == name) s.copy(added = true) else s } }
    }

    internal fun skill(messageId: String, draft: MessagePart.SkillDraft): SkillForm = skills.getOrPut(messageId) { SkillForm(draft) }

    internal fun saveSkill(messageId: String, form: SkillForm) = run(messageId) {
        writeSkill(form) { sent -> api.saveSkillDraft(form.skillId, sent.first).also { if (it is Nadi2Result.Success) form.saved = sent } }
    }

    /** Keeps the changes and runs the skill once, in its bot's chat. */
    internal fun trySkill(messageId: String, form: SkillForm) = run(messageId) { writeSkill(form) { api.trySkillDraft(form.skillId) } }

    private suspend fun writeSkill(form: SkillForm, then: suspend (Pair<String, SkillPlaybook>) -> Nadi2Result<Unit>): Nadi2Result<Unit> {
        val sent = form.fields()
        val written = api.updateSkillDraft(form.skillId, sent.first, sent.second)
        if (written is Nadi2Result.Failure) return written
        form.wrote = true
        // A saved skill stays saved with what was just written.
        if (form.saved != null) form.saved = sent
        return then(sent)
    }

    /** Lets the bot use the server, after the person signed in to it where it needs that. */
    fun approve(message: ChatMessage, botId: String, part: MessagePart.ServerApproval) {
        val work = work(message.id)
        if (work.busy) return
        if (!part.signIn) return run(message.id) { api.approveServer(botId, part.serverId, store.threadId, message.id) }
        // One sign-in at a time, for the whole app.
        if (apps == null || apps.busy.value) return
        work.busy = true
        work.failed = false
        apps.signInToServer(botId, part.serverId, store.threadId, message.id) { outcome ->
            work.busy = false
            when (outcome) {
                is ConnectOutcome.Connected -> run(message.id) { api.approveServer(botId, part.serverId, store.threadId, message.id) }
                // App Connect opens the server, which asks for its client.
                is ConnectOutcome.NeedsClient, ConnectOutcome.Cancelled -> Unit
                is ConnectOutcome.Failed -> work.fail(outcome.message)
                is ConnectOutcome.KeyRefused -> work.fail(outcome.message)
            }
        }
    }

    /** Stops waiting for a sign-in in the computer's browser. */
    fun cancelSignIn(messageId: String) {
        apps?.cancelSignIn()
        work(messageId).busy = false
    }

    fun dismissServer(message: ChatMessage, botId: String, part: MessagePart.ServerApproval) =
        run(message.id) { api.dismissServer(botId, part.serverId, store.threadId, message.id) }

    fun isUndone(messageId: String): Boolean = messageId in undone

    /** Puts back what a chat changed of a bot. */
    fun undo(messageId: String, part: MessagePart.BotChange) = run(messageId) {
        api.undoBotChange(part.botId, part.undo).also { if (it is Nadi2Result.Success) undone[messageId] = Unit }
    }

    /** Tells the bot that waits on its computer to go on: the person did what it asked, or [skipped] it. */
    fun answerComputer(message: ChatMessage, botId: String, skipped: Boolean) {
        val runId = message.runId ?: return
        run(message.id) { api.answerComputer(botId, runId, skipped) }
    }

    /** What the bot's screen shows while it waits. */
    suspend fun screen(message: ChatMessage, botId: String): ImageBitmap? {
        val runId = message.runId ?: return null
        return api.computerScreen(botId, runId).getOrNull()?.let { decodePhoto(it) }
    }

    /** Sends once, then loads the chat, which shows the card as the server has it. */
    private fun run(messageId: String, send: suspend () -> Nadi2Result<Unit>) {
        val work = work(messageId)
        if (work.busy) return
        work.busy = true
        work.failed = false
        scope.launch {
            when (val result = send()) {
                is Nadi2Result.Success -> store.load()
                is Nadi2Result.Failure -> work.fail(result.error.takeIf { it !is Nadi2Error.Network }?.message)
            }
            work.busy = false
        }
    }
}

/** The open chat's [ChatCards]; null in previews and chats that can only be read. */
val LocalChatCards = staticCompositionLocalOf<ChatCards?> { null }

/** What the person has made of a skill they taught. */
@Stable
internal class SkillForm(draft: MessagePart.SkillDraft) {
    val skillId = draft.skillId
    val name = TextFieldState(draft.name)
    val whenToUse = TextFieldState(draft.playbook.whenToUse)
    val inputs = TextFieldState(draft.playbook.inputs.joinToString("\n"))
    val steps = TextFieldState(draft.playbook.steps.joinToString("\n"))
    val howToCheck = TextFieldState(draft.playbook.howToCheck)
    val whatToReturn = TextFieldState(draft.playbook.whatToReturn)
    val approvalBoundaries = TextFieldState(draft.playbook.approvalBoundaries)
    val failureHandling = TextFieldState(draft.playbook.failureHandling)
    var editing by mutableStateOf(false)

    /** What the server last saved. The card says Saved only while the fields still match it. */
    var saved by mutableStateOf(savedOf(draft))

    /** This card has written its fields, so a late copy from the server does not bring back older ones. */
    var wrote = false
    private var loaded = draft

    fun fields(): Pair<String, SkillPlaybook> = name.text.toString() to SkillPlaybook(
        whenToUse.text.toString(), inputs.lines(), steps.lines(), howToCheck.text.toString(),
        whatToReturn.text.toString(), approvalBoundaries.text.toString(), failureHandling.text.toString(),
    )

    /** Takes the server's newer copy, unless the person or this card has changed it. */
    fun sync(draft: MessagePart.SkillDraft) {
        if (draft == loaded) return
        if (wrote) {
            if (saved == null) saved = savedOf(draft)
            loaded = draft
            return
        }
        saved = savedOf(draft)
        val untouched = fields() == (loaded.name to loaded.playbook)
        loaded = draft
        if (!untouched) return
        val p = draft.playbook
        name.setTextAndPlaceCursorAtEnd(draft.name)
        whenToUse.setTextAndPlaceCursorAtEnd(p.whenToUse)
        inputs.setTextAndPlaceCursorAtEnd(p.inputs.joinToString("\n"))
        steps.setTextAndPlaceCursorAtEnd(p.steps.joinToString("\n"))
        howToCheck.setTextAndPlaceCursorAtEnd(p.howToCheck)
        whatToReturn.setTextAndPlaceCursorAtEnd(p.whatToReturn)
        approvalBoundaries.setTextAndPlaceCursorAtEnd(p.approvalBoundaries)
        failureHandling.setTextAndPlaceCursorAtEnd(p.failureHandling)
    }

    /** The routine that runs the skill as it stands here, under [shownName]. */
    fun routine(shownName: String): NewRoutine = NewRoutine(shownName, skillRunPrompt(shownName, fields().second))

    private fun savedOf(draft: MessagePart.SkillDraft) = if (draft.saved) draft.name to draft.playbook else null

    private fun TextFieldState.lines(): List<String> = text.toString().let { if (it.isEmpty()) emptyList() else it.split("\n") }
}
