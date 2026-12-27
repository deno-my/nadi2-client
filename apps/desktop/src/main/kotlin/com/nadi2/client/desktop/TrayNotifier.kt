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
import java.awt.geom.RoundRectangle2D
import java.awt.image.BaseMultiResolutionImage
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import javax.swing.SwingUtilities
import kotlin.math.roundToInt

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

    private fun createIcon(): TrayIcon = TrayIcon(trayImage(mac = System.getProperty("os.name").startsWith("Mac")), AppInfo.NAME).apply {
        isImageAutoSize = true
        addActionListener { last?.let(onOpen) }
    }
}

/** The side of the icon in a Mac's menu bar, in points; it is drawn for screens of one and two pixels a point. */
private const val ICON_POINTS = 18
private val MAC_PIXELS = listOf(ICON_POINTS, ICON_POINTS * 2)

/** The sizes a tray asks for on Windows and Linux at the usual scales, so none has to be stretched. */
private val TRAY_PIXELS = listOf(16, 20, 22, 24, 28, 32, 36, 40, 44, 48, 64)

/**
 * The Nadi Bot logo's line, the two loops and the pulse tail, on nothing, [pixels] a side. With
 * [outline] it stands in a rounded square of a hairline and is a little smaller; without, it is as
 * large as the canvas allows. Its weight is the same in both. On macOS only the shape counts: it is
 * a template image, which the menu bar colours (see `main`).
 */
internal fun drawIcon(pixels: Int, color: Color = Color.BLACK, outline: Boolean = true): BufferedImage {
    val point = pixels / ICON_POINTS.toDouble()
    return BufferedImage(pixels, pixels, BufferedImage.TYPE_INT_ARGB).apply {
        val g = createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        g.color = color
        if (outline) {
            // Whole pixels, on the pixel grid, so it is sharp. Where half a point is less than a pixel it is
            // one pixel, that much fainter, or it would look heavier than the logo.
            val hairline = (point * HAIRLINE).roundToInt().coerceAtLeast(1).toDouble()
            g.color = Color(color.red, color.green, color.blue, (255 * (point * HAIRLINE).coerceAtMost(1.0)).roundToInt())
            val round = OUTLINE_RADIUS * 2 * point
            g.stroke = BasicStroke(hairline.toFloat())
            g.draw(RoundRectangle2D.Double(hairline / 2, hairline / 2, pixels - hairline, pixels - hairline, round, round))
            g.color = color
        }
        // The weight goes past the drawn path at its ends, and is the same at both widths.
        val unit = ((if (outline) LINE_IN_OUTLINE else LINE_ALONE) - LINE_WEIGHT) / (BRAND_WIDTH - BrandLine.WEIGHT) * point
        val weight = (LINE_WEIGHT * point / unit).toFloat()
        g.translate(pixels / 2.0, BASE * point)
        g.scale(unit, unit)
        g.translate(-BRAND_CENTER_X, -BRAND_BASE)
        val tail = shape(BrandLine.tail)
        val line = Area(BasicStroke(weight, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND).createStrokedShape(shape(BrandLine.loops)))
        line.add(Area(tail))
        line.add(Area(BasicStroke(weight - BrandLine.WEIGHT + BrandLine.TAIL_EDGE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND).createStrokedShape(tail)))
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

/** In points. The weight and [LINE_ALONE] are the other Nadi Bot Mac app's. */
private const val LINE_ALONE = 17.8
private const val LINE_IN_OUTLINE = 15.0
private const val LINE_WEIGHT = 12 / 9.0
private const val OUTLINE_RADIUS = 5.0
private const val HAIRLINE = 0.5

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
 * The icon for the system's tray. Windows and Linux show its colours as they are, on a taskbar that
 * may be light or dark, so there it has the brand's violet, which stands out from both.
 */
internal fun trayImage(mac: Boolean): Image = BaseMultiResolutionImage(*(if (mac) MAC_PIXELS.map { drawIcon(it) } else TRAY_PIXELS.map { drawIcon(it, TRAY_COLOR) }).toTypedArray())
