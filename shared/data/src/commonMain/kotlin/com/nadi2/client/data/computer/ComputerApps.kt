package com.nadi2.client.data.computer

import com.nadi2.client.api.AppApiTransport
import kotlin.time.Instant
import kotlinx.serialization.Serializable

/**
 * The computer's own apps for the bots of the person signed in: on a Mac its Calendar, Reminders, Notes,
 * Contacts, Mail and Messages, and where it is. The server keeps what a bot asks for, and only asks this
 * device for a message that came with [deviceKey]. The person allows each request here, besides what the
 * server asks them in the chat.
 */
interface ComputerApps {
    /** Names this computer while the app runs; another start is another one. */
    val deviceKey: String

    /**
     * Whether the bot [botId] gets the apps now: bots may use this computer, and the person did not keep it
     * from this one. When that cannot be read, it gets none.
     *
     * @param accessServed whether the server says which bots may use which computer.
     */
    suspend fun open(botId: String, accessServed: Boolean): Boolean

    /**
     * Answers what waits for the bot [botId] now.
     *
     * @param transport reaches the space the bot is in.
     * @param current whether the bot's chat is still the open one.
     * @param ask shows the person the question and says whether they allow it. Cancelled once there is no time left.
     */
    suspend fun serve(transport: AppApiTransport, botId: String, accessServed: Boolean, current: () -> Boolean, ask: suspend (AppQuestion) -> Boolean)
}

/** A calendar, a list or a folder, and the account it is from. */
data class AccountPlace(val name: String, val accountName: String)

/** When an event is. An all-day one has dates alone, and ends on the day after its last. */
@Serializable
data class EventTiming(val allDay: Boolean, val start: String, val end: String, val timeZone: String)

@Serializable
data class EventRepeat(val frequency: String, val interval: Int, val count: Int? = null)

/** An event a bot wants to add. */
@Serializable
data class EventDraft(val title: String, val timing: EventTiming, val location: String? = null, val notes: String? = null, val recurrence: EventRepeat? = null)

@Serializable
data class ReminderDue(val at: String, val timeZone: String)

/** What the person is asked before a bot reads, changes or sends something in one of the computer's apps. */
sealed interface AppQuestion {
    data object ShareCalendars : AppQuestion

    data class ReadEvents(val calendar: AccountPlace, val from: Instant, val to: Instant) : AppQuestion

    data class AddEvent(val calendar: AccountPlace, val event: EventDraft) : AppQuestion

    data object ShareReminderLists : AppQuestion

    data class ReadReminders(val list: AccountPlace) : AppQuestion

    data class AddReminder(val list: AccountPlace, val title: String, val notes: String?, val due: ReminderDue?) : AppQuestion

    data class CompleteReminder(val list: AccountPlace, val title: String) : AppQuestion

    data class SearchNotes(val query: String) : AppQuestion

    data class ReadNote(val folder: AccountPlace, val title: String) : AppQuestion

    data class AddNote(val folder: AccountPlace, val title: String, val text: String) : AppQuestion

    data class SearchContacts(val query: String) : AppQuestion

    data class SearchMail(val sent: Boolean, val query: String) : AppQuestion

    data class ReadMail(val account: String, val sent: Boolean, val subject: String, val from: String) : AppQuestion

    data class DraftMail(val to: List<String>, val cc: List<String>, val subject: String, val text: String) : AppQuestion

    data object ShareLocation : AppQuestion

    /** Of every chat when [chat] is null. */
    data class ReadMessages(val chat: MessagesChat?, val atMost: Int) : AppQuestion

    data class SendMessage(val chat: MessagesChat, val text: String) : AppQuestion
}

/** A chat of the Mac's Messages, with the numbers and addresses of the people in it. */
data class MessagesChat(val name: String, val people: List<String>)
