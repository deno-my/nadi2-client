package com.nadi2.client.desktop.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.PointHover
import com.nadi2.client.data.point.PointPick
import com.nadi2.client.data.point.PointRefusal
import com.nadi2.client.data.point.PointRole
import com.nadi2.client.data.point.PointSource
import com.nadi2.client.data.point.PointingState
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.ui.pointask.PointLayer
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.skia.Paint
import org.jetbrains.skia.RRect
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface

private val TABLE = listOf(
    listOf("Item", "November", "December", "Change"), listOf("Beans", "RM 4,210", "RM 4,380", "+4%"), listOf("Milk", "RM 1,120", "RM 1,095", "-2%"),
    listOf("Electricity", "RM 640", "RM 1,310", "+105%"), listOf("Rent", "RM 3,500", "RM 3,500", "0%"), listOf("Cups and lids", "RM 380", "RM 402", "+6%"),
)
private const val ROW = 48

private fun row(index: Int) = PointPick(PointSource("Numbers", PointRole.ROW, TABLE[index][0], TABLE[index].joinToString(" ")), ScreenBox(142, 184 + index * ROW, 720, ROW), 1)

/** The clear layer of Point and Ask, over a made-up desktop. */
internal fun pointLayerShots(shot: (screen: String, malay: Boolean, content: @Composable () -> Unit) -> Unit) {
    val purple = PointBot("shop", "Shop helper", "s", "#A97EFE")
    fun layer(name: String, state: PointingState, x: Int = 791, y: Int = 350) {
        for (malay in listOf(false, true)) shot("point-layer-$name${if (malay) "-malay" else ""}", malay) {
            Desktop()
            PointLayer(state, ScreenBox(0, 0, 1280, 800), { DpOffset(x.dp, y.dp) }, here = true, manyBots = true) { NUMBERS_ICON }
        }
    }
    layer("one", PointingState(purple, PointHover.Thing(row(3))))
    layer("several", PointingState(purple.copy(name = "Accounts", color = "#34C759"), PointHover.Thing(row(5)), listOf(row(1), row(3))), y = 446)
    layer("top", PointingState(purple, PointHover.Thing(PointPick(PointSource("Numbers", PointRole.CONTROL, "Insert"), ScreenBox(170, 2, 52, 24), 1))), x = 200, y = 16)
    layer("too-many", PointingState(purple, PointHover.TooMany, listOf(row(1), row(2), row(4))))
    for (why in PointRefusal.entries - PointRefusal.LOCKED) layer("refused-${why.name.lowercase().replace('_', '-')}", PointingState(purple, PointHover.Refused(why)))
}

@Composable
private fun Desktop() {
    val dark = Nadi2Theme.colors.isDark
    val paper = if (dark) Color(0xFF1E1E20) else Color.White
    val bar = if (dark) Color(0xFF2B2B2E) else Color(0xFFF0F0F2)
    val ink = if (dark) Color(0xFFECECEE) else Color(0xFF1D1D1F)
    val faint = if (dark) Color(0xFF9A9AA0) else Color(0xFF6B6B70)
    val line = if (dark) Color(0xFF3A3A3D) else Color(0xFFE1E1E4)
    val wall = if (dark) listOf(Color(0xFF23344A), Color(0xFF3B4A46)) else listOf(Color(0xFF5E81A3), Color(0xFFB3C1B5))

    @Composable
    fun Words(text: String, modifier: Modifier = Modifier, color: Color = ink, bold: Boolean = false, size: Int = 13) =
        Text(text, modifier, color = color, style = Nadi2Theme.type.control.copy(fontSize = size.sp, lineHeight = (size + 5).sp, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal))
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(wall))) {
        Row(Modifier.fillMaxWidth().height(28.dp).background(paper.copy(alpha = 0.6f)).padding(horizontal = 16.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
            Words("Numbers", bold = true)
            for (menu in listOf("File", "Edit", "Insert", "Table", "View")) Words(menu)
        }
        Column(Modifier.offset(110.dp, 64.dp).size(1060.dp, 676.dp).background(paper, RoundedCornerShape(12.dp))) {
            Box(Modifier.fillMaxWidth().height(44.dp).background(bar, RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))) {
                Row(Modifier.padding(14.dp), Arrangement.spacedBy(8.dp)) { for (light in listOf(0xFFFF5F57, 0xFFFEBC2E, 0xFF28C840)) Box(Modifier.size(12.dp).background(Color(light), CircleShape)) }
                Words("Shop costs, December", Modifier.align(Alignment.Center), bold = true)
            }
            Words("Shop costs, December", Modifier.padding(start = 32.dp, top = 28.dp).height(48.dp), bold = true, size = 22)
            Column(Modifier.padding(start = 32.dp).width(720.dp)) {
                for ((index, cells) in TABLE.withIndex()) {
                    Row(Modifier.fillMaxWidth().height((ROW - 1).dp).background(if (index == 0) bar else paper).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        for ((column, cell) in cells.withIndex()) Words(cell, Modifier.width(if (column == 0) 220.dp else 160.dp), color = if (index == 0) faint else ink)
                    }
                    HorizontalDivider(thickness = 1.dp, color = line)
                }
            }
        }
    }
}

private val NUMBERS_ICON: ImageBitmap by lazy {
    val surface = Surface.makeRasterN32Premul(36, 36)
    surface.canvas.drawRRect(RRect.makeLTRB(0f, 0f, 36f, 36f, 8f), Paint().apply { color = 0xFF2FA35B.toInt() })
    for ((index, high) in listOf(8f, 16f, 12f).withIndex()) surface.canvas.drawRect(Rect.makeXYWH(9f + index * 7, 27f - high, 4f, high), Paint().apply { color = 0xFFFFFFFF.toInt() })
    surface.makeImageSnapshot().toComposeImageBitmap()
}
