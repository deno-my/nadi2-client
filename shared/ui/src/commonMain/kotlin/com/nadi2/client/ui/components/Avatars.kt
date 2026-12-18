package com.nadi2.client.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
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
import com.nadi2.client.ui.theme.Nadi2Theme

/**
 * A bot as the other Nadi2 apps draw it, from its stored avatar value [color] (see [botLook]): the
 * body of this [id] or a chosen shape in the bot's colour, with two bar eyes. A [working] bot moves, as on the web: its body and outline shift and its eyes
 * look around. A photo moves as that body does. Either has the small green dot at the bottom right.
 * A resting bot holds still, but a drawn one turns toward the pointer while its row is hovered
 * (see [followedByAvatars]). With Reduce Motion on nothing moves.
 */
@Composable
fun BotAvatar(
    color: String?,
    id: String,
    size: Dp,
    modifier: Modifier = Modifier,
    working: Boolean = false,
    /** The bot is in the logo avatar set: the logo's tile in its colour, unless it has a shape or photo. */
    logo: Boolean = false,
) {
    val colors = Nadi2Theme.colors
    val look = remember(color, id, logo) { botLook(color, id, logo) }
    // A photo replaces the body once it has loaded; the body shows until then, or if it fails.
    val photos = LocalBotPhotos.current
    val photoValue = color?.takeIf(::isBotPhoto)
    val photo by produceState(photoValue?.let { photos?.cached(it) }, photoValue, photos) {
        value = photoValue?.let { photos?.image(it) }
    }
    Box(modifier.size(size)) {
        val image = photo
        if (image != null) {
            Image(image, contentDescription = null, Modifier.size(size).movedAtWork(id, working).clip(CircleShape), contentScale = ContentScale.Crop)
        } else {
            DrawnBot(look, id, size, working)
        }
        if (working) {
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
data class AvatarMember(val id: String, val color: String?, val logo: Boolean = false)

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
            members.size == 1 -> BotAvatar(members[0].color, members[0].id, size, logo = members[0].logo)
            members.size == 2 -> {
                val sub = size * 0.65f
                BotAvatar(members[0].color, members[0].id, sub, Modifier.align(Alignment.TopStart), logo = members[0].logo)
                BotAvatar(members[1].color, members[1].id, sub, Modifier.align(Alignment.BottomEnd), logo = members[1].logo)
            }
            else -> {
                val sub = size * 0.54f
                BotAvatar(members[0].color, members[0].id, sub, Modifier.align(Alignment.TopCenter), logo = members[0].logo)
                BotAvatar(members[1].color, members[1].id, sub, Modifier.align(Alignment.BottomStart), logo = members[1].logo)
                if (members.size == 3) {
                    BotAvatar(members[2].color, members[2].id, sub, Modifier.align(Alignment.BottomEnd), logo = members[2].logo)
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

/**
 * A person: their [picture] in a circle, or their initial on the [fill] while there is none or it
 * has not loaded. A picture is read as a bot's photo is (see [BotPhotos]).
 */
@Composable
fun PersonAvatar(name: String, size: Dp, modifier: Modifier = Modifier, fill: Color = Nadi2Theme.colors.secondary, picture: String? = null) {
    val colors = Nadi2Theme.colors
    val photos = LocalBotPhotos.current
    val image by produceState(picture?.let { photos?.cached(it) }, picture, photos) { value = picture?.let { photos?.image(it) } }
    image?.let {
        Image(it, contentDescription = null, modifier.size(size).clip(CircleShape), contentScale = ContentScale.Crop)
        return
    }
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Box(modifier.size(size).clip(CircleShape).background(fill), contentAlignment = Alignment.Center) {
        Text(
            initial,
            color = colors.foreground,
            style = Nadi2Theme.type.body.copy(fontSize = (size.value * 0.42f).sp, lineHeight = (size.value * 0.42f).sp),
            fontWeight = FontWeight.SemiBold,
        )
    }
}
