package com.nadi2.client.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.MenuPosition
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.SheetHeader
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.components.menuSurface
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_colour_brightness
import com.nadi2.client.ui.resources.bot_colour_code
import com.nadi2.client.ui.resources.bot_colour_code_wrong
import com.nadi2.client.ui.resources.bot_colour_custom
import com.nadi2.client.ui.resources.bot_colour_done
import com.nadi2.client.ui.resources.bot_colour_hue
import com.nadi2.client.ui.resources.bot_colour_strength
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.contrastRatio
import com.nadi2.client.ui.theme.tokenColor
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

internal const val COLOR_PICKER_TAG = "bot-color-picker"
internal const val COLOR_FIELD_TAG = "bot-color-field"

/** [text] as a colour the server takes, `#RRGGBB`, or null if it is not six digits. The `#` may be left out. */
internal fun hexColorOf(text: CharSequence): String? =
    text.trim().removePrefix("#").toString().takeIf { it.length == 6 && it.all { digit -> digit.digitToIntOrNull(16) != null && digit.code < 128 } }?.let { "#" + it.uppercase() }

/** [color] as the server saves it. */
internal fun hexOf(color: Color): String = color.run { "#" + listOf(red, green, blue).joinToString("") { (it * 255).roundToInt().toString(16).padStart(2, '0') } }.uppercase()

/** A colour as a person picks it: which hue, how strong and how bright. All go from 0 to 1. */
@Stable
internal class PickedColor(hex: String) {
    var hue by mutableFloatStateOf(0f)
        private set
    var strength by mutableFloatStateOf(0f)
        private set
    var brightness by mutableFloatStateOf(0f)
        private set

    /** What is typed in the field, which follows the picker while the person does not type. */
    val field = TextFieldState(hex)

    /** What is in the field is not a colour, and the person is done typing it. */
    var wrong by mutableStateOf(false)
        private set

    init {
        take(hex)
    }

    val color: Color get() = Color.hsv(hue * 360f % 360f, strength, brightness)
    val hex: String get() = hexOf(color)

    fun pickHue(value: Float) = pick { hue = value.coerceIn(0f, 1f) }

    fun pickShade(strength: Float, brightness: Float) = pick {
        this.strength = strength.coerceIn(0f, 1f)
        this.brightness = brightness.coerceIn(0f, 1f)
    }

    private fun pick(change: () -> Unit) {
        change()
        wrong = false
        field.setTextAndPlaceCursorAtEnd(hex)
    }

    /** Reads the field as it is typed. True once it is another colour. */
    fun readField(): Boolean {
        val typed = hexColorOf(field.text)
        // Too long or not a digit will not become right by typing on.
        val digits = field.text.trim().removePrefix("#")
        wrong = typed == null && (digits.length > 6 || digits.any { it.digitToIntOrNull(16) == null })
        if (typed == null || typed == hex) return false
        take(typed)
        return true
    }

    /** The person is done with the field. False if what is in it is not a colour. */
    fun finishField(): Boolean {
        wrong = hexColorOf(field.text) == null
        return !wrong
    }

    /** Keeps the hue of a grey and the strength of black, which have none of their own. */
    private fun take(hex: String) {
        val color = tokenColor(hex)
        val most = maxOf(color.red, color.green, color.blue)
        val range = most - minOf(color.red, color.green, color.blue)
        brightness = most
        if (most > 0f) strength = range / most
        if (range > 0f) {
            hue = when (most) {
                color.red -> ((color.green - color.blue) / range).mod(6f)
                color.green -> (color.blue - color.red) / range + 2
                else -> (color.red - color.green) / range + 4
            } / 6
        }
    }
}

/** The custom colour beside its swatch on a computer, over the form and not past its edge. The bot wears each colour as it is picked. */
@Composable
internal fun ColorPopover(start: String, onColor: (String) -> Unit, onDismiss: () -> Unit) {
    val picked = remember { PickedColor(start) }
    val position = with(LocalDensity.current) { MenuPosition(IntOffset((-157).dp.roundToPx(), 8.dp.roundToPx()), margin = 8.dp.roundToPx()) }
    Popup(popupPositionProvider = position, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        Column(
            Modifier
                .testTag(COLOR_PICKER_TAG)
                .width(254.dp)
                .menuSurface()
                .onKeyEvent { event ->
                    (event.type == KeyEventType.KeyDown && event.key == Key.Escape).also { if (it) onDismiss() }
                }
                .padding(9.dp),
        ) { ColorControls(picked, square = 130, onColor) }
    }
}

/** The custom colour in a sheet of its own on a phone. The bot in the form changes with Done. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ColorSheet(value: (String) -> String, start: String, avatarId: String, onColor: (String) -> Unit, onDismiss: () -> Unit) {
    val picked = remember { PickedColor(start) }
    Nadi2BottomSheet(onDismiss) {
        ColorSheetContent(picked, value, avatarId, onDismiss) {
            onColor(picked.hex)
            onDismiss()
        }
    }
}

@Composable
internal fun ColorSheetContent(picked: PickedColor, value: (String) -> String, avatarId: String, onCancel: () -> Unit, onDone: () -> Unit) {
    val colors = Nadi2Theme.colors
    Column(Modifier.testTag(COLOR_PICKER_TAG).fillMaxWidth().imePadding()) {
        SheetHeader(stringResource(Res.string.bot_colour_custom), onCancel) {
            SheetAction(stringResource(Res.string.bot_colour_done), enabled = true) { if (picked.finishField()) onDone() }
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = Nadi2Spacing.lg, bottom = Nadi2Spacing.xl).navigationBarsPadding()) {
            BotAvatar(value(picked.hex), avatarId, 84.dp, Modifier.align(Alignment.CenterHorizontally))
            Box(Modifier.height(Nadi2Spacing.lg))
            ColorControls(picked, square = 190) {}
        }
    }
}

@Composable
private fun ColorControls(picked: PickedColor, square: Int, onColor: (String) -> Unit) {
    val desktop = Nadi2Theme.isDesktop
    val told by rememberUpdatedState(onColor)
    ShadeSquare(picked, Modifier.fillMaxWidth().height(square.dp)) { told(picked.hex) }
    HueBar(picked, Modifier.padding(top = if (desktop) 14.dp else 0.dp).fillMaxWidth().height(if (desktop) 14.dp else 44.dp)) { told(picked.hex) }
    Row(Modifier.padding(top = if (desktop) 14.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        val shape = RoundedCornerShape(8.dp)
        Box(Modifier.size(34.dp).clip(shape).background(picked.color).then(if (contrastRatio(picked.color, Nadi2Theme.colors.dialog) < 1.3) Modifier.hairline(Nadi2Theme.colors.input, shape) else Modifier))
        LaunchedEffect(picked) { snapshotFlow { picked.field.text.toString() }.collect { if (picked.readField()) told(picked.hex) } }
        var typing by remember { mutableStateOf(false) }
        Nadi2TextField(
            picked.field,
            "#17A398",
            Modifier.weight(1f).testTag(COLOR_FIELD_TAG).onFocusChanged {
                if (typing && !it.hasFocus) picked.finishField()
                typing = it.hasFocus
            },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
            label = stringResource(Res.string.bot_colour_code),
            onKeyboardAction = { close -> if (picked.finishField()) close() },
        )
    }
    if (picked.wrong) {
        Text(
            stringResource(Res.string.bot_colour_code_wrong),
            Modifier.padding(top = Nadi2Spacing.sm).semantics { liveRegion = LiveRegionMode.Polite },
            color = Nadi2Theme.colors.destructive,
            style = Nadi2Theme.type.caption,
        )
    }
}

/** How strong the colour is from left to right, and how bright from bottom to top. The arrow keys move it too. */
@Composable
private fun ShadeSquare(picked: PickedColor, modifier: Modifier, onPick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ring = Nadi2Theme.colors.foreground
    fun move(strength: Float, brightness: Float) {
        picked.pickShade(strength, brightness)
        onPick()
    }
    Box(
        modifier
            .pickedByFinger { move(it.x, 1 - it.y) }
            .onArrows { x, y -> move(picked.strength + x, picked.brightness + y) }
            .focusable(interactionSource = interaction),
    ) {
        Canvas(Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp))) {
            drawRect(Brush.horizontalGradient(listOf(Color.White, Color.hsv(picked.hue * 360f % 360f, 1f, 1f))))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
        }
        Canvas(Modifier.fillMaxSize()) { thumb(Offset(picked.strength * size.width, (1 - picked.brightness) * size.height), picked.color, ring.takeIf { focused }) }
        // A screen reader moves one thing at a time, so for it the square is two sliders.
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight().slider(stringResource(Res.string.bot_colour_strength), picked.strength) { move(it, picked.brightness) })
            Box(Modifier.weight(1f).fillMaxHeight().slider(stringResource(Res.string.bot_colour_brightness), picked.brightness) { move(picked.strength, it) })
        }
    }
}

@Composable
private fun HueBar(picked: PickedColor, modifier: Modifier, onPick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ring = Nadi2Theme.colors.foreground
    fun move(hue: Float) {
        picked.pickHue(hue)
        onPick()
    }
    Canvas(
        modifier
            .slider(stringResource(Res.string.bot_colour_hue), picked.hue) { move(it) }
            .pickedByFinger { move(it.x) }
            .onArrows { x, y -> move(picked.hue + (if (x != 0f) x else y)) }
            .focusable(interactionSource = interaction),
    ) {
        val thick = 14.dp.toPx()
        drawRoundRect(Rainbow, Offset(0f, (size.height - thick) / 2), size.copy(height = thick), CornerRadius(thick / 2))
        val edge = THUMB.toPx() / 2
        thumb(Offset((picked.hue * size.width).coerceIn(edge, size.width - edge), size.height / 2), Color.hsv(picked.hue * 360f % 360f, 1f, 1f), ring.takeIf { focused })
    }
}

/** The hues once around, from red to red. */
internal val RainbowColors = List(7) { Color.hsv(it * 60f % 360f, 1f, 1f) }
private val Rainbow = Brush.horizontalGradient(RainbowColors)
private val THUMB = 20.dp

private fun DrawScope.thumb(at: Offset, color: Color, ring: Color?) {
    val radius = THUMB.toPx() / 2
    if (ring != null) drawCircle(ring, radius + 3.dp.toPx(), at, style = Stroke(2.dp.toPx()))
    drawCircle(Color.Black.copy(alpha = 0.25f), radius + 0.75.dp.toPx(), at)
    drawCircle(Color.White, radius, at)
    drawCircle(color, radius - 3.dp.toPx(), at)
}

/** Tells where a press or a drag is, from 0 to 1 each way. A sheet or a list around it stays where it is. */
private fun Modifier.pickedByFinger(onPlace: (Offset) -> Unit): Modifier = pointerInput(Unit) {
    fun tell(at: Offset) = onPlace(Offset((at.x / size.width).coerceIn(0f, 1f), (at.y / size.height).coerceIn(0f, 1f)))
    awaitEachGesture {
        val down = awaitFirstDown()
        down.consume()
        tell(down.position)
        drag(down.id) {
            it.consume()
            tell(it.position)
        }
    }
}

/** The arrow keys, as how far to go right and up. */
private fun Modifier.onArrows(onMove: (Float, Float) -> Unit): Modifier = onKeyEvent { event ->
    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
    when (event.key) {
        Key.DirectionLeft -> onMove(-STEP, 0f)
        Key.DirectionRight -> onMove(STEP, 0f)
        Key.DirectionUp -> onMove(0f, STEP)
        Key.DirectionDown -> onMove(0f, -STEP)
        else -> return@onKeyEvent false
    }
    true
}

private const val STEP = 0.02f

private fun Modifier.slider(name: String, value: Float, onValue: (Float) -> Unit): Modifier = semantics {
    contentDescription = name
    stateDescription = "${(value * 100).roundToInt()}%"
    progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
    setProgress {
        onValue(it)
        true
    }
}
