package com.nadi2.client.desktop.screenshots

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.icons.Nadi2Icons
import kotlin.time.Duration.Companion.minutes

// What a made-up bot's computer shows. It is a picture of a computer, so it is the same in light and dark.

internal enum class ScreenPage { HOTELS, SIGN_IN }

private val Ink = Color(0xFF1F2933)
private val Quiet = Color(0xFF66717E)
private val Line = Color(0xFFDDE2E8)
private val Teal = Color(0xFF0B6E4F)

/** The bot's screen, 1280 by 800, drawn as wide as it is given. */
@Composable
internal fun PretendScreen(modifier: Modifier = Modifier, page: ScreenPage = ScreenPage.HOTELS) {
    BoxWithConstraints(modifier.aspectRatio(1.6f).clipToBounds()) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density * (maxWidth / 1280.dp), 1f)) { BotDesktop(page) }
    }
}

@Composable
private fun BotDesktop(page: ScreenPage) {
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF2F5D7C), Color(0xFF6FA59B))))) {
        Column(Modifier.offset(40.dp, 28.dp).size(1200.dp, 700.dp).clip(RoundedCornerShape(12.dp)).background(Color.White)) {
            Row(Modifier.fillMaxWidth().height(44.dp).background(Line).padding(horizontal = 12.dp), verticalAlignment = Alignment.Bottom) {
                Row(Modifier.size(250.dp, 36.dp).clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)).background(Color.White).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).background(Teal))
                    Text("Penang Hotels", color = Ink, fontSize = 16.sp, lineHeight = 20.sp, maxLines = 1)
                }
                Spacer(Modifier.weight(1f))
                Nadi2Icon(Nadi2Icons.X, 20.dp, Quiet, Modifier.padding(bottom = 0.dp).align(Alignment.CenterVertically))
            }
            Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Nadi2Icon(Nadi2Icons.ChevronLeft, 22.dp, Quiet)
                Nadi2Icon(Nadi2Icons.ChevronRight, 22.dp, Line)
                Nadi2Icon(Nadi2Icons.RefreshCw, 18.dp, Quiet)
                Row(Modifier.weight(1f).height(36.dp).clip(CircleShape).background(Color(0xFFF0F2F5)).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Nadi2Icon(Nadi2Icons.Lock, 15.dp, Quiet)
                    Text(if (page == ScreenPage.HOTELS) "penanghotels.example/george-town" else "penanghotels.example/sign-in", color = Ink, fontSize = 16.sp, lineHeight = 20.sp)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
            when (page) {
                ScreenPage.HOTELS -> Hotels()
                ScreenPage.SIGN_IN -> HotelSignIn()
            }
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp).height(50.dp).clip(RoundedCornerShape(16.dp)).background(Color(0x59FFFFFF)).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for ((icon, fill) in listOf(Nadi2Icons.Globe to Teal, Nadi2Icons.Folder to Color(0xFF3B78C3), Nadi2Icons.Terminal to Ink, Nadi2Icons.FileText to Color(0xFFB86B1D))) {
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(fill), contentAlignment = Alignment.Center) { Nadi2Icon(icon, 20.dp, Color.White) }
            }
        }
        val at = if (page == ScreenPage.HOTELS) Offset(1050f, 446f) else Offset(742f, 402f)
        Canvas(Modifier.offset(at.x.dp, at.y.dp).size(26.dp, 34.dp)) {
            val arrow = Path().apply {
                val u = size.width / 13f
                moveTo(0f, 0f); lineTo(0f, 15f * u); lineTo(3.6f * u, 11.8f * u); lineTo(6f * u, 17f * u); lineTo(8.4f * u, 15.9f * u); lineTo(6.1f * u, 10.8f * u); lineTo(10.8f * u, 10.8f * u); close()
            }
            drawPath(arrow, Color.Black)
            drawPath(arrow, Color.White, style = Stroke(2.4f.dp.toPx()))
        }
    }
}

@Composable
private fun Hotels() = Column(Modifier.fillMaxSize().padding(horizontal = 36.dp, vertical = 22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Hotels in George Town", Modifier.weight(1f), color = Ink, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)
        for (chip in listOf("19 to 21 Dec", "2 guests", "Under RM 400")) {
            Box(Modifier.height(38.dp).border(1.5.dp, Line, CircleShape).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) { Text(chip, color = Ink, fontSize = 16.sp, lineHeight = 20.sp) }
        }
    }
    val hotels = listOf(
        Triple("Armenian Street House", "4 minutes' walk to the jetty, breakfast included", "RM 320"),
        Triple("The Shophouse Rooms", "Courtyard and free bicycles", "RM 285"),
        Triple("Jetty View Hotel", "Sea view, pool on the roof", "RM 390"),
    )
    val photos = listOf(Color(0xFFE8B27A) to Color(0xFF7A4A33), Color(0xFF9CC8B4) to Color(0xFF3F6B5C), Color(0xFF8FB9DA) to Color(0xFF35577A))
    hotels.forEachIndexed { i, (name, detail, price) ->
        Row(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(12.dp)).border(1.5.dp, Line, RoundedCornerShape(12.dp)), verticalAlignment = Alignment.CenterVertically) {
            HotelPhoto(photos[i], Modifier.width(230.dp).fillMaxHeight())
            Column(Modifier.weight(1f).padding(horizontal = 22.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(name, color = Ink, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
                Text(detail, color = Quiet, fontSize = 17.sp, lineHeight = 22.sp)
                Text(listOf("8.9 Excellent", "8.4 Very good", "9.1 Excellent")[i], color = Teal, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
            }
            Column(Modifier.padding(end = 22.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(price, color = Ink, fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
                Box(Modifier.height(42.dp).clip(RoundedCornerShape(8.dp)).background(Teal).padding(horizontal = 20.dp), contentAlignment = Alignment.Center) { Text("See rooms", color = Color.White, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

@Composable
private fun HotelPhoto(tones: Pair<Color, Color>, modifier: Modifier) = Canvas(modifier) {
    drawRect(Brush.verticalGradient(listOf(tones.first, Color.White)))
    val w = size.width
    val h = size.height
    for (i in 0..2) {
        val left = w * (0.12f + 0.26f * i)
        val top = h * (0.42f - 0.08f * (i % 2))
        drawRect(tones.second.copy(alpha = 1f - 0.18f * i), Offset(left, top), Size(w * 0.24f, h - top))
        for (r in 0..1) for (c in 0..1) drawRect(tones.first, Offset(left + w * (0.045f + 0.1f * c), top + h * (0.1f + 0.2f * r)), Size(w * 0.05f, h * 0.1f))
    }
}

@Composable
private fun HotelSignIn() = Box(Modifier.fillMaxSize().background(Color(0xFFF4F6F8)), contentAlignment = Alignment.Center) {
    Column(Modifier.width(440.dp).clip(RoundedCornerShape(14.dp)).background(Color.White).border(1.5.dp, Line, RoundedCornerShape(14.dp)).padding(32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Sign in", color = Ink, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)
        Text("See your booking for 19 to 21 December.", color = Quiet, fontSize = 17.sp, lineHeight = 22.sp)
        for ((label, value) in listOf("Email" to "aina@example.com", "Password" to "")) {
            Text(label, color = Ink, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
            Box(Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(8.dp)).border(if (value.isEmpty()) 2.5.dp else 1.5.dp, if (value.isEmpty()) Teal else Line, RoundedCornerShape(8.dp)).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Box(Modifier.size(2.dp, 24.dp).background(Ink)) else Text(value, color = Ink, fontSize = 18.sp, lineHeight = 24.sp)
            }
        }
        Box(Modifier.fillMaxWidth().padding(top = 6.dp).height(50.dp).clip(RoundedCornerShape(8.dp)).background(Teal), contentAlignment = Alignment.Center) { Text("Sign in", color = Color.White, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold) }
    }
}
