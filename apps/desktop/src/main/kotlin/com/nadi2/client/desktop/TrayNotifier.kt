package com.nadi2.client.desktop

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathNode
import com.nadi2.client.core.AppInfo
import com.nadi2.client.data.notify.ChatAlert
import com.nadi2.client.data.notify.SystemNotifier
import com.nadi2.client.ui.components.BrandLine
import com.nadi2.client.ui.theme.Nadi2Brand
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Image
import java.awt.RenderingHints
import java.awt.Shape
import java.awt.SystemTray
import java.awt.Taskbar
import java.awt.Toolkit
import java.awt.TrayIcon
import java.awt.geom.Area
import java.awt.geom.Path2D
import java.awt.image.BaseMultiResolutionImage
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import javax.swing.SwingUtilities

/**
 * Shows chat alerts as system notifications through the desktop's tray, the notification area on
 * Windows and Linux, and the unread count on the app's icon.
 * The tray icon is added with the first notification and stays while the app runs. Clicking the
 * notification calls [onOpen] for the alert it showed last, which brings the app forward.
 *
 * On a Mac it only writes the count. A tray icon there is a second one beside the app's own in the
 * menu bar (`MacMenuBarIcon`), and news is for `MacNotifications` alone: where macOS does not show
 * it, nothing does.
 */
class TrayNotifier internal constructor(private val mac: Boolean, private val tray: Tray, private val onOpen: (ChatAlert) -> Unit) : SystemNotifier {
    constructor(onOpen: (ChatAlert) -> Unit) : this(System.getProperty("os.name").startsWith("Mac"), AwtTray, onOpen)

    private var post: ((ChatAlert, Boolean) -> Unit)? = null

    @Volatile
    private var last: ChatAlert? = null

    override fun show(alert: ChatAlert, sound: Boolean) {
        if (mac) return
        SwingUtilities.invokeLater {
            val fromIcon = post ?: tray.addIcon { last?.let(onOpen) }?.also { post = it } ?: return@invokeLater
            last = alert
            fromIcon(alert, sound)
        }
    }

    /** The count on the Dock icon, or on the taskbar's where the desktop can write one. */
    override fun badge(unread: Int) = SwingUtilities.invokeLater { tray.badge(unread) }
}

/** What [TrayNotifier] needs of the desktop. Called on the AWT event thread. */
internal interface Tray {
    /** Adds the app's icon, which calls [onClick], and gives what posts news from it, with a sound or without; null where there is no tray. */
    fun addIcon(onClick: () -> Unit): ((ChatAlert, Boolean) -> Unit)?

    fun badge(unread: Int)
}

private object AwtTray : Tray {
    override fun addIcon(onClick: () -> Unit): ((ChatAlert, Boolean) -> Unit)? {
        if (!SystemTray.isSupported()) return null
        val icon = runCatching {
            TrayIcon(trayImage(), AppInfo.NAME).apply {
                isImageAutoSize = true
                addActionListener { onClick() }
                SystemTray.getSystemTray().add(this)
            }
        }.getOrNull() ?: return null
        return { alert, sound ->
            icon.displayMessage(alert.title, alert.body, TrayIcon.MessageType.NONE)
            // The tray posts it without one. This is the alert sound chosen in the system's settings.
            if (sound) Toolkit.getDefaultToolkit().beep()
        }
    }

    override fun badge(unread: Int) {
        runCatching {
            val taskbar = Taskbar.getTaskbar()
            when {
                taskbar.isSupported(Taskbar.Feature.ICON_BADGE_TEXT) -> taskbar.setIconBadge(if (unread > 0) unread.toString() else null)
                taskbar.isSupported(Taskbar.Feature.ICON_BADGE_NUMBER) -> taskbar.setIconBadge(unread.toString())
            }
        }
    }
}

/** The side of the icon in a Mac's menu bar, in points; it is drawn for screens of one and two pixels a point. */
private const val ICON_POINTS = 18
private val MAC_PIXELS = listOf(ICON_POINTS, ICON_POINTS * 2)

/** The sizes a tray asks for on Windows and Linux at the usual scales, so none has to be stretched. */
private val TRAY_PIXELS = listOf(16, 20, 22, 24, 28, 32, 36, 40, 44, 48, 64)

/**
 * The Nadi Bot logo's line, the two loops and the pulse tail, on nothing, [pixels] a side and as
 * wide as that allows. On macOS only the shape counts: it is a template image, which the menu bar
 * colours (see `main`).
 */
internal fun drawIcon(pixels: Int, color: Color = Color.BLACK): BufferedImage {
    val point = pixels / ICON_POINTS.toDouble()
    return BufferedImage(pixels, pixels, BufferedImage.TYPE_INT_ARGB).apply {
        val g = createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        g.color = color
        // The brand files' units are scaled to the canvas, the line's weight with them.
        val unit = LINE_WIDTH / BRAND_WIDTH * point
        g.translate(pixels / 2.0, BASE * point)
        g.scale(unit, unit)
        g.translate(-BRAND_CENTER_X, -BRAND_BASE)
        val tail = shape(BrandLine.tail)
        val line = Area(BasicStroke(BrandLine.WEIGHT, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND).createStrokedShape(shape(BrandLine.loops)))
        line.add(Area(tail))
        line.add(Area(BasicStroke(BrandLine.TAIL_EDGE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND).createStrokedShape(tail)))
        g.fill(line)
        g.dispose()
    }
}

/** [nodes] as Java draws them: Compose cannot draw yet when the app makes its menu bar icon. */
private fun shape(nodes: List<PathNode>): Shape = Path2D.Double().apply {
    for (node in nodes) when (node) {
        is PathNode.MoveTo -> moveTo(node.x.toDouble(), node.y.toDouble())
        is PathNode.LineTo -> lineTo(node.x.toDouble(), node.y.toDouble())
        is PathNode.CurveTo -> curveTo(node.x1.toDouble(), node.y1.toDouble(), node.x2.toDouble(), node.y2.toDouble(), node.x3.toDouble(), node.y3.toDouble())
        PathNode.Close -> closePath()
        else -> error("The logo has no $node")
    }
}

/** How wide the line is, in points: as in the other Nadi Bot Mac app, which makes it 1.33 points thick. */
private const val LINE_WIDTH = 17.8

/** Where the line's foot lies, in points from the top: in the middle of a row of pixels on a screen of one pixel a point. */
private const val BASE = 11.5

/** How wide the line is in the brand files' units, its middle, and how far down its foot is. */
private const val BRAND_WIDTH = 160.4
private const val BRAND_CENTER_X = 100.2
private const val BRAND_BASE = 130.0

/** The brand's violet, for a tray that does not colour the icon itself. */
internal val TRAY_COLOR = Color(Nadi2Brand.accent.toArgb())

/** The icon as PNG for each scale of screen, for the menu bar item of a Mac's own (`MacMenuBarIcon`). */
internal fun menuBarIcon(): List<ByteArray> = MAC_PIXELS.map { pixels -> ByteArrayOutputStream().also { ImageIO.write(drawIcon(pixels), "png", it) }.toByteArray() }

/**
 * The icon for the tray of Windows and Linux. They show its colours as they are, on a taskbar that
 * may be light or dark, so it has the brand's violet, which stands out from both.
 */
internal fun trayImage(): Image = BaseMultiResolutionImage(*TRAY_PIXELS.map { drawIcon(it, TRAY_COLOR) }.toTypedArray())
