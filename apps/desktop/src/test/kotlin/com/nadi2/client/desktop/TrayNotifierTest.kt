package com.nadi2.client.desktop

import com.nadi2.client.data.notify.ChatAlert
import com.nadi2.client.ui.notify.MacNotifications
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals

/** What the app does where the system's own notifications are not there or do not work. */
class TrayNotifierTest {
    private class FakeTray(var works: Boolean = true) : Tray {
        var icons = 0
        val posted = mutableListOf<Pair<String, Boolean>>()
        val badges = mutableListOf<Int>()
        var click = {}

        override fun addIcon(onClick: () -> Unit): ((ChatAlert, Boolean) -> Unit)? {
            if (!works) return null
            icons++
            click = onClick
            return { alert, sound -> posted += alert.body to sound }
        }

        override fun badge(unread: Int) {
            badges += unread
        }
    }

    private fun settle() = SwingUtilities.invokeAndWait {}

    private fun alert(body: String) = ChatAlert(ChatAlert.Kind.HELP, "Guide", body, botId = "guide")

    @Test
    fun aMacGetsNoSecondIconAndKeepsTheCount() {
        val tray = FakeTray()
        val notifier = TrayNotifier(mac = true, tray) {}
        notifier.requestPermission()
        notifier.show(alert("one"), sound = true)
        notifier.badge(3)
        notifier.show(alert("two"), sound = false)
        notifier.badge(0)
        notifier.clear()
        settle()
        assertEquals(0, tray.icons)
        assertEquals(emptyList(), tray.posted)
        assertEquals(listOf(3, 0), tray.badges)
    }

    /** As `main` puts them together. These tests run outside a bundle, where a Mac has no Notification Center for the app. */
    @Test
    fun aMacAppOutsideABundleGetsNoIconEither() {
        val tray = FakeTray()
        val counter = TrayNotifier(mac = true, tray) {}
        val notifier = MacNotifications.ofThisApp(counter, onOpen = {}) ?: counter
        notifier.show(alert("one"), sound = true)
        notifier.badge(2)
        settle()
        assertEquals(0, tray.icons)
        assertEquals(listOf(2), tray.badges)
    }

    @Test
    fun windowsAndLinuxPostFromOneTrayIcon() {
        val tray = FakeTray()
        val opened = mutableListOf<String>()
        val notifier = TrayNotifier(mac = false, tray) { opened += it.body }
        settle()
        assertEquals(0, tray.icons, "before the first news")
        notifier.show(alert("one"), sound = true)
        notifier.show(alert("two"), sound = false)
        notifier.badge(2)
        settle()
        assertEquals(1, tray.icons)
        assertEquals(listOf("one" to true, "two" to false), tray.posted)
        assertEquals(listOf(2), tray.badges)
        tray.click()
        assertEquals(listOf("two"), opened)
    }

    @Test
    fun aTrayThatIsNotThereYetIsTriedAgain() {
        val tray = FakeTray(works = false)
        val notifier = TrayNotifier(mac = false, tray) {}
        notifier.show(alert("one"), sound = false)
        settle()
        tray.works = true
        notifier.show(alert("two"), sound = false)
        settle()
        assertEquals(1, tray.icons)
        assertEquals(listOf("two" to false), tray.posted)
    }
}
