package com.nadi2.client.ui.meetings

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
)

/** This device's own; null where meetings are not recorded. */
expect fun meetingDevice(): MeetingDevice?
