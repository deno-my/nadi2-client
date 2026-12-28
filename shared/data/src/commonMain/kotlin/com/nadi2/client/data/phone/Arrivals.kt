package com.nadi2.client.data.phone

import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.data.thread.AttachmentFile
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/**
 * Words and files from outside the app for one chat's message box: what another app shared, or
 * what Siri heard and could not send. They wait there; only the person sends them.
 */
class Arrival(
    val botId: String,
    val spaceId: String?,
    val text: String = "",
    val files: List<AttachmentFile> = emptyList(),
    /** Whether the chat opens for it. What does not waits until the app is in front, so that nothing is lost with the app in the background. */
    val opens: Boolean = true,
    /** The [UnsentWords] or the share these are, which stay until the message box has them. */
    val key: String? = null,
)

/** The [Arrival]s the home has not put in their chats yet. They wait for it while the app starts. */
class Arrivals {
    private val mutableWaiting = MutableStateFlow<List<Arrival>>(emptyList())

    /** In the order they came. */
    val waiting: StateFlow<List<Arrival>> = mutableWaiting.asStateFlow()

    fun add(arrival: Arrival) = mutableWaiting.update { it + arrival }

    /** Takes [arrival] out, for one caller only: false when someone else has it. */
    fun take(arrival: Arrival): Boolean {
        while (true) {
            val now = mutableWaiting.value
            if (arrival !in now) return false
            if (mutableWaiting.compareAndSet(now, now - arrival)) return true
        }
    }

    private val sought = mutableSetOf<Arrival>()

    /** True the first time: its chat is looked for in another organization once, and not over and over. */
    fun seekElsewhere(arrival: Arrival): Boolean = sought.add(arrival)

    /** Nobody is signed in: what one person shared never opens for the next. */
    fun clear() {
        val dropped = mutableWaiting.value
        mutableWaiting.value = emptyList()
        sought.clear()
        for (arrival in dropped) arrival.files.forEach { it.discard() }
    }
}

/** Words that could not be sent, kept on this device until their chat's message box has them. */
class UnsentWords(private val preferences: LocalPreferences) {
    /** One message; [chat] is `spaceId/botId`. */
    @Serializable
    data class Words(val chat: String, val text: String, val key: String)

    fun all(): List<Words> = preferences.string(KEY)?.takeIf { it.isNotEmpty() }
        ?.let { saved -> runCatching { Nadi2Json.decodeFromString(ListSerializer(Words.serializer()), saved) }.getOrNull() }.orEmpty()

    @OptIn(ExperimentalUuidApi::class)
    fun add(chat: String, text: String): Words = Words(chat, text, Uuid.random().toString()).also { save(all() + it) }

    /** The words with [key] are in their chat's message box. */
    fun remove(key: String) = save(all().filter { it.key != key })

    /** Nobody is signed in. */
    fun clear() = preferences.setString(KEY, "")

    private fun save(words: List<Words>) = preferences.setString(KEY, Nadi2Json.encodeToString(ListSerializer(Words.serializer()), words))

    private companion object {
        const val KEY = "siri.unsent"
    }
}

/** What the share sheet leaves in the shared folder: the chat chosen, the words, and the files beside it. */
@Serializable
data class SharedItem(
    val botId: String,
    val spaceId: String,
    val text: String = "",
    val files: List<File> = emptyList(),
    /** When it was shared, in milliseconds since 1970. */
    val at: Long = 0,
) {
    @Serializable
    data class File(val name: String, val path: String)
}
