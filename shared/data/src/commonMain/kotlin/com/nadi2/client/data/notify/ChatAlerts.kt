package com.nadi2.client.data.notify

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * News from a chat, from the server's `alert` signal: a bot replied ([Kind.REPLY]), its run
 * failed, it needs help, or it asks to take over a computer. The server sends it only for chats
 * whose notifications are on and that are not snoozed. [title] is the chat's name and [body] a
 * short preview, both written by the server.
 */
data class ChatAlert(
    val kind: Kind,
    val title: String,
    val body: String,
    val botId: String,
    /** Set when the news is in a group chat. */
    val groupId: String? = null,
    /** The space the chat is in, which may be of another organization than the one in use. */
    val spaceId: String? = null,
    val threadId: String? = null,
    /** The news is from a conversation outside the app, such as a team's chat, and not from the bot's own chat. */
    val elsewhere: Boolean = false,
) {
    /** [sent] is the server's word for it. */
    enum class Kind(val sent: String) { REPLY("completion"), FAILURE("failure"), HELP("help"), TAKEOVER("takeover") }

    /** The person has to do something, so a sound may go with it. A reply never makes one. */
    val needsAttention: Boolean get() = kind != Kind.REPLY

    /** The same for every notification of one kind in one chat, so that a repeat takes the place of the one before. */
    val tag: String get() = "${threadId ?: groupId ?: botId}:${kind.name.lowercase()}"

    companion object {
        /** Reads the server's alert kind; null for one this app does not know. */
        fun kindOf(value: String): Kind? = Kind.entries.firstOrNull { it.sent == value }
    }
}

/** Shows one system notification. Each platform shell brings its own; [None] shows nothing. */
fun interface SystemNotifier {
    fun show(alert: ChatAlert, sound: Boolean)

    /** Asks the system for permission to notify, where it needs asking. Called once someone is signed in. */
    fun requestPermission() {}

    /** Puts how many chats are unread on the app's icon; nothing for 0. Platforms without one leave it. */
    fun badge(unread: Int) {}

    /** Takes away what was posted, as the person signs out. */
    fun clear() {}

    companion object {
        val None: SystemNotifier = SystemNotifier { _, _ -> }
    }
}

/** What is still posted while the person is in the app. Never news of the chat they are looking at. */
enum class NewsInFront {
    /** Nothing: the chat list shows it. */
    NONE,

    /** What needs the person: a question, a failure, a computer to take over. */
    NEEDS_ATTENTION,

    /** News of every other chat. */
    OTHER_CHATS,
}

/**
 * Turns chat alerts into system notifications: all of them while the app is in the background,
 * where no window of the app has focus on a computer or the app is not the active one on a phone,
 * and those [inFront] names while the person is in the app.
 */
class AppNotifications(
    /** True while the app is in front. The platform shell keeps it current. */
    val appActive: StateFlow<Boolean>,
    private val notifier: SystemNotifier,
    private val inFront: NewsInFront = NewsInFront.NONE,
    /** The server's own way to this device, which brings news while the app is closed; null where there is none. */
    val push: PushDevice? = null,
) {
    private var isOpen: (ChatAlert) -> Boolean = { false }

    /** Whether [alert] is to be posted, as things are now. */
    fun shows(alert: ChatAlert): Boolean = when {
        !appActive.value -> true
        isOpen(alert) -> false
        else -> inFront == NewsInFront.OTHER_CHATS || inFront == NewsInFront.NEEDS_ATTENTION && alert.needsAttention
    }

    /**
     * Posts each of [alerts] that is to be seen, until cancelled. [sounds] is whether those that need
     * attention may be heard, and [isOpen] whether the person has the alert's chat in front of them.
     */
    suspend fun deliver(alerts: Flow<ChatAlert>, isOpen: (ChatAlert) -> Boolean = { false }, sounds: () -> Boolean = { true }) {
        this.isOpen = isOpen
        notifier.requestPermission()
        try {
            // Once the server sends them here itself, posting them again would show each twice.
            alerts.collect { if (push?.delivers != true && shows(it)) notifier.show(it, sound = it.needsAttention && sounds()) }
        } finally {
            this.isOpen = { false }
        }
    }

    /**
     * Keeps the app icon's badge at each of [unread], and takes it off when cancelled, as signing out does.
     * A push may have changed the badge while the app was away, so back in the app it is written
     * again once [reload] has read the chats anew.
     */
    suspend fun showUnread(unread: Flow<Int>, reload: suspend () -> Unit = {}) {
        try {
            coroutineScope {
                val returns = MutableStateFlow(0)
                if (push != null) launch {
                    appActive.drop(1).collect { active ->
                        if (!active) return@collect
                        reload()
                        returns.value++
                    }
                }
                combine(unread, returns) { count, turn -> count to turn }.distinctUntilChanged().collect { (count, _) -> notifier.badge(count) }
            }
        } finally {
            notifier.badge(0)
        }
    }

    /** Nobody is signed in any more: nothing of theirs stays on the screen, and the server's news no longer reaches the device. */
    fun signedOut() {
        push?.stop()
        notifier.clear()
    }

    companion object {
        /** Never posts, and the app always counts as in front: for previews and tests. */
        val None = AppNotifications(MutableStateFlow(true), SystemNotifier.None)
    }
}
