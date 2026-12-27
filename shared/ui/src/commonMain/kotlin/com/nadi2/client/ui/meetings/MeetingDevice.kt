package com.nadi2.client.ui.meetings

import com.nadi2.client.data.meetings.MeetingChat
import com.nadi2.client.data.meetings.MeetingMicrophone
import com.nadi2.client.data.offline.OfflineDisk

/** What a device brings to record meetings. */
class MeetingDevice(
    val microphone: MeetingMicrophone,
    /** Where recordings are kept, apart from what is only there to be read offline. */
    val disk: OfflineDisk,
    /** Keeps the device from going to sleep until what it answers is called. */
    val stayAwake: () -> (() -> Unit) = { {} },
    /** Lets the app finish the words of a recording that ended while it is not on screen, until what it answers is called. */
    val finish: () -> (() -> Unit) = { {} },
    /** The card on the lock screen; null where there is none. */
    val card: MeetingCard? = null,
)

/** The card a phone shows outside the app while it records: how long, and Stop. */
interface MeetingCard {
    /** Whether the person lets this app show it. */
    val allowed: Boolean

    /** The recording for [chat] that began [millis] ago. */
    fun show(chat: MeetingChat, millis: Long)

    fun hide()
}

/** This device's own; null where meetings are not recorded. */
expect fun meetingDevice(): MeetingDevice?
