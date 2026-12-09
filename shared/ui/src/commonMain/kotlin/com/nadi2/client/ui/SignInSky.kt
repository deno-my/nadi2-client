package com.nadi2.client.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.theme.Nadi2Sky
import com.nadi2.client.ui.theme.Nadi2Theme

/**
 * The sky behind sign-in: night with stars and a crescent moon in dark mode, day with a sun and
 * clouds in light mode, fading into the page colour. Only gradients and solid shapes, no blur.
 * [orbEnd] and [orbTop] place the moon or sun from the top right corner.
 */
@Composable
fun SignInSky(modifier: Modifier = Modifier, orbEnd: Dp = 24.dp, orbTop: Dp = 70.dp) {
    val colors = Nadi2Theme.colors
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawRect(Brush.verticalGradient(0f to colors.skyTop, Nadi2Sky.FADE_END to colors.background, startY = 0f, endY = h))
        if (colors.isDark) {
            for (i in 0 until 40) {
                val x = ((i * 97) % 100) / 100f * w
                val y = ((i * 53) % 55) / 100f * h
                val d = (if (i % 7 == 0) 3f else 1.5f).dp.toPx()
                drawCircle(Nadi2Sky.star.copy(alpha = if (i % 3 != 0) 0.55f else 0.9f), d / 2, Offset(x + d / 2, y + d / 2))
            }
            // Moon: a soft halo, then a disc whose lower right is cut back to the sky colour.
            val glow = 72.dp.toPx()
            val glowCenter = Offset(w - orbEnd.toPx() - glow / 2, orbTop.toPx() + glow / 2)
            drawCircle(
                Brush.radialGradient(
                    0f to Nadi2Sky.moon.copy(alpha = 0.3f), 0.45f to Nadi2Sky.moon.copy(alpha = 0.3f), 0.7f to Color.Transparent,
                    center = glowCenter, radius = glow / 2 * 1.42f,
                ),
                radius = glow / 2,
                center = glowCenter,
            )
            val r = 16.dp.toPx()
            val moon = Offset(glowCenter.x, glowCenter.y)
            val disc = Path().apply { addOval(androidx.compose.ui.geometry.Rect(moon, r)) }
            clipPath(disc) {
                drawCircle(colors.skyTop, r, moon)
                drawCircle(Nadi2Sky.moon, r, moon - Offset(9.dp.toPx(), 4.dp.toPx()))
            }
        } else {
            val sun = 84.dp.toPx()
            val center = Offset(w - orbEnd.toPx() - sun / 2, orbTop.toPx() + sun / 2)
            drawCircle(
                Brush.radialGradient(
                    0f to Nadi2Sky.sun, 0.34f to Nadi2Sky.sun, 0.35f to Nadi2Sky.sunGlow, 0.7f to Color.Transparent,
                    center = center, radius = sun / 2 * 1.42f,
                ),
                radius = sun / 2,
                center = center,
            )
            for ((xp, yp, cw) in listOf(Triple(0.06f, 0.08f, 110f), Triple(0.40f, 0.04f, 80f), Triple(0.14f, 0.15f, 60f))) {
                val cloudW = cw.dp.toPx()
                val cloudH = cloudW * 0.34f
                drawRoundRect(
                    Nadi2Sky.cloud.copy(alpha = 0.9f),
                    topLeft = Offset(xp * w, yp * h),
                    size = Size(cloudW, cloudH),
                    cornerRadius = CornerRadius(cloudH / 2),
                )
            }
        }
    }
}
