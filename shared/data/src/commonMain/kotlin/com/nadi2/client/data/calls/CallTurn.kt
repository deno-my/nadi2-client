package com.nadi2.client.data.calls

import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.LiveRun
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.ThreadState
import com.nadi2.client.data.thread.waitsForPerson

/** What the person means with something they said in a call. */
sealed interface CallTurn {
    /** A new message. */
    data object Send : CallTurn

    /** The answer to the question on [messageId], in their own words. */
    data class Answer(val runId: String, val messageId: String) : CallTurn

    /** More for a bot that is still at work. */
    data object Addition : CallTurn

    /** The bot waits for a permission. A yes that was misheard must not give one, so it is given on the screen. */
    data object ApproveOnScreen : CallTurn

    /** The bot waits for a password, a code or the like, which is never spoken. */
    data object EnterCode : CallTurn
}

/**
 * What a sentence said now means. [own] are the replies the call asked for. A question is answered by
 * voice when it is of one of those, or of the only reply there is: any other can be somebody else's.
 */
fun ThreadState.callTurn(own: Set<String> = emptySet()): CallTurn {
    if (asksForCode) return CallTurn.EnterCode
    for (run in runs) {
        if (!run.waiting || run.isOfAnother(this) || run.runId !in own && runs.size > 1) continue
        val message = messages.lastOrNull { it.runId == run.runId && it.openAsk != null } ?: continue
        val ask = message.openAsk ?: continue
        return if (ask.onScreenOnly) CallTurn.ApproveOnScreen else CallTurn.Answer(run.runId, message.id)
    }
    return if (working) CallTurn.Addition else CallTurn.Send
}

/**
 * A bot waits for something secret. While it does, a call must not listen: what is said would go to
 * the voice service and into the chat. It does not matter whose reply waits.
 */
val ThreadState.asksForCode: Boolean
    get() = runs.any { run -> run.waiting && messages.any { m -> m.runId == run.runId && m.parts.any { it is MessagePart.Secret && it.waitsForPerson } } }

/**
 * The message whose card the call's [note] speaks of, to answer it in the call itself. Null when the note
 * is of something else, or when the chat does not have the card.
 */
fun ThreadState.callCard(note: CallNote?): ChatMessage? {
    val waiting = runs.filter { it.waiting && !it.isOfAnother(this) }.map { it.runId }
    return messages.lastOrNull { message ->
        message.runId in waiting && when (note) {
            CallNote.EnterCode -> message.parts.any { it is MessagePart.Secret && it.waitsForPerson }
            CallNote.ApproveOnScreen -> message.openAsk?.onScreenOnly == true
            else -> false
        }
    }
}

/** A yes that was misheard must not allow this, so only a press does. */
private val MessagePart.Ask.onScreenOnly: Boolean get() = approval || draft != null || computer != null

private val ChatMessage.openAsk: MessagePart.Ask? get() = parts.firstNotNullOfOrNull { part -> (part as? MessagePart.Ask)?.takeIf { it.waitsForPerson } }

private fun LiveRun.isOfAnother(state: ThreadState): Boolean = userId != null && state.userId != null && userId != state.userId
