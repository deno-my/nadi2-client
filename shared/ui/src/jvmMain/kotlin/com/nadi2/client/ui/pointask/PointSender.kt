package com.nadi2.client.ui.pointask

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.point.PointChat
import com.nadi2.client.data.point.PointMessage
import com.nadi2.client.data.point.PointPick
import com.nadi2.client.data.point.PointSending
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * What is written in one box, and the message it becomes. However often it is sent, the chat gets it once. [onAsking]
 * is told when the app has something to ask the person before it sends.
 */
internal class PointSender(private val scope: CoroutineScope, private val onSent: () -> Unit, private val onAsking: () -> Unit) {
    val writing = PointWriting()
    private var message: PointMessage? = null
    private var following: Job? = null

    /** The words can still go to another chat: nothing is on its way, and this one does not have them. */
    val free: Boolean get() = writing.editable && (message == null || writing.sending is PointSending.Failed)

    /** Sends it to [chat], or sends it again after it failed. A chat that is null is gone. */
    fun send(chat: PointChat?, picks: List<PointPick>) {
        if (writing.sending == PointSending.Sent) return
        val text = writing.text.text.toString().ifBlank { return }
        val sent = message ?: chat?.message()?.also {
            message = it
            following = scope.launch { follow(it) }
        }
        if (sent != null) sent.send(text, picks) else writing.sending = PointSending.Failed(Nadi2Error.Http(404, ""), mayHaveIt = false)
    }

    /** Whether the pictures can change, which has what failed not sent any more. */
    fun takeBack(): Boolean = writing.canTakeBack && message?.takeBack() != false

    private suspend fun follow(sent: PointMessage) {
        sent.state.first {
            writing.sending = it
            if (it == PointSending.Asking) onAsking()
            it == PointSending.Sent
        }
        message = null
        onSent()
    }

    /** The person is done with it: one that failed is not sent any more. The words stay, for another chat. */
    fun giveUp() {
        following?.cancel()
        message?.giveUp()
        message = null
        writing.sending = PointSending.Writing
    }
}
