package com.nadi2.client.data.point

import com.nadi2.client.api.app.ThreadsSendRequest
import com.nadi2.client.core.AppMessages
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.Delivery
import com.nadi2.client.data.thread.ThreadStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** How far a question about the screen is. */
sealed interface PointSending {
    data object Writing : PointSending

    data object Sending : PointSending

    /** It waits for an answer the person gives in the app, such as whether a service may have the text. */
    data object Asking : PointSending

    data object Sent : PointSending

    /**
     * The server [mayHaveIt]: then only the same message can go again, or the chat could get it twice. With
     * [ofPicture] it did not get a picture, and so nothing at all.
     */
    data class Failed(val error: Nadi2Error, val mayHaveIt: Boolean, val ofPicture: Boolean = false) : PointSending
}

/** The computer a question is asked on, by the server's name for it; [id] is null when bots cannot use it. */
data class PointComputer(val id: String?)

/**
 * One question to the chat of [store], sent the way the chat itself sends. However often [send] is called, the chat
 * gets it once. [asks] says whether the app waits for the person before it sends, and [computer] where they are.
 * For the thread of [store].
 */
class PointMessage internal constructor(private val store: ThreadStore, asks: Flow<Boolean>, private val computer: () -> PointComputer?, private val onSend: (nonce: String?) -> Unit) {
    private val nonce = MutableStateFlow<String?>(null)

    val state: Flow<PointSending> = combine(nonce, store.state, asks) { _, _, asking ->
        sending().let { if (it == PointSending.Sending && asking) PointSending.Asking else it }
    }.distinctUntilChanged()

    /** Sends it, or sends it again after it failed. */
    fun send(text: String, picks: List<PointPick>) {
        val refused = when (val now = sending()) {
            PointSending.Writing -> null
            is PointSending.Failed -> {
                val id = message()?.id ?: return
                if (now.mayHaveIt) return store.resend(id)
                id
            }
            else -> return
        }
        nonce.value = store.ask(text, picks.map { it.source }, computer()).also(onSend)
        // Only now, as the new one may have its pictures.
        refused?.let(store::discard)
    }

    /** Has what failed not sent any more, so it can be asked anew. False for one that is on its way or that the server may have. */
    fun takeBack(): Boolean {
        val now = sending()
        if (now == PointSending.Writing) return true
        if (now !is PointSending.Failed || now.mayHaveIt && !now.ofPicture) return false
        val id = message()?.id ?: return false
        nonce.value = null
        store.discard(id)
        return true
    }

    /** The person is done with it. One on its way still goes out; one that failed does not. */
    fun giveUp() {
        message()?.let { store.discard(it.id) }
    }

    private fun message(): ChatMessage? = nonce.value?.let { sent -> store.state.value.messages.firstOrNull { it.clientNonce == sent } }

    private fun sending(): PointSending {
        if (nonce.value == null) return PointSending.Writing
        // The server's copy took its place.
        val message = message() ?: return PointSending.Sent
        val ofPicture = message.failedFile != null
        return when {
            message.delivery == Delivery.SENT || message.acceptedSeq != null -> PointSending.Sent
            message.delivery == Delivery.SENDING -> PointSending.Sending
            message.unreached -> PointSending.Failed(Nadi2Error.Network(AppMessages.NOT_REACHED), mayHaveIt = true, ofPicture)
            else -> (message.sendError ?: Nadi2Error.Unexpected("")).let { PointSending.Failed(it, mayHaveIt = !it.refused, ofPicture) }
        }
    }
}

/** The server said no, so it has nothing of it. After a time-out nobody knows. */
internal val Nadi2Error.refused: Boolean get() = this is Nadi2Error.Unauthorized || this is Nadi2Error.Http && status in 400..499 && status != 408

/** What the chat's card of it shows, in the order the server's copy has it. */
internal val PointSource.details: List<String> get() = listOfNotNull(text, context, windowTitle, pageTitle, pageUrl)

/** [picture] is the file of its picture on the server. */
internal fun PointSource.toRequest(picture: String?) = ThreadsSendRequest.PointSourcesItem(app = app, role = role.name.lowercase(), label = label, text = text, context = context, windowTitle = windowTitle, pageTitle = pageTitle, pageUrl = pageUrl, imageArtifactId = picture)
