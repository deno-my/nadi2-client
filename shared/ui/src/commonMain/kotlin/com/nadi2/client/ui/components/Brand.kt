package com.nadi2.client.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import com.nadi2.client.core.AppInfo
import com.nadi2.client.ui.theme.Nadi2Brand
import com.nadi2.client.ui.theme.Nadi2Theme

/** The Nadi Bot mark: a white pulse line on the brand tile, the same in light and dark. */
@Composable
fun BrandMark(size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size).semantics { contentDescription = AppInfo.NAME }) { drawMark(this.size.width, ring = false) }
}

/** The mark beside the name, [height] high. In dark mode the tile has a thin ring so it does not sink into the page. */
@Composable
fun BrandLockup(height: Dp, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    Canvas(modifier.size(height * LOCKUP_WIDTH / LOCKUP_HEIGHT, height).semantics { contentDescription = AppInfo.NAME }) {
        drawMark(size.height, ring = colors.isDark)
        val unit = size.height / LOCKUP_HEIGHT
        scale(unit, unit, pivot = Offset.Zero) {
            translate(166.25f, 100.61f) { drawPath(BrandPaths.name, if (colors.isDark) Color.White else Nadi2Brand.nameInk) }
        }
    }
}

private const val LOCKUP_WIDTH = 596f
private const val LOCKUP_HEIGHT = 130f

private fun DrawScope.drawMark(side: Float, ring: Boolean) {
    val unit = side / 180f
    scale(unit, unit, pivot = Offset.Zero) {
        translate(-10f, -10f) {
            drawPath(BrandPaths.tile, Nadi2Brand.tile)
            clipPath(BrandPaths.tile) {
                drawPath(BrandPaths.loops, Color.White, style = Stroke(BrandLine.WEIGHT, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(BrandPaths.tail, Color.White)
                drawPath(BrandPaths.tail, Color.White, style = Stroke(BrandLine.TAIL_EDGE, join = StrokeJoin.Round))
            }
            if (ring) drawPath(BrandPaths.tile, Nadi2Brand.accent, style = Stroke(2.5f))
        }
    }
}

/**
 * The mark's line, the two loops and the pulse tail, from the brand's SVG files and in their units.
 * It is data and not a drawn path, so it can be read before Compose has started. The loops are a line
 * [WEIGHT] thick with round ends; the tail is a filled shape with an edge of [TAIL_EDGE].
 */
object BrandLine {
    const val WEIGHT: Float = 12f
    const val TAIL_EDGE: Float = 0.8f

    val loops: List<PathNode> = nodes("M26 130 L40 130 C58 130 80 114 80 92 C80 63 52 63 52 92 C52 114 74 130 88 130 L96 130 C114 130 136 114 136 92 C136 63 108 63 108 92 C108 114 130 130 " +
            "144 130")
    val tail: List<PathNode> = nodes(
        "M144.3 136.0 L145.0 135.9 L145.9 135.7 L146.7 135.4 L147.6 135.1 L148.3 134.7 L148.9 134.2 L149.5 133.7 L150.0 133.2 L150.5 132.7 L150.9 132.2 L151.3 " +
            "131.7 L151.7 131.2 L152.0 130.7 L152.3 130.2 L152.6 129.7 L152.8 129.2 L153.1 128.6 L153.3 128.1 L153.5 127.6 L153.7 127.1 L153.9 126.6 L154.1 126.0 " +
            "L154.3 125.5 L154.5 125.0 L154.7 124.4 L154.9 123.9 L155.0 123.4 L155.2 122.9 L155.4 122.3 L155.5 121.8 L155.7 121.3 L155.9 120.8 L156.0 120.3 L156.2 " +
            "119.8 L156.4 119.3 L156.5 118.9 L156.7 118.4 L156.8 118.0 L157.0 117.5 L157.1 117.1 L157.3 116.7 L157.4 116.4 L157.6 116.0 L157.7 115.7 L157.9 115.4 " +
            "L158.0 115.1 L158.2 114.9 L158.3 114.6 L158.4 114.5 L158.5 114.3 L158.6 114.2 L158.6 114.1 L158.7 114.0 L158.7 114.0 L158.6 114.0 L158.6 114.0 L158.4 " +
            "114.1 L158.3 114.1 L158.2 114.1 L157.9 114.1 L157.4 114.0 L156.9 113.8 L156.6 113.6 L156.4 113.4 L156.3 113.3 L156.3 113.3 L156.4 113.3 L156.5 113.5 " +
            "L156.6 113.8 L156.8 114.1 L157.0 114.5 L157.1 115.0 L157.3 115.5 L157.5 116.1 L157.7 116.7 L157.9 117.4 L158.0 118.0 L158.2 118.8 L158.4 119.5 L158.5 " +
            "120.3 L158.7 121.2 L158.9 122.0 L159.0 122.9 L159.2 123.8 L159.3 124.7 L159.5 125.6 L159.6 126.5 L159.8 127.4 L159.9 128.4 L160.1 129.3 L160.2 130.3 " +
            "L160.4 131.2 L160.5 132.1 L160.7 133.1 L160.9 134.0 L161.0 134.9 L161.2 135.8 L161.3 136.7 L161.5 137.6 L161.7 138.5 L161.8 139.3 L162.0 140.2 L162.2 " +
            "141.0 L162.4 141.8 L162.6 142.5 L162.8 143.3 L163.0 144.0 L163.2 144.6 L163.4 145.3 L163.6 145.9 L163.9 146.5 L164.2 147.0 L164.5 147.5 L164.8 148.0 " +
            "L165.2 148.5 L165.6 148.9 L166.1 149.3 L166.7 149.6 L167.3 149.8 L167.9 149.9 L168.5 149.8 L169.0 149.7 L169.4 149.6 L169.8 149.4 L170.2 149.2 L170.6 " +
            "149.0 L170.9 148.7 L171.3 148.4 L171.5 148.1 L171.8 147.7 L172.0 147.4 L172.2 147.0 L172.4 146.6 L172.6 146.3 L172.8 145.9 L172.9 145.5 L173.1 145.1 " +
            "L173.2 144.7 L173.3 144.2 L173.5 143.8 L173.6 143.4 L173.7 143.0 L173.8 142.5 L173.9 142.1 L174.0 141.6 L174.1 141.2 L174.2 140.7 L174.3 140.3 L174.4 " +
            "139.8 L174.5 139.4 L174.6 138.9 L174.7 138.5 L174.8 138.0 L175.0 137.6 L175.1 137.1 L175.2 136.7 L175.3 136.3 L175.4 135.9 L175.6 135.5 L175.7 135.1 " +
            "L175.8 134.7 L176.0 134.3 L176.1 134.0 L176.3 133.7 L176.5 133.3 L176.6 133.0 L176.8 132.7 L177.0 132.5 L177.2 132.2 L177.4 132.0 L177.6 131.8 L177.8 " +
            "131.6 L178.0 131.4 L178.3 131.3 L178.5 131.1 L178.8 131.0 L179.1 130.9 L179.4 130.8 L179.7 130.8 L180.0 130.7 L180.0 129.3 L179.5 129.2 L179.1 129.3 " +
            "L178.7 129.3 L178.3 129.5 L177.9 129.6 L177.5 129.7 L177.1 129.9 L176.8 130.2 L176.4 130.4 L176.1 130.7 L175.8 131.0 L175.5 131.3 L175.2 131.6 L175.0 " +
            "131.9 L174.7 132.3 L174.5 132.7 L174.3 133.0 L174.1 133.4 L173.8 133.8 L173.6 134.2 L173.5 134.7 L173.3 135.1 L173.1 135.5 L172.9 136.0 L172.7 136.4 " +
            "L172.6 136.8 L172.4 137.3 L172.3 137.7 L172.1 138.2 L172.0 138.6 L171.8 139.1 L171.7 139.5 L171.5 140.0 L171.4 140.4 L171.2 140.8 L171.1 141.3 L171.0 " +
            "141.7 L170.8 142.1 L170.7 142.5 L170.5 142.8 L170.4 143.2 L170.2 143.6 L170.1 143.9 L169.9 144.2 L169.8 144.5 L169.6 144.8 L169.5 145.0 L169.3 145.2 " +
            "L169.2 145.4 L169.0 145.6 L168.9 145.8 L168.8 145.9 L168.7 146.0 L168.5 146.0 L168.4 146.1 L168.4 146.1 L168.3 146.1 L168.2 146.1 L168.1 146.1 L168.1 " +
            "146.1 L168.1 146.1 L168.2 146.1 L168.2 146.1 L168.2 146.1 L168.2 146.0 L168.1 145.8 L167.9 145.6 L167.8 145.3 L167.7 144.9 L167.5 144.5 L167.4 144.0 " +
            "L167.3 143.5 L167.2 142.9 L167.0 142.3 L166.9 141.6 L166.8 140.9 L166.7 140.2 L166.6 139.4 L166.6 138.6 L166.5 137.8 L166.4 137.0 L166.3 136.1 L166.3 " +
            "135.2 L166.2 134.3 L166.2 133.4 L166.1 132.5 L166.1 131.5 L166.0 130.6 L166.0 129.6 L165.9 128.7 L165.9 127.7 L165.8 126.8 L165.8 125.8 L165.7 124.9 " +
            "L165.6 123.9 L165.6 123.0 L165.5 122.1 L165.5 121.2 L165.4 120.2 L165.3 119.4 L165.2 118.5 L165.1 117.6 L165.0 116.8 L164.9 116.0 L164.8 115.2 L164.7 " +
            "114.4 L164.6 113.7 L164.4 112.9 L164.2 112.2 L164.0 111.5 L163.8 110.8 L163.5 110.2 L163.2 109.5 L162.9 108.9 L162.4 108.2 L161.8 107.6 L161.1 107.0 " +
            "L160.2 106.4 L159.1 106.1 L158.1 105.9 L157.3 105.9 L156.5 106.1 L155.8 106.2 L155.1 106.5 L154.5 106.8 L154.0 107.1 L153.4 107.5 L153.0 107.8 L152.5 " +
            "108.2 L152.1 108.7 L151.7 109.1 L151.3 109.5 L151.0 110.0 L150.7 110.4 L150.4 110.9 L150.1 111.3 L149.8 111.8 L149.5 112.3 L149.2 112.7 L148.9 113.2 " +
            "L148.7 113.7 L148.4 114.2 L148.2 114.7 L147.9 115.2 L147.7 115.7 L147.4 116.2 L147.2 116.7 L146.9 117.2 L146.7 117.7 L146.5 118.2 L146.2 118.7 L146.0 " +
            "119.1 L145.8 119.6 L145.5 120.1 L145.3 120.5 L145.1 121.0 L144.9 121.4 L144.6 121.8 L144.4 122.2 L144.2 122.6 L144.0 122.9 L143.8 123.2 L143.6 123.5 " +
            "L143.4 123.8 L143.2 124.1 L143.0 124.3 L142.9 124.5 L142.7 124.6 L142.6 124.7 L142.5 124.8 L142.4 124.8 L142.4 124.8 L142.4 124.8 L142.4 124.7 L142.6 " +
            "124.6 L142.7 124.4 L143.0 124.3 L143.3 124.2 L143.6 124.1 L143.7 124.0Z",
    )

    private fun nodes(d: String) = PathParser().parsePathString(d).toNodes()
}

/** Taken from the brand's SVG files, in their units. */
private object BrandPaths {
    private fun path(d: String) = PathParser().parsePathString(d).toPath()

    val tile = Path().apply { addRoundRect(RoundRect(Rect(10f, 10f, 190f, 190f), CornerRadius(50f))) }
    val loops = BrandLine.loops.toPath()
    val tail = BrandLine.tail.toPath()
    val name = path(
        "M72.3 0.0H53.1L22.0 -54.0H21.6Q21.8 -50.6 21.95 -47.2Q22.1 -43.8 22.25 -40.4Q22.4 -37.0 22.5 -33.6V0.0H9.0V-71.4H28.1L59.1 -17.9H59.4Q59.3 -21.2 59.2 " +
            "-24.5Q59.1 -27.8 58.95 -31.05Q58.8 -34.3 58.7 -37.6V-71.4H72.3Z M113 -55.6Q123.3 -55.6 128.7 -50.75Q134.1 -45.9 134.1 -36.4V0.0H123.6L120.7 " +
            "-7.4H120.3Q118 -4.5 115.55 -2.6Q113.1 -0.7 109.9 0.15Q106.7 1.0 102.1 1.0Q97.3 1.0 93.5 -0.85Q89.7 -2.7 87.5 -6.5Q85.3 -10.3 85.3 -16.1Q85.3 -24.7 " +
            "91.5 -29Q97.7 -33.3 110 -33.8L119.1 -34.1V-35.8Q119.1 -40.7 116.9 -42.65Q114.7 -44.6 110.7 -44.6Q107 -44.6 103.1 -43.4Q99.2 -42.2 95.4 -40.5L91 " +
            "-50.8Q95.3 -53.0 100.85 -54.3Q106.4 -55.6 113 -55.6ZM113.4 -25.0Q106.3 -24.8 103.5 -22.7Q100.7 -20.6 100.7 -16.8Q100.7 -13.3 102.65 -11.65Q104.6 " +
            "-10.0 107.8 -10.0Q112.6 -10.0 115.85 -12.8Q119.1 -15.6 119.1 -20.8V-25.3Z M166.4 1.0Q157.4 1.0 151.65 -6.15Q145.9 -13.3 145.9 -27.2Q145.9 -41.3 151.7 " +
            "-48.45Q157.5 -55.6 166.9 -55.6Q170.8 -55.6 173.65 -54.55Q176.5 -53.5 178.65 -51.7Q180.8 -49.9 182.2 -47.6H182.7Q182.4 -49.4 182.15 -52.65Q181.9 -55.9 " +
            "181.9 -58.6V-76.0H197.1V0.0H185.5L182.5 -7.1H181.9Q180.5 -4.8 178.4 -3Q176.3 -1.2 173.35 -0.1Q170.4 1.0 166.4 1.0ZM171.7 -11.1Q177.9 -11.1 180.4 " +
            "-14.65Q182.9 -18.2 182.9 -25.5V-27.1Q182.9 -35.0 180.5 -39.2Q178.1 -43.4 171.6 -43.4Q166.7 -43.4 163.95 -39.2Q161.2 -35.0 161.2 -27.0Q161.2 -19.0 " +
            "163.95 -15.05Q166.7 -11.1 171.7 -11.1Z M226.9 -54.6V0.0H211.8V-54.6ZM219.4 -76.1Q222.7 -76.1 225.15 -74.55Q227.6 -73.0 227.6 -68.7Q227.6 -64.6 225.15 " +
            "-63Q222.7 -61.4 219.4 -61.4Q216 -61.4 213.6 -63Q211.2 -64.6 211.2 -68.7Q211.2 -73.0 213.6 -74.55Q216 -76.1 219.4 -76.1Z  M291.9 -71.4Q306.6 -71.4 " +
            "313.3 -67.05Q320 -62.7 320 -53.6Q320 -49.1 318.35 -45.85Q316.7 -42.6 313.95 -40.6Q311.2 -38.6 307.9 -37.9V-37.4Q311.4 -36.7 314.6 -34.9Q317.8 -33.1 " +
            "319.8 -29.7Q321.8 -26.3 321.8 -20.7Q321.8 -14.2 318.6 -9.55Q315.4 -4.9 309.55 -2.45Q303.7 0.0 295.5 0.0H268.8V-71.4ZM292.7 -42.8Q299.3 -42.8 301.8 " +
            "-45.2Q304.3 -47.6 304.3 -51.5Q304.3 -55.6 301.35 -57.55Q298.4 -59.5 292 -59.5H284.1V-42.8ZM284.1 -31.3V-12.1H293.8Q300.6 -12.1 303.25 -14.85Q305.9 " +
            "-17.6 305.9 -21.9Q305.9 -24.6 304.75 -26.7Q303.6 -28.8 300.85 -30.05Q298.1 -31.3 293.3 -31.3Z M384.5 -27.4Q384.5 -20.6 382.65 -15.3Q380.8 -10.0 " +
            "377.35 -6.4Q373.9 -2.8 369 -0.9Q364.1 1.0 357.9 1.0Q352.1 1.0 347.3 -0.9Q342.5 -2.8 339 -6.4Q335.5 -10.0 333.5 -15.3Q331.5 -20.6 331.5 -27.4Q331.5 " +
            "-36.5 334.7 -42.8Q337.9 -49.1 343.9 -52.35Q349.9 -55.6 358.2 -55.6Q365.9 -55.6 371.8 -52.35Q377.7 -49.1 381.1 -42.8Q384.5 -36.5 384.5 -27.4ZM346.9 " +
            "-27.4Q346.9 -22.1 348.05 -18.3Q349.2 -14.5 351.65 -12.5Q354.1 -10.5 358.1 -10.5Q362 -10.5 364.45 -12.5Q366.9 -14.5 368 -18.3Q369.1 -22.1 369.1 " +
            "-27.4Q369.1 -32.8 367.95 -36.5Q366.8 -40.2 364.4 -42.15Q362 -44.1 358 -44.1Q352.2 -44.1 349.55 -39.8Q346.9 -35.5 346.9 -27.4Z M420.1 -10.9Q422.6 " +
            "-10.9 424.9 -11.4Q427.2 -11.9 429.5 -12.6V-1.5Q427.1 -0.5 423.55 0.25Q420 1.0 415.8 1.0Q410.9 1.0 407.05 -0.6Q403.2 -2.2 400.95 -6.15Q398.7 -10.1 " +
            "398.7 -17.1V-43.4H391.6V-49.7L399.8 -54.7L404.1 -66.2H413.6V-54.6H428.9V-43.4H413.6V-17.1Q413.6 -14.0 415.4 -12.45Q417.2 -10.9 420.1 -10.9Z",
    )
}
