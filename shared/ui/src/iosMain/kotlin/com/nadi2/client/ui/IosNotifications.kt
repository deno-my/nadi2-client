package com.nadi2.client.ui

import com.nadi2.client.data.notify.AppNotifications
import com.nadi2.client.data.notify.ChatAlert
import com.nadi2.client.data.notify.SystemNotifier
import kotlinx.coroutines.flow.MutableStateFlow
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSUUID
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationWillResignActiveNotification
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionBadge
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter

/**
 * Local notifications for chat news while the app is in the background. iOS asks once whether
 * to allow them. They reach the person only while the app still runs in the background: once
 * iOS suspends it, the connection that brings the news closes too (push would be needed then).
 */
internal object IosNotifier : SystemNotifier {
    private val center get() = UNUserNotificationCenter.currentNotificationCenter()

    /** Asks iOS for permission. Asked again later, iOS answers without showing anything. */
    override fun requestPermission() {
        center.requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound or UNAuthorizationOptionBadge) { _, _ -> }
    }

    override fun show(alert: ChatAlert) {
        val content = UNMutableNotificationContent().apply {
            setTitle(alert.title)
            setBody(alert.body)
            setSound(UNNotificationSound.defaultSound)
            setThreadIdentifier(alert.groupId ?: alert.botId)
        }
        center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier(NSUUID().UUIDString, content, null), null)
    }
}

/** True while the app is the active one, from UIKit's become-active and resign-active notifications. */
internal fun iosAppNotifications(): AppNotifications {
    val active = MutableStateFlow(true)
    val notifications = NSNotificationCenter.defaultCenter
    notifications.addObserverForName(UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue) { _ -> active.value = true }
    notifications.addObserverForName(UIApplicationWillResignActiveNotification, null, NSOperationQueue.mainQueue) { _ -> active.value = false }
    return AppNotifications(active, IosNotifier)
}
