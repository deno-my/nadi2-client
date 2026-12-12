package com.nadi2.client.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.layout.ContentScale
import com.nadi2.client.data.bots.isBotPhoto
import com.nadi2.client.ui.photo.LocalBotPhotos
import com.nadi2.client.ui.theme.Nadi2Brand
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.botColor

/**
 * A bot: its drawn body in the bot's colour with two bar eyes, the same shape the other Nadi2 apps
 * draw for this [id]. A [working] bot gets a ring in the working colour, and [workingDot] adds the
 * small green dot at the bottom right.
 */
@Composable
fun BotAvatar(
    color: String?,
    id: String,
    size: Dp,
    modifier: Modifier = Modifier,
    working: Boolean = false,
    workingDot: Boolean = false,
) {
    val colors = Nadi2Theme.colors
    val body = botColor(color, id)
    val seed = remember(id) { avatarSeed(id) }
    val path = remember(seed) { avatarBodyPath(seed) }
    val tilt = avatarEyeTilt(seed)
    // A photo replaces the body once it has loaded; the body shows until then, or if it fails.
    val photos = LocalBotPhotos.current
    val photoValue = color?.takeIf(::isBotPhoto)
    val photo by produceState(photoValue?.let { photos?.cached(it) }, photoValue, photos) {
        value = photoValue?.let { photos?.image(it) }
    }
    Box(modifier.size(size)) {
        val image = photo
        if (image != null) {
            Image(image, contentDescription = null, Modifier.size(size).clip(CircleShape), contentScale = ContentScale.Crop)
        } else Canvas(Modifier.size(size)) {
            val unit = this.size.width / AVATAR_VIEWBOX_SIZE
            scale(unit, unit, pivot = Offset.Zero) {
                translate(-AVATAR_VIEWBOX_MIN, -AVATAR_VIEWBOX_MIN) {
                    drawPath(path, body)
                    rotate(tilt, pivot = Offset.Zero) {
                        for (cx in listOf(-EYE_CENTER_X, EYE_CENTER_X)) {
                            drawRoundRect(
                                Nadi2Brand.botEye,
                                topLeft = Offset(cx - EYE_WIDTH / 2, -EYE_HEIGHT / 2),
                                size = Size(EYE_WIDTH, EYE_HEIGHT),
                                cornerRadius = CornerRadius(EYE_WIDTH / 2),
                            )
                        }
                    }
                }
            }
        }
        if (working) {
            // Larger than the avatar it goes around; a plain size would be held to the avatar's own.
            Canvas(Modifier.align(Alignment.Center).requiredSize(size + 8.dp)) {
                val stroke = 2.5.dp.toPx()
                drawArc(
                    colors.statusWorking,
                    startAngle = 135f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = Size(this.size.width - stroke, this.size.height - stroke),
                    style = Stroke(stroke),
                )
            }
        }
        if (workingDot) {
            val dot = maxOf(10.dp, size * 0.24f)
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(2.dp, 2.dp)
                    .size(dot)
                    .background(colors.background, CircleShape)
                    .padding(2.dp)
                    .background(colors.workingDot, CircleShape),
            )
        }
    }
}

/** One member of a group, for [GroupAvatar]. */
data class AvatarMember(val id: String, val color: String?)

/**
 * A group: two members on a diagonal, three in a triangle, and past three the first two beside a
 * "+N" count, as the other Nadi2 apps lay it out.
 */
@Composable
fun GroupAvatar(members: List<AvatarMember>, size: Dp, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    Box(modifier.size(size)) {
        when {
            members.isEmpty() -> Box(Modifier.size(size).clip(CircleShape).background(colors.secondary))
            members.size == 1 -> BotAvatar(members[0].color, members[0].id, size)
            members.size == 2 -> {
                val sub = size * 0.65f
                BotAvatar(members[0].color, members[0].id, sub, Modifier.align(Alignment.TopStart))
                BotAvatar(members[1].color, members[1].id, sub, Modifier.align(Alignment.BottomEnd))
            }
            else -> {
                val sub = size * 0.54f
                BotAvatar(members[0].color, members[0].id, sub, Modifier.align(Alignment.TopCenter))
                BotAvatar(members[1].color, members[1].id, sub, Modifier.align(Alignment.BottomStart))
                if (members.size == 3) {
                    BotAvatar(members[2].color, members[2].id, sub, Modifier.align(Alignment.BottomEnd))
                } else {
                    Box(
                        Modifier.align(Alignment.BottomEnd).size(sub).clip(CircleShape).background(colors.secondary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "+${members.size - 2}",
                            color = colors.foreground,
                            fontSize = (sub.value * 0.36f).sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/** A person: their initial on a circle in the secondary fill. */
@Composable
fun PersonAvatar(name: String, size: Dp, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Box(modifier.size(size).clip(CircleShape).background(colors.secondary), contentAlignment = Alignment.Center) {
        Text(
            initial,
            color = colors.foreground,
            style = Nadi2Theme.type.body.copy(fontSize = (size.value * 0.42f).sp, lineHeight = (size.value * 0.42f).sp),
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/**
 * The Nadi2 mark: a rounded tile in brand ink with two white eyes. In dark mode, or when [ring] is
 * set, it wears a thin ring in the brand accent so it does not sink into a dark page.
 */
@Composable
fun BrandMark(size: Dp, modifier: Modifier = Modifier, ring: Boolean = Nadi2Theme.colors.isDark) {
    val paths = remember { BrandMarkPaths }
    Canvas(modifier.size(size).semantics { contentDescription = "Nadi2" }) {
        val unit = this.size.width / 16f
        scale(unit, unit, pivot = Offset.Zero) {
            drawPath(paths.tile, Nadi2Brand.ink)
            if (ring) drawPath(paths.ring, Nadi2Brand.accent)
            drawPath(paths.leftEye, Color.White)
            drawPath(paths.rightEye, Color.White)
        }
    }
}

private object BrandMarkPaths {
    private fun path(d: String, evenOdd: Boolean = false) = PathParser().parsePathString(d).toPath().apply {
        if (evenOdd) fillType = PathFillType.EvenOdd
    }

    val tile = path("M 4.45 1.15 H 11.55 A 3.3 3.3 0 0 1 14.85 4.45 V 11.55 A 3.3 3.3 0 0 1 11.55 14.85 H 4.45 A 3.3 3.3 0 0 1 1.15 11.55 V 4.45 A 3.3 3.3 0 0 1 4.45 1.15 Z")
    val ring = path(
        "M 4.45 1.15 H 11.55 A 3.3 3.3 0 0 1 14.85 4.45 V 11.55 A 3.3 3.3 0 0 1 11.55 14.85 H 4.45 A 3.3 3.3 0 0 1 1.15 11.55 V 4.45 A 3.3 3.3 0 0 1 4.45 1.15 Z " +
            "M 4.45 1.721 H 11.55 A 2.729 2.729 0 0 1 14.279 4.45 V 11.55 A 2.729 2.729 0 0 1 11.55 14.279 H 4.45 A 2.729 2.729 0 0 1 1.721 11.55 V 4.45 A 2.729 2.729 0 0 1 4.45 1.721 Z",
        evenOdd = true,
    )
    val leftEye = path(
        "M 3.47 7.2 L 3.476 7.043 L 3.495 6.887 L 3.525 6.733 L 3.568 6.582 L 3.622 6.435 L 3.688 6.292 L 3.765 6.155 L 3.852 6.024 L 3.949 5.901 L 4.056 5.786 L 4.171 5.679 L 4.294 5.582 L 4.425 5.495 L 4.562 5.418 L 4.705 5.354 L 4.855 5.306 L 5.01 5.285 L 5.17 5.309 L 5.328 5.39 L 5.47 5.509 L 5.595 5.606 L 5.72 5.624 L 5.863 5.562 L 6.029 5.479 L 6.201 5.435 L 6.363 5.447 L 6.51 5.503 L 6.644 5.584 L 6.769 5.679 L 6.884 5.786 L 6.991 5.901 L 7.088 6.024 L 7.175 6.155 L 7.252 6.292 L 7.318 6.435 L 7.372 6.582 L 7.415 6.733 L 7.445 6.887 L 7.464 7.043 L 7.47 7.2 V 8.8 A 2 2 0 0 1 3.47 8.8 V 7.2 Z",
    )
    val rightEye = path(
        "M 8.53 7.2 L 8.536 7.043 L 8.555 6.887 L 8.585 6.733 L 8.628 6.582 L 8.682 6.435 L 8.748 6.292 L 8.825 6.155 L 8.912 6.024 L 9.009 5.901 L 9.116 5.786 L 9.231 5.679 L 9.354 5.582 L 9.485 5.494 L 9.619 5.412 L 9.749 5.316 L 9.868 5.164 L 9.987 4.937 L 10.14 4.735 L 10.335 4.718 L 10.53 4.884 L 10.697 5.074 L 10.849 5.189 L 10.998 5.249 L 11.148 5.297 L 11.295 5.352 L 11.438 5.418 L 11.575 5.495 L 11.706 5.582 L 11.829 5.679 L 11.944 5.786 L 12.051 5.901 L 12.148 6.024 L 12.235 6.155 L 12.312 6.292 L 12.378 6.435 L 12.432 6.582 L 12.475 6.733 L 12.505 6.887 L 12.524 7.043 L 12.53 7.2 V 8.8 A 2 2 0 0 1 8.53 8.8 V 7.2 Z",
    )
}
