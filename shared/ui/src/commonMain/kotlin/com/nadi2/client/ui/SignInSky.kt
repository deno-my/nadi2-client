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
 * [orbEnd] and [orbTop] place the moon or sun from the top right corner, and [clouds] are each a
 * place from the top left corner and a width, in points.
 */
@Composable
fun SignInSky(modifier: Modifier = Modifier, orbEnd: Dp = 24.dp, orbTop: Dp = 70.dp, clouds: List<Triple<Float, Float, Float>> = PhoneClouds) {
    val colors = Nadi2Theme.colors
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawRect(Brush.verticalGradient(0f to colors.skyTop, Nadi2Sky.FADE_END to colors.background, startY = 0f, endY = h))
        if (colors.isDark) {
            for (i in 0 until 40) {
                // Two irrational steps scatter them evenly, with no lines or clumps, and the same way each time.
                val x = (i * 0.7548777f) % 1f * w
                val y = (i * 0.5698403f) % 1f * 0.55f * h
                val d = (if (i % 7 == 0) 3f else 1.5f).dp.toPx()
                drawCircle(Nadi2Sky.star.copy(alpha = if (i % 3 != 0) 0.55f else 0.9f), d / 2, Offset(x + d / 2, y + d / 2))
            }
            // Moon: a soft halo, then a disc whose lower right is left to the halo.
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
            for ((x, y, cw) in clouds) {
                val cloudW = cw.dp.toPx()
                val cloudH = cloudW * 0.34f
                drawRoundRect(
                    Nadi2Sky.cloud.copy(alpha = 0.9f),
                    topLeft = Offset(x.dp.toPx(), y.dp.toPx()),
                    size = Size(cloudW, cloudH),
                    cornerRadius = CornerRadius(cloudH / 2),
                )
            }
        }
    }
}

internal val PhoneClouds = listOf(Triple(24f, 70f, 108f), Triple(172f, 62f, 79f), Triple(52f, 128f, 59f))
internal val WindowClouds = listOf(Triple(77f, 64f, 110f), Triple(420f, 32f, 80f), Triple(179f, 120f, 60f))
