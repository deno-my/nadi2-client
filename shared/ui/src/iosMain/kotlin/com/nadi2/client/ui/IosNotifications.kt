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
import platform.UserNotifications.UNNotificationResponse
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.NSObject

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

    override fun show(alert: ChatAlert, sound: Boolean) {
        val content = UNMutableNotificationContent().apply {
            setTitle(alert.title)
            setBody(alert.body)
            if (sound) setSound(UNNotificationSound.defaultSound)
            setThreadIdentifier(alert.groupId ?: alert.botId)
            setUserInfo(buildMap<Any?, Any?> {
                put(BOT, alert.botId)
                alert.groupId?.let { put(GROUP, it) }
            })
        }
        center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier(NSUUID().UUIDString, content, null), null)
    }

    override fun badge(unread: Int) = center.setBadgeCount(unread.toLong(), null)

    /** A tap on a notification opens its chat. iOS keeps the delegate weakly, so this object holds it. */
    fun openTapped(commands: AppCommands) {
        taps = NotificationTaps(commands)
        center.delegate = taps
    }

    private var taps: NotificationTaps? = null
}

private const val BOT = "botId"
private const val GROUP = "groupId"

private class NotificationTaps(private val commands: AppCommands) : NSObject(), UNUserNotificationCenterDelegateProtocol {
    override fun userNotificationCenter(center: UNUserNotificationCenter, didReceiveNotificationResponse: UNNotificationResponse, withCompletionHandler: () -> Unit) {
        val info = didReceiveNotificationResponse.notification.request.content.userInfo
        (info[BOT] as? String)?.let { commands.send(AppCommand.OpenChat(it, info[GROUP] as? String)) }
        withCompletionHandler()
    }
}

/** True while the app is the active one, from UIKit's become-active and resign-active notifications. */
internal fun iosAppNotifications(commands: AppCommands): AppNotifications {
    IosNotifier.openTapped(commands)
    val active = MutableStateFlow(true)
    val notifications = NSNotificationCenter.defaultCenter
    notifications.addObserverForName(UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue) { _ -> active.value = true }
    notifications.addObserverForName(UIApplicationWillResignActiveNotification, null, NSOperationQueue.mainQueue) { _ -> active.value = false }
    return AppNotifications(active, IosNotifier)
}
