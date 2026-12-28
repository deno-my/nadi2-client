package com.nadi2.client.ui

import com.nadi2.client.data.notify.AppNotifications
import com.nadi2.client.data.notify.ChatAlert
import com.nadi2.client.data.notify.NewsInFront
import com.nadi2.client.data.notify.PushDevice
import com.nadi2.client.data.notify.PushNews
import com.nadi2.client.data.notify.SystemNotifier
import com.nadi2.client.ui.phone.IosPhone
import kotlinx.coroutines.flow.MutableStateFlow
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationWillResignActiveNotification
import platform.UIKit.registerForRemoteNotifications
import platform.UIKit.unregisterForRemoteNotifications
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionBadge
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationDefaultActionIdentifier
import platform.UserNotifications.UNNotificationPresentationOptionBanner
import platform.UserNotifications.UNNotificationPresentationOptionList
import platform.UserNotifications.UNNotificationPresentationOptionNone
import platform.UserNotifications.UNNotificationPresentationOptions
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationResponse
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.NSObject

/** What the app delegate in the app's `Nadi2App.swift` tells the shared app of notifications. */
object IosPush {
    /** Where a tap goes, kept here because iOS delivers one before the app has drawn anything. */
    internal val commands = AppCommands()

    internal val device = PushDevice("apns") {
        NSOperationQueue.mainQueue.addOperationWithBlock { UIApplication.sharedApplication.unregisterForRemoteNotifications() }
    }

    /** Call before the app has finished launching, or iOS drops the tap that started it. */
    fun start() = IosNotifier.answer(commands)

    /** iOS gave this device its push [token], written as hex. A simulator without an Apple account gets none. */
    fun received(token: String) = device.received(token)
}

/**
 * Notifications of chat news. The server sends them through Apple's push service, which reaches
 * the app while it is closed too. Until the server has this device's token, or where Apple gives
 * none, the app posts the news it hears itself, which it does only while it still runs.
 */
internal object IosNotifier : SystemNotifier {
    private val center get() = UNUserNotificationCenter.currentNotificationCenter()

    /** Asks iOS for permission and then for the push token. Asked again later, iOS answers without showing anything. */
    override fun requestPermission() {
        center.requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound or UNAuthorizationOptionBadge) { granted, _ ->
            if (granted) NSOperationQueue.mainQueue.addOperationWithBlock { UIApplication.sharedApplication.registerForRemoteNotifications() }
        }
    }

    override fun show(alert: ChatAlert, sound: Boolean) {
        val content = UNMutableNotificationContent().apply {
            setTitle(alert.title)
            setBody(alert.body)
            if (sound) setSound(UNNotificationSound.defaultSound)
            setThreadIdentifier(alert.groupId ?: alert.botId)
            setUserInfo(PushNews.fields(alert).mapKeys { it.key })
        }
        center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier(alert.tag, content, null), null)
    }

    override fun badge(unread: Int) = center.setBadgeCount(unread.toLong(), null)

    /** Called as nobody is signed in any more, so the widgets and live cards go with the notifications. */
    override fun clear() {
        center.removeAllDeliveredNotifications()
        IosPhone.clear()
    }

    /** Takes the taps, and asks [shows] about news that arrives while the person is in the app. iOS keeps the delegate weakly, so this object holds it. */
    fun answer(commands: AppCommands) {
        if (delegate == null) delegate = NotificationDelegate(commands).also { center.delegate = it }
    }

    /** Whether news is to be seen while the app is in front. */
    var shows: (ChatAlert) -> Boolean = { false }

    private var delegate: NotificationDelegate? = null
}

private class NotificationDelegate(private val commands: AppCommands) : NSObject(), UNUserNotificationCenterDelegateProtocol {
    override fun userNotificationCenter(center: UNUserNotificationCenter, didReceiveNotificationResponse: UNNotificationResponse, withCompletionHandler: () -> Unit) {
        val news = didReceiveNotificationResponse.takeIf { it.actionIdentifier == UNNotificationDefaultActionIdentifier }?.notification?.news()
        news?.let { commands.send(it.toCommand()) }
        withCompletionHandler()
    }

    override fun userNotificationCenter(center: UNUserNotificationCenter, willPresentNotification: UNNotification, withCompletionHandler: (UNNotificationPresentationOptions) -> Unit) {
        val seen = willPresentNotification.news()?.let { IosNotifier.shows(it.alert) } == true
        withCompletionHandler(if (seen) UNNotificationPresentationOptionBanner or UNNotificationPresentationOptionList else UNNotificationPresentationOptionNone)
    }

    private fun UNNotification.news() = PushNews.of(request.content.userInfo, request.content.title, request.content.body)
}

/** True while the app is the active one, from UIKit's become-active and resign-active notifications. */
internal fun iosAppNotifications(): AppNotifications {
    IosPush.start()
    val active = MutableStateFlow(true)
    val notifications = NSNotificationCenter.defaultCenter
    notifications.addObserverForName(UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue) { _ -> active.value = true }
    notifications.addObserverForName(UIApplicationWillResignActiveNotification, null, NSOperationQueue.mainQueue) { _ -> active.value = false }
    return AppNotifications(active, IosNotifier, NewsInFront.NEEDS_ATTENTION, IosPush.device).also { IosNotifier.shows = it::shows }
}
