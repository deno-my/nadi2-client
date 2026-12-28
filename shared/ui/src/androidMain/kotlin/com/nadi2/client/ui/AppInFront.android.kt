package com.nadi2.client.ui

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.nadi2.client.data.notify.AppNotifications
import com.nadi2.client.data.notify.SystemNotifier
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Whether the person sees the app: from the activity's start to its stop, which also comes when the
 * screen goes off. A pause is not leaving, as a permission question or a share sheet over the app causes one.
 */
class AppInFront {
    private val active = MutableStateFlow(false)

    /** Android has no notifications of chat news yet, only whether the app is in front. */
    val notifications = AppNotifications(active, SystemNotifier.None)

    /** For the activity's lifecycle, which lets go of it when the activity ends. [recreated] is true while Android makes the activity anew, as when the phone is turned. */
    fun observer(recreated: () -> Boolean) = object : LifecycleEventObserver {
        override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
            if (event == Lifecycle.Event.ON_START) active.value = true
            if (event == Lifecycle.Event.ON_STOP && !recreated()) active.value = false
        }
    }
}
