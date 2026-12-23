package com.nadi2.client.desktop

import com.nadi2.client.core.AppInfo
import com.nadi2.client.data.notify.ChatAlert
import com.nadi2.client.data.notify.SystemNotifier
import java.awt.BasicStroke
import java.awt.Color
import java.awt.RenderingHints
import java.awt.SystemTray
import java.awt.Taskbar
import java.awt.Toolkit
import java.awt.TrayIcon
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import javax.swing.SwingUtilities

/**
 * Shows chat alerts as system notifications through the desktop's tray: the notification area on
 * Windows and Linux, and Notification Center for a Mac app that runs outside a bundle (a packaged
 * one has `MacNotifications`).
 * The tray icon is added with the first notification and stays while the app runs. Clicking the
 * notification calls [onOpen] for the alert it showed last, which brings the app forward.
 */
class TrayNotifier(private val onOpen: (ChatAlert) -> Unit) : SystemNotifier {
    private var icon: TrayIcon? = null

    @Volatile
    private var last: ChatAlert? = null

    override fun show(alert: ChatAlert, sound: Boolean) {
        if (!SystemTray.isSupported()) return
        SwingUtilities.invokeLater {
            val tray = icon ?: runCatching { createIcon().also { SystemTray.getSystemTray().add(it) } }.getOrNull()?.also { icon = it } ?: return@invokeLater
            last = alert
            tray.displayMessage(alert.title, alert.body, TrayIcon.MessageType.NONE)
            // The tray posts it without one. This is the alert sound chosen in the system's settings.
            if (sound) Toolkit.getDefaultToolkit().beep()
        }
    }

    /** The count on the Dock icon, or on the taskbar's where the desktop can write one. */
    override fun badge(unread: Int) {
        SwingUtilities.invokeLater {
            runCatching {
                val taskbar = Taskbar.getTaskbar()
                when {
                    taskbar.isSupported(Taskbar.Feature.ICON_BADGE_TEXT) -> taskbar.setIconBadge(if (unread > 0) unread.toString() else null)
                    taskbar.isSupported(Taskbar.Feature.ICON_BADGE_NUMBER) -> taskbar.setIconBadge(unread.toString())
                }
            }
        }
    }

    private fun createIcon(): TrayIcon = TrayIcon(drawIcon(), AppInfo.NAME).apply {
        isImageAutoSize = true
        addActionListener { last?.let(onOpen) }
    }
}

/**
 * A small bot face for the menu bar: a rounded body with two bar eyes. Only its shape counts:
 * on macOS it is a template image, which the menu bar colours (see `main`).
 */
internal fun drawIcon(): BufferedImage {
    val size = 32
    return BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB).apply {
        val g = createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = Color.BLACK
        g.stroke = BasicStroke(3f)
        g.drawRoundRect(4, 5, size - 8, size - 10, 14, 14)
        g.fillRoundRect(11, 12, 3, 8, 3, 3)
        g.fillRoundRect(18, 12, 3, 8, 3, 3)
        g.dispose()
    }
}

/** The same as PNG, for the icon of a Mac's own (`MacMenuBarIcon`). */
internal fun menuBarIcon(): ByteArray = ByteArrayOutputStream().also { ImageIO.write(drawIcon(), "png", it) }.toByteArray()
