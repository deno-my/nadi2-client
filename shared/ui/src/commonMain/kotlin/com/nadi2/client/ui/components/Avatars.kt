package com.nadi2.client.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nadi2.client.data.bots.isBotPhoto
import com.nadi2.client.ui.bots.BotDrawing
import com.nadi2.client.ui.bots.BotFigure
import com.nadi2.client.ui.bots.BotState
import com.nadi2.client.ui.bots.LocalBotStates
import com.nadi2.client.ui.bots.LogoBot
import com.nadi2.client.ui.bots.botTraits
import com.nadi2.client.ui.bots.movedAs
import com.nadi2.client.ui.cards.LocalRemoteImages
import com.nadi2.client.ui.photo.LocalBotPhotos
import com.nadi2.client.ui.theme.Nadi2Theme

/**
 * A bot, from its stored avatar value [color] (see [botLook]): its shape in its colour, with a face,
 * or its photo. A bot at work moves: a drawn one shows on its face what it does ([LocalBotStates]), and
 * a photo moves as that body does. A [working] one has the small green dot at the bottom right. A resting bot holds still,
 * but turns toward the pointer while its row is hovered (see [followedByAvatars]). With Reduce Motion on nothing moves.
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
    /** The green dot of a [working] bot; off where one dot stands for several bots. */
    dot: Boolean = working,
) {
    val look = remember(color, id, logo) { botLook(color, id, logo) }
    // What is known of the bot shows wherever it is. A bot said to work of which nothing is known thinks.
    val known = LocalBotStates.current?.of(id)
    val state = known?.state?.takeIf { it != BotState.REST } ?: if (working) BotState.THINKING else BotState.REST
    val news = known?.news != false
    // A photo replaces the body once it has loaded; the body shows until then, or if it fails.
    val photos = LocalBotPhotos.current
    val photoValue = color?.takeIf(::isBotPhoto)
    val photo by produceState(photoValue?.let { photos?.cached(it) }, photoValue, photos) {
        value = photoValue?.let { photos?.image(it) }
    }
    Box(modifier.size(size)) {
        val image = photo
        if (image != null) {
            Image(image, contentDescription = null, Modifier.size(size).movedAs(id, state, news).clip(CircleShape), contentScale = ContentScale.Crop)
        } else {
            when (val shape = look.shape) {
                null -> LogoBot(look.color, id, size, state, news)
                else -> BotFigure(remember(id, look) { BotDrawing(botTraits(id), shape, look.body) }, id, size, state, news = news)
            }
        }
        if (dot) WorkingDot(size)
    }
}

/** The small green dot at the bottom right of a bot, or of bots together, at work. [size] is the avatar's. */
@Composable
private fun BoxScope.WorkingDot(size: Dp) {
    val colors = Nadi2Theme.colors
    Box(
        Modifier
            .align(Alignment.BottomEnd)
            .offset(2.dp, 2.dp)
            .size(maxOf(10.dp, size * 0.24f))
            .background(colors.background, CircleShape)
            .padding(2.dp)
            .background(colors.workingDot, CircleShape),
    )
}

/** One member of a group, for [GroupAvatar]. */
data class AvatarMember(val id: String, val color: String?, val logo: Boolean = false)

/**
 * A group: two members on a diagonal, three in a triangle, and past three the first two beside a
 * "+N" count, as the other Nadi2 apps lay it out. With [working] each moves, and one green dot
 * stands for them all.
 */
@Composable
fun GroupAvatar(members: List<AvatarMember>, size: Dp, modifier: Modifier = Modifier, working: Boolean = false) {
    val colors = Nadi2Theme.colors
    @Composable
    fun member(index: Int, sub: Dp, place: Modifier) {
        val member = members[index]
        BotAvatar(member.color, member.id, sub, place, working = working, logo = member.logo, dot = false)
    }
    Box(modifier.size(size)) {
        when {
            members.isEmpty() -> Box(Modifier.size(size).clip(CircleShape).background(colors.secondary))
            members.size == 1 -> member(0, size, Modifier)
            members.size == 2 -> {
                val sub = size * 0.65f
                member(0, sub, Modifier.align(Alignment.TopStart))
                member(1, sub, Modifier.align(Alignment.BottomEnd))
            }
            else -> {
                val sub = size * 0.54f
                member(0, sub, Modifier.align(Alignment.TopCenter))
                member(1, sub, Modifier.align(Alignment.BottomStart))
                if (members.size == 3) {
                    member(2, sub, Modifier.align(Alignment.BottomEnd))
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
        if (working && members.isNotEmpty()) WorkingDot(size)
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
    val web = LocalRemoteImages.current
    // A picture from Google or Apple is on the web, where the account's token must not go.
    val image by produceState(picture?.let { photos?.cached(it) }, picture, photos, web) {
        value = picture?.let { if (it.startsWith("https://")) web?.image(it) else photos?.image(it) }
    }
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
