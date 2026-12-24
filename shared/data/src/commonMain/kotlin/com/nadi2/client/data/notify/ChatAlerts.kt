package com.nadi2.client.data.notify

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged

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
) {
    enum class Kind { REPLY, FAILURE, HELP, TAKEOVER }

    /** The person has to do something, so a sound may go with it. A reply never makes one. */
    val needsAttention: Boolean get() = kind != Kind.REPLY

    companion object {
        /** Reads the server's alert kind (`completion`, `failure`, `help`, `takeover`); null for one this app does not know. */
        fun kindOf(value: String): Kind? = when (value) {
            "completion" -> Kind.REPLY
            "failure" -> Kind.FAILURE
            "help" -> Kind.HELP
            "takeover" -> Kind.TAKEOVER
            else -> null
        }
    }
}

/** Shows one system notification. Each platform shell brings its own; [None] shows nothing. */
fun interface SystemNotifier {
    fun show(alert: ChatAlert, sound: Boolean)

    /** Asks the system for permission to notify, where it needs asking. Called once someone is signed in. */
    fun requestPermission() {}

    /** Puts how many chats are unread on the app's icon; nothing for 0. Platforms without one leave it. */
    fun badge(unread: Int) {}

    companion object {
        val None: SystemNotifier = SystemNotifier { _, _ -> }
    }
}

/**
 * Turns chat alerts into system notifications while the app is in the background: no window
 * of the app has focus on a computer, or the app is not the active one on a phone. While the
 * person is in the app, the chat list already shows the news, so nothing is posted.
 */
class AppNotifications(
    /** True while the app is in front. The platform shell keeps it current. */
    val appActive: StateFlow<Boolean>,
    private val notifier: SystemNotifier,
) {
    /** Posts each of [alerts] that arrives while the app is in the background, until cancelled. [sounds] is whether those that need attention may be heard. */
    suspend fun deliver(alerts: Flow<ChatAlert>, sounds: () -> Boolean = { true }) {
        notifier.requestPermission()
        alerts.collect { if (!appActive.value) notifier.show(it, sound = it.needsAttention && sounds()) }
    }

    /** Keeps the app icon's badge at each of [unread], and takes it off when cancelled, as signing out does. */
    suspend fun showUnread(unread: Flow<Int>) {
        try {
            unread.distinctUntilChanged().collect(notifier::badge)
        } finally {
            notifier.badge(0)
        }
    }

    companion object {
        /** Never posts: for previews, tests and platforms without notifications. */
        val None = AppNotifications(MutableStateFlow(true), SystemNotifier.None)
    }
}
