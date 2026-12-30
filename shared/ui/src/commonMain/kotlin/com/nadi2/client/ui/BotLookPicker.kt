package com.nadi2.client.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.bots.BotColor
import com.nadi2.client.ui.bots.BotDrawing
import com.nadi2.client.ui.bots.BotFigure
import com.nadi2.client.ui.bots.BotShape
import com.nadi2.client.ui.bots.BotState
import com.nadi2.client.ui.bots.botTraits
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.botLook
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.components.lookColor
import com.nadi2.client.ui.components.lookWithColor
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.*
import com.nadi2.client.ui.theme.Nadi2Motion
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.contrastRatio
import com.nadi2.client.ui.theme.tokenColor
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** What the shape is called, for people who do not see it. */
internal val BotShape.label: StringResource
    get() = when (this) {
        BotShape.CIRCLE -> Res.string.bot_shape_circle
        BotShape.SQUIRCLE -> Res.string.bot_shape_squircle
        BotShape.PEBBLE -> Res.string.bot_shape_pebble
        BotShape.PILL -> Res.string.bot_shape_pill
        BotShape.EGG -> Res.string.bot_shape_egg
        BotShape.DROP -> Res.string.bot_shape_drop
        BotShape.TRIANGLE -> Res.string.bot_shape_triangle
        BotShape.DIAMOND -> Res.string.bot_shape_diamond
        BotShape.HEXAGON -> Res.string.bot_shape_hexagon
        BotShape.STAR -> Res.string.bot_shape_star
        BotShape.FLOWER -> Res.string.bot_shape_flower
        BotShape.CLOVER -> Res.string.bot_shape_clover
        BotShape.HEART -> Res.string.bot_shape_heart
        BotShape.CLOUD -> Res.string.bot_shape_cloud
        BotShape.GHOST -> Res.string.bot_shape_ghost
        BotShape.CAT -> Res.string.bot_shape_cat
        BotShape.BEAR -> Res.string.bot_shape_bear
        BotShape.BUNNY -> Res.string.bot_shape_bunny
    }

internal val BotColor.label: StringResource
    get() = when (this) {
        BotColor.TANGERINE -> Res.string.bot_colour_tangerine
        BotColor.HONEY -> Res.string.bot_colour_honey
        BotColor.LIME -> Res.string.bot_colour_lime
        BotColor.LEAF -> Res.string.bot_colour_leaf
        BotColor.MINT -> Res.string.bot_colour_mint
        BotColor.TEAL -> Res.string.bot_colour_teal
        BotColor.SKY -> Res.string.bot_colour_sky
        BotColor.COBALT -> Res.string.bot_colour_cobalt
        BotColor.GRAPE -> Res.string.bot_colour_grape
        BotColor.LILAC -> Res.string.bot_colour_lilac
        BotColor.BUBBLEGUM -> Res.string.bot_colour_bubblegum
        BotColor.ROSE -> Res.string.bot_colour_rose
        BotColor.CHERRY -> Res.string.bot_colour_cherry
        BotColor.PEACH -> Res.string.bot_colour_peach
        BotColor.MILK -> Res.string.bot_colour_milk
        BotColor.INK -> Res.string.bot_colour_ink
    }

/** Every shape in the colour of the bot [value] and with its eyes. A bot that was given none has the one its id picks. */
@Composable
internal fun ShapeChoices(value: String, avatarId: String, logo: Boolean, onShape: (BotShape) -> Unit) {
    val desktop = Nadi2Theme.isDesktop
    val look = botLook(value, avatarId, logo)
    val traits = remember(avatarId) { botTraits(avatarId) }
    val tile = if (desktop) 46.dp else 55.dp
    ChoiceGrid(BotShape.entries.size, selected = look.shape?.ordinal ?: -1, columns = if (desktop) 9 else 6, gap = 4.dp, blank = tile) { index ->
        val shape = BotShape.entries[index]
        ShapeTile(BotDrawing(traits, shape, look.body), avatarId, stringResource(shape.label), shape == look.shape) { onShape(shape) }
    }
}

@Composable
private fun ShapeTile(drawing: BotDrawing, avatarId: String, name: String, selected: Boolean, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val fill by animateColorAsState(if (selected) colors.secondary else Color.Transparent, tween(Nadi2Motion.COLOR_MS))
    val ring by animateColorAsState(if (selected) colors.foreground else Color.Transparent, tween(Nadi2Motion.COLOR_MS))
    val outline = RoundedCornerShape(if (desktop) 10.dp else 12.dp)
    Box(
        Modifier
            .size(if (desktop) 46.dp else 55.dp)
            .clip(outline)
            .background(fill)
            .border(1.5.dp, ring, outline)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        BotFigure(drawing, avatarId, if (desktop) 36.dp else 44.dp, BotState.REST)
    }
}

/**
 * The colours on offer and, last, one of your own. A colour that is not on offer, such as one a bot
 * has from before, is that last one.
 */
@Composable
internal fun ColorChoices(value: String, avatarId: String, logo: Boolean, onColor: (String) -> Unit) {
    val desktop = Nadi2Theme.isDesktop
    val own = botLook(value, avatarId, logo).body
    val chosen = BotColor.entries.firstOrNull { it.hex.equals(lookColor(value), ignoreCase = true) }
    var picking by remember { mutableStateOf(false) }
    ChoiceGrid(BotColor.entries.size + 1, selected = chosen?.ordinal ?: BotColor.entries.size, columns = if (desktop) 9 else 6, gap = 6.dp, blank = swatchSize + 8.dp) { index ->
        val color = BotColor.entries.getOrNull(index)
        if (color != null) {
            Swatch(stringResource(color.label), color == chosen, onClick = { onColor(color.hex) }) {
                val fill = tokenColor(color.hex)
                Box(Modifier.size(swatchSize).clip(CircleShape).background(fill).then(if (contrastRatio(fill, Nadi2Theme.colors.dialog) < 1.35) Modifier.hairline(Nadi2Theme.colors.input, CircleShape) else Modifier))
            }
        } else {
            Box {
                Swatch(stringResource(Res.string.bot_colour_custom), selected = chosen == null, onClick = { picking = true }) { OwnColor(own.takeIf { chosen == null }) }
                if (picking && desktop) ColorPopover(hexOf(own), onColor) { picking = false }
            }
        }
    }
    if (picking && !desktop) ColorSheet({ lookWithColor(value, it) }, hexOf(own), avatarId, onColor) { picking = false }
}

private val swatchSize: Dp @Composable get() = if (Nadi2Theme.isDesktop) 28.dp else 36.dp

/** A swatch, ringed when chosen. At least 44 points on touch. */
@Composable
private fun Swatch(name: String, selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    val ring by animateColorAsState(if (selected) Nadi2Theme.colors.foreground else Color.Transparent, tween(Nadi2Motion.COLOR_MS))
    Box(
        Modifier
            .size(swatchSize + 8.dp)
            .clip(CircleShape)
            .border(2.dp, ring, CircleShape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** The rainbow that opens the picker: with a plus, or around [color] once the bot has one of its own. */
@Composable
private fun OwnColor(color: Color?) {
    Box(Modifier.size(swatchSize).clip(CircleShape).background(Brush.sweepGradient(OWN_RAINBOW)), contentAlignment = Alignment.Center) {
        Box(Modifier.size(swatchSize * 0.62f).clip(CircleShape).background(color ?: Color.White), contentAlignment = Alignment.Center) {
            if (color == null) Nadi2Icon(Nadi2Icons.Plus, swatchSize * 0.36f, Color.Black)
        }
    }
}

/** The bots' own colours once around. */
private val OWN_RAINBOW = listOf(BotColor.HONEY, BotColor.LEAF, BotColor.SKY, BotColor.GRAPE, BotColor.BUBBLEGUM, BotColor.CHERRY, BotColor.HONEY).map { tokenColor(it.hex) }

/**
 * Things to choose one of, in rows over the whole width. For the Tab key they are one thing, and the
 * arrow keys go from one to the next each way, starting at the [selected] one.
 */
@Composable
private fun ChoiceGrid(count: Int, selected: Int, columns: Int, gap: Dp, blank: Dp, choice: @Composable (Int) -> Unit) {
    val focus = remember(count) { List(count) { FocusRequester() } }
    var current by remember(selected) { mutableIntStateOf(selected.coerceAtLeast(0)) }
    Column(
        Modifier.fillMaxWidth().selectableGroup().onPreviewKeyEvent { event ->
            val to = current + when (event.key) {
                Key.DirectionLeft -> -1
                Key.DirectionRight -> 1
                Key.DirectionUp -> -columns
                Key.DirectionDown -> columns
                else -> return@onPreviewKeyEvent false
            }
            if (event.type == KeyEventType.KeyDown && to in 0 until count) {
                current = to
                focus[to].requestFocus()
            }
            true
        },
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        for (start in 0 until count step columns) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                for (index in start until start + columns) {
                    if (index < count) Box(Modifier.focusRequester(focus[index]).focusProperties { canFocus = index == current }) { choice(index) } else Spacer(Modifier.size(blank))
                }
            }
        }
    }
}
