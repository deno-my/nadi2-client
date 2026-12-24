package com.nadi2.client.ui.notify

import com.nadi2.client.data.notify.ChatAlert
import com.nadi2.client.data.notify.PushNews
import com.nadi2.client.data.notify.SystemNotifier
import com.nadi2.client.ui.files.MacSharePicker
import com.nadi2.client.ui.onMac
import com.nadi2.client.ui.pages.MacWebView
import com.sun.jna.Callback
import com.sun.jna.CallbackReference
import com.sun.jna.Function
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Notification Center on a Mac (`UNUserNotificationCenter`), called through the Objective-C
 * runtime with JNA. Each notification keeps the chat it is about, so clicking an older one opens
 * the right chat, and a repeat takes the place of the one before. macOS offers it only to an app in a
 * bundle; where it refuses this one altogether, [fallback] shows the news.
 */
class MacNotifications private constructor(
    private val fallback: SystemNotifier,
    /** The picture to show beside the news as PNG; null for none. */
    private val picture: suspend (ChatAlert) -> ByteArray?,
) : SystemNotifier {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var refused = false

    override fun requestPermission() = onMain {
        send(center(), "requestAuthorizationWithOptions:completionHandler:", Pointer(BADGE or SOUND or ALERT), Block { granted, error ->
            // Only an error means this app cannot ask. A person who said no has a plain no.
            if (granted == 0L && error != null) refused = true
        }.pointer)
    }

    override fun show(alert: ChatAlert, sound: Boolean) {
        if (refused) return fallback.show(alert, sound)
        scope.launch {
            val file = withTimeoutOrNull(PICTURE_MS) { runCatching { picture(alert) }.getOrNull() }
                ?.let { png -> runCatching { File.createTempFile("bot", ".png").apply { writeBytes(png) } }.getOrNull() }
            onMain {
                val content = send(send(cls("UNMutableNotificationContent"), "alloc"), "init")
                send(content, "setTitle:", string(alert.title))
                send(content, "setBody:", string(alert.body))
                send(content, "setThreadIdentifier:", string(alert.groupId ?: alert.botId))
                val fields = send(cls("NSMutableDictionary"), "dictionary")
                for ((key, value) in PushNews.fields(alert)) send(fields, "setObject:forKey:", string(value), string(key))
                send(content, "setUserInfo:", fields)
                if (sound) send(content, "setSound:", send(cls("UNNotificationSound"), "defaultSound"))
                // macOS moves the file into its own store.
                file?.let { send(cls("UNNotificationAttachment"), "attachmentWithIdentifier:URL:options:error:", string(""), send(cls("NSURL"), "fileURLWithPath:", string(it.path)), null, null) }
                    ?.let { send(content, "setAttachments:", send(cls("NSArray"), "arrayWithObject:", it)) }
                send(center(), "addNotificationRequest:withCompletionHandler:", send(cls("UNNotificationRequest"), "requestWithIdentifier:content:trigger:", string(alert.tag), content, null), null)
                send(content, "release")
            }
        }
    }

    override fun badge(unread: Int) = fallback.badge(unread)

    override fun clear() {
        onMain { send(center(), "removeAllDeliveredNotifications") }
        fallback.clear()
    }

    companion object {
        /**
         * Notification Center for this app, which calls [onOpen] with the news that was clicked; null
         * outside an app bundle and on other systems. Call it as the app starts, so that a click
         * which started the app is heard.
         */
        fun ofThisApp(fallback: SystemNotifier, picture: suspend (ChatAlert) -> ByteArray? = { null }, onOpen: (PushNews) -> Unit): MacNotifications? {
            // A packaged app names its own launcher. Without a bundle macOS ends the process when asked for its notifications.
            if (!onMac || System.getProperty("jpackage.app-path") == null) return null
            return runCatching {
                NativeLibrary.getInstance("UserNotifications")
                if (text(send(send(cls("NSBundle"), "mainBundle"), "bundleIdentifier")) == null) return null
                clicked = onOpen
                onMain { send(center(), "setDelegate:", delegate) }
                MacNotifications(fallback, picture)
            }.getOrNull()
        }

        /** `UNAuthorizationOptions`. */
        private const val BADGE = 1L
        private const val SOUND = 2L
        private const val ALERT = 4L

        /** `UNNotificationPresentationOptions`: the sound, the list and the banner. */
        private const val PRESENT = 2L or 8L or 16L

        private const val PICTURE_MS = 2_000L

        private val o: MacWebView.WebObjC by lazy { Native.load("objc", MacWebView.WebObjC::class.java) }

        @Volatile
        private var clicked: (PushNews) -> Unit = {}

        private fun center() = send(cls("UNUserNotificationCenter"), "currentNotificationCenter")

        private val delegate: Pointer? by lazy {
            val type = o.objc_allocateClassPair(cls("NSObject"), "NadiNotifications", 0) ?: return@lazy null
            o.class_addMethod(type, sel("userNotificationCenter:didReceiveNotificationResponse:withCompletionHandler:"), answered, "v@:@@@?")
            o.class_addMethod(type, sel("userNotificationCenter:willPresentNotification:withCompletionHandler:"), presented, "v@:@@@?")
            o.objc_registerClassPair(type)
            send(send(type, "alloc"), "init")
        }

        private val answered = object : Told {
            override fun invoke(self: Pointer?, selector: Pointer?, center: Pointer?, subject: Pointer?, done: Pointer?) {
                runCatching {
                    if (text(send(subject, "actionIdentifier")) == "com.apple.UNNotificationDefaultActionIdentifier") {
                        val content = send(send(send(subject, "notification"), "request"), "content")
                        val info = send(content, "userInfo")
                        val fields = FIELDS.associateWith { text(send(info, "objectForKey:", string(it))) }
                        PushNews.of(fields, text(send(content, "title")).orEmpty(), text(send(content, "body")).orEmpty())?.let(clicked)
                    }
                }
                done?.let { Function.getFunction(it.getPointer(16)).invokeVoid(arrayOf(it)) }
            }
        }

        /** What the app posts it has chosen to show, also while its window is in front. */
        private val presented = object : Told {
            override fun invoke(self: Pointer?, selector: Pointer?, center: Pointer?, subject: Pointer?, done: Pointer?) {
                done?.let { Function.getFunction(it.getPointer(16)).invokeVoid(arrayOf(it, PRESENT)) }
            }
        }

        private val FIELDS = listOf("kind", "botId", "groupId", "spaceId", "threadId")

        private fun onMain(work: () -> Unit) {
            MacSharePicker.runOnMain(work)
        }

        private fun sel(name: String): Pointer = o.sel_registerName(name)

        private fun cls(name: String): Pointer? = o.objc_getClass(name)

        private fun send(receiver: Pointer?, selector: String): Pointer? = o.objc_msgSend(receiver, sel(selector))

        private fun send(receiver: Pointer?, selector: String, argument: Pointer?): Pointer? = o.objc_msgSend(receiver, sel(selector), argument)

        private fun send(receiver: Pointer?, selector: String, a: Pointer?, b: Pointer?): Pointer? = o.objc_msgSend(receiver, sel(selector), a, b)

        private fun send(receiver: Pointer?, selector: String, a: Pointer?, b: Pointer?, c: Pointer?): Pointer? = o.objc_msgSend(receiver, sel(selector), a, b, c)

        private fun send(receiver: Pointer?, selector: String, a: Pointer?, b: Pointer?, c: Pointer?, d: Pointer?): Pointer? = o.objc_msgSend(receiver, sel(selector), a, b, c, d)

        private fun text(string: Pointer?): String? = string?.let { send(it, "UTF8String") }?.getString(0, "UTF-8")

        private fun string(value: String): Pointer? {
            val bytes = value.encodeToByteArray()
            return send(cls("NSString"), "stringWithUTF8String:", Memory(bytes.size + 1L).apply { write(0, bytes, 0, bytes.size); setByte(bytes.size.toLong(), 0) })
        }
    }

    private interface Told : Callback {
        fun invoke(self: Pointer?, selector: Pointer?, center: Pointer?, subject: Pointer?, done: Pointer?)
    }

    /** A block that is called once with an answer and an error. It is a global one, which is never copied, so this holds its memory until then. */
    private class Block(private val work: (Long, Pointer?) -> Unit) {
        private val function = object : Answered {
            override fun invoke(block: Pointer?, answer: Byte, error: Pointer?) {
                try {
                    work(answer.toLong(), error)
                } finally {
                    waiting -= this@Block
                }
            }
        }
        private val description = Memory(16).apply {
            setLong(0, 0)
            setLong(8, BYTES)
        }
        val pointer = Memory(BYTES).apply {
            setPointer(0, NativeLibrary.getInstance("System").getGlobalVariableAddress("_NSConcreteGlobalBlock"))
            // `BLOCK_IS_GLOBAL`
            setInt(8, 1 shl 28)
            setInt(12, 0)
            setPointer(16, CallbackReference.getFunctionPointer(function))
            setPointer(24, description)
        }

        init {
            waiting += this
        }

        private interface Answered : Callback {
            fun invoke(block: Pointer?, answer: Byte, error: Pointer?)
        }

        private companion object {
            const val BYTES = 32L
            val waiting: MutableSet<Block> = java.util.Collections.synchronizedSet(HashSet())
        }
    }
}
