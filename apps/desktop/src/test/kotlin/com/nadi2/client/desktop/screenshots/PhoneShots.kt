package com.nadi2.client.desktop.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsActions
import com.nadi2.client.data.phone.DeviceCalendar
import com.nadi2.client.data.phone.EventDraft
import com.nadi2.client.data.phone.LiveCards
import com.nadi2.client.data.phone.PhoneCalendar
import com.nadi2.client.data.phone.PhoneCalendars
import com.nadi2.client.data.phone.PhoneEvent
import com.nadi2.client.data.phone.PhoneReminder
import com.nadi2.client.data.phone.ReminderDue
import com.nadi2.client.data.phone.WorkCard
import com.nadi2.client.data.phone.WorkCards
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.ui.phone.LocalPhoneSystem
import com.nadi2.client.ui.phone.PhoneSystem
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

/** A phone with a calendar and a list of reminders, both empty. */
private object ShownCalendars : PhoneCalendars {
    override suspend fun allowed(reminders: Boolean) = true
    override suspend fun calendars(reminders: Boolean) =
        listOf(if (reminders) PhoneCalendar("icloud", "home", "Home", "iCloud", writable = true) else PhoneCalendar("icloud", "work", "Work", "iCloud", writable = true))
    override suspend fun events(calendar: PhoneCalendar, from: Instant, to: Instant, atMost: Int) = emptyList<PhoneEvent>()
    override suspend fun addEvent(calendar: PhoneCalendar, draft: EventDraft) = "new"
    override suspend fun reminders(list: PhoneCalendar) = emptyList<PhoneReminder>()
    override suspend fun addReminder(list: PhoneCalendar, title: String, notes: String?, due: ReminderDue?) = "new"
    override suspend fun completeReminder(list: PhoneCalendar, id: String) = id
}

private object NoCards : LiveCards {
    override fun start(card: WorkCard) = Unit
    override fun refresh() = Unit
    override fun end() = Unit
    override fun endUnfollowed(request: Int) = Unit
}

/** What the shared app itself shows of an iPhone's own places: a bot's question about Calendar and Reminders, and the choice of Live Activities. */
internal fun phoneShots(shot: (screen: String, asks: String?, malay: Boolean, interact: (ImageComposeScene) -> Unit, system: () -> PhoneSystem) -> Unit) {
    fun system() = PhoneSystem(calendar = DeviceCalendar(ShownCalendars), work = WorkCards(NoCards, InMemoryLocalPreferences(), CoroutineScope(Dispatchers.Default)) { null })
    for ((name, what) in listOf("1-add-event" to "event", "2-read-events" to "events", "2-read-events-day" to "day", "3-add-reminder" to "reminder", "4-read-reminders" to "reminders")) {
        shot("phone-$name", what, false, { it.settle(millis = 900) }, ::system)
    }
    for ((name, what) in listOf("1-add-event" to "event", "2-read-events" to "events", "2-read-events-day" to "day")) {
        shot("phone-$name-malay", what, true, { it.settle(millis = 900) }, ::system)
    }
    shot("phone-5-live-activities", null, false, { it.press("General"); it.toEnd() }, ::system)
    shot("phone-5-live-activities-malay", null, true, { it.press("Umum"); it.toEnd() }, ::system)
}

private fun ImageComposeScene.toEnd() {
    nodes().last { SemanticsActions.ScrollBy in it.config }.config[SemanticsActions.ScrollBy].action?.invoke(0f, 100_000f)
    settle(millis = 900)
}

@Composable
internal fun WithPhone(system: PhoneSystem, content: @Composable () -> Unit) = CompositionLocalProvider(LocalPhoneSystem provides system, content = content)
