package com.nadi2.client.ui.chat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nadi2.client.data.thread.MarkKey
import com.nadi2.client.data.thread.MarkPoint
import com.nadi2.client.data.thread.MarkTool
import com.nadi2.client.data.thread.PictureMark
import com.nadi2.client.data.thread.PictureMarks
import com.nadi2.client.ui.SystemBack
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.PlainTextField
import com.nadi2.client.ui.files.DarkSystemBars
import com.nadi2.client.ui.files.Held
import com.nadi2.client.ui.files.rememberMedia
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.mark_box
import com.nadi2.client.ui.resources.mark_cancel
import com.nadi2.client.ui.resources.mark_delete
import com.nadi2.client.ui.resources.mark_done
import com.nadi2.client.ui.resources.mark_draw
import com.nadi2.client.ui.resources.mark_full
import com.nadi2.client.ui.resources.mark_gets
import com.nadi2.client.ui.resources.mark_goes_with
import com.nadi2.client.ui.resources.mark_no_room
import com.nadi2.client.ui.resources.mark_not_kept
import com.nadi2.client.ui.resources.mark_not_loaded
import com.nadi2.client.ui.resources.mark_not_sent
import com.nadi2.client.ui.resources.mark_note_add
import com.nadi2.client.ui.resources.mark_note_change
import com.nadi2.client.ui.resources.mark_note_of
import com.nadi2.client.ui.resources.mark_notes
import com.nadi2.client.ui.resources.mark_picture
import com.nadi2.client.ui.resources.mark_picture_keys
import com.nadi2.client.ui.resources.mark_pin
import com.nadi2.client.ui.resources.mark_send
import com.nadi2.client.ui.resources.mark_start
import com.nadi2.client.ui.resources.mark_undo
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Why marks were not taken. */
enum class MarkProblem { NOT_SENT, NOT_KEPT, NO_ROOM }

/** One picture to mark: in the chat, where the marks are sent to [gets], or in the message box, where they wait with it. */
class MarkRequest(
    val name: String,
    /** Who reads the marks once they are sent; null while the picture waits in the message box. */
    val gets: String?,
    /** What is on it already. */
    val marks: PictureMarks = PictureMarks(),
    val cached: () -> Held<ImageBitmap>? = { null },
    val load: suspend () -> Held<ImageBitmap>?,
    /** Runs when it closes without its marks. */
    val onLeft: () -> Unit = {},
    /** Runs when its marks were taken, after it closed. */
    val onFinished: () -> Unit = {},
    /** Sends or keeps the marks; null when that worked. */
    val finish: suspend (picture: ImageBitmap, marks: PictureMarks, measurer: TextMeasurer) -> MarkProblem?,
) {
    val sends: Boolean get() = gets != null
}

/** Holds the picture being marked, if any. [MarkPictureLayer] draws it over the whole window. */
@Stable
class MarkHost {
    var request: MarkRequest? by mutableStateOf(null)
        private set

    fun open(request: MarkRequest) {
        this.request = request
    }

    internal fun close(finished: Boolean) {
        val closed = request ?: return
        request = null
        if (finished) closed.onFinished() else closed.onLeft()
    }
}

/** The window's place to mark pictures; null where there is none. */
val LocalMarkHost = staticCompositionLocalOf<MarkHost?> { null }

internal const val MARK_CANVAS_TAG = "mark-canvas"

@Composable
fun MarkPictureLayer(host: MarkHost) {
    // Sending goes on when the screen is closed, so that what was made for it can be taken back.
    val scope = rememberCoroutineScope()
    val request = host.request ?: return
    val measurer = rememberTextMeasurer()
    var busy by remember(request) { mutableStateOf(false) }
    var problem by remember(request) { mutableStateOf<MarkProblem?>(null) }
    // The picture is on a dark screen in either theme.
    Nadi2Theme(darkTheme = true, formFactor = Nadi2Theme.formFactor) {
        MarkPicture(
            request, busy, problem, measurer,
            onCancel = { host.close(finished = false) },
            onFinish = { picture, marks ->
                if (busy) picture.letGo() else {
                    busy = true
                    problem = null
                    scope.launch {
                        // Held until then, as the screen may close first.
                        val failed = try {
                            request.finish(picture.value, marks, measurer)
                        } finally {
                            picture.letGo()
                        }
                        busy = false
                        if (failed != null) problem = failed else if (host.request === request) host.close(finished = true)
                    }
                }
            },
        )
    }
}

/**
 * Marks on a picture, as in mockup 5: Draw, Box and Pin with Undo, and a note under each mark's
 * number, with a button that deletes the mark. A computer has the notes beside the picture, a phone under it, over the tools.
 */
@Composable
private fun MarkPicture(request: MarkRequest, busy: Boolean, problem: MarkProblem?, measurer: TextMeasurer, onCancel: () -> Unit, onFinish: (Held<ImageBitmap>, PictureMarks) -> Unit) {
    val desktop = Nadi2Theme.isDesktop
    var tool by remember(request) { mutableStateOf(MarkTool.DRAW) }
    var marks by remember(request) { mutableStateOf(request.marks) }
    var full by remember(request) { mutableStateOf(false) }
    // The mark whose note to write in, once it is drawn.
    var writeIn by remember(request) { mutableStateOf<MarkKey?>(null) }
    var attempt by remember(request) { mutableIntStateOf(0) }
    val loaded = rememberMedia(request, attempt, cached = request.cached, load = request.load)
    val picture = loaded.value
    val failed = loaded.failed
    val focusManager = LocalFocusManager.current
    val canvasFocus = remember { FocusRequester() }
    val undo = {
        marks = marks.undone()
        full = false
    }
    val add = { mark: PictureMark ->
        if (marks.full) full = true else {
            marks = marks.plus(mark)
            writeIn = marks.all.last().key
        }
    }
    val delete = { mark: MarkKey ->
        marks = marks.without(mark)
        full = false
        // A click focuses the button, which goes with its row. The keys need the focus on this screen.
        if (desktop) runCatching { canvasFocus.requestFocus() }
    }
    val finish: () -> Unit = { loaded.again()?.let { onFinish(it, marks) } }
    val canFinish = picture != null && !busy && (!request.sends || marks.noted)
    DarkSystemBars()
    SystemBack(enabled = true, onCancel)

    val title = stringResource(Res.string.mark_picture)
    val canvas: @Composable (Modifier) -> Unit = { modifier ->
        val shown = picture
        BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
            when {
                shown != null -> {
                    val shape = shown.width.toFloat() / shown.height
                    val size = if (maxWidth / shape <= maxHeight) Modifier.size(maxWidth, maxWidth / shape) else Modifier.size(maxHeight * shape, maxHeight)
                    MarkCanvas(shown, request.name, marks, tool, busy, measurer, add, undo, canvasFocus, size)
                }
                failed -> Text(stringResource(Res.string.mark_not_loaded), Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) { attempt++ }.padding(12.dp), color = Color.White, style = Nadi2Theme.type.body)
                else -> CircularProgressIndicator(Modifier.size(28.dp), color = Color.White.copy(alpha = 0.7f), strokeWidth = 2.5.dp)
            }
        }
    }
    val notes: @Composable () -> Unit = {
        marks.all.forEachIndexed { i, noted ->
            key(noted.key) {
                NoteField(
                    i + 1, noted.note, stringResource(if (request.sends) Res.string.mark_note_change else Res.string.mark_note_add),
                    enabled = !busy, writeNow = writeIn === noted.key, onWriting = { writeIn = null },
                    onNote = { marks = marks.withNote(noted.key, it) }, onDelete = { delete(noted.key) },
                )
            }
        }
    }
    val said = when {
        problem != null -> PROBLEMS.getValue(problem)
        full -> Res.string.mark_full
        else -> null
    }
    val cancelLabel = stringResource(Res.string.mark_cancel)
    val finishLabel = stringResource(if (request.sends) Res.string.mark_send else Res.string.mark_done)
    Box(
        Modifier
            .fillMaxSize()
            .background(if (desktop) Color(0xFF17181A) else Color.Black)
            .semantics { paneTitle = title }
            // Nothing under this screen gets a press that was meant for it.
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.Escape -> onCancel()
                    Key.Enter, Key.NumPadEnter -> if ((event.isMetaPressed || event.isCtrlPressed) && canFinish) finish() else return@onKeyEvent false
                    else -> return@onKeyEvent false
                }
                true
            },
    ) {
        if (desktop) Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().height(68.dp).padding(end = 16.dp)) {
                Text(request.name, Modifier.align(Alignment.CenterStart).padding(start = 88.dp).width(200.dp).semantics { heading() }, color = Color.White, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                MarkTools(tool, { tool = it }, !marks.isEmpty && !busy, undo, Modifier.align(Alignment.Center))
                Row(Modifier.align(Alignment.CenterEnd), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkButton(cancelLabel, main = false, onClick = onCancel)
                    DarkButton(finishLabel, main = true, enabled = canFinish, busy = busy, onClick = finish)
                }
            }
            Row(Modifier.weight(1f)) {
                canvas(Modifier.weight(1f).fillMaxHeight().padding(start = 40.dp, end = 40.dp, top = 4.dp, bottom = 32.dp))
                Column(
                    Modifier.width(320.dp).fillMaxHeight().padding(end = 16.dp, bottom = 16.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.07f)).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(stringResource(Res.string.mark_notes), Modifier.semantics { heading() }, color = Color.White, style = Nadi2Theme.type.cardTitle.copy(fontWeight = FontWeight.SemiBold))
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (marks.isEmpty) Quiet(stringResource(Res.string.mark_start))
                        notes()
                    }
                    said?.let { Problem(it) }
                    Quiet(request.gets?.let { stringResource(Res.string.mark_gets, it) } ?: stringResource(Res.string.mark_goes_with))
                }
            }
        } else Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
            Box(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp)) {
                DarkButton(cancelLabel, main = false, Modifier.align(Alignment.CenterStart), onClick = onCancel)
                Text(title, Modifier.align(Alignment.Center).semantics { heading() }, color = Color.White, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.SemiBold))
                DarkButton(finishLabel, main = true, Modifier.align(Alignment.CenterEnd), enabled = canFinish, busy = busy, onClick = {
                    focusManager.clearFocus()
                    finish()
                })
            }
            canvas(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
            Column(Modifier.fillMaxWidth().heightIn(max = 190.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                said?.let { Problem(it) }
                if (marks.isEmpty) Quiet(stringResource(Res.string.mark_start), Modifier.align(Alignment.CenterHorizontally))
                notes()
            }
            MarkTools(tool, { tool = it }, !marks.isEmpty && !busy, undo, Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp, bottom = 8.dp))
        }
    }
}

private val PROBLEMS: Map<MarkProblem, StringResource> = mapOf(
    MarkProblem.NOT_SENT to Res.string.mark_not_sent,
    MarkProblem.NOT_KEPT to Res.string.mark_not_kept,
    MarkProblem.NO_ROOM to Res.string.mark_no_room,
)

@Composable
private fun Quiet(text: String, modifier: Modifier = Modifier) = Text(text, modifier, color = Color.White.copy(alpha = 0.6f), style = Nadi2Theme.type.secondary)

@Composable
private fun Problem(text: StringResource) =
    Text(stringResource(text), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Color(0xFFFF8A80), style = Nadi2Theme.type.secondary)

/**
 * The picture, marked with a finger, a pen, the mouse, or the keyboard: the arrow keys move a
 * pointer and Return or Space puts a pin there.
 */
@Composable
private fun MarkCanvas(
    picture: ImageBitmap,
    name: String,
    marks: PictureMarks,
    tool: MarkTool,
    busy: Boolean,
    measurer: TextMeasurer,
    onMark: (PictureMark) -> Unit,
    onUndo: () -> Unit,
    focus: FocusRequester,
    modifier: Modifier,
) {
    var drawing by remember { mutableStateOf<PictureMark?>(null) }
    var pointer by remember { mutableStateOf<MarkPoint?>(null) }
    val latestTool by rememberUpdatedState(tool)
    val latestMark by rememberUpdatedState(onMark)
    val help = stringResource(Res.string.mark_picture_keys, name)
    LaunchedEffect(focus) { runCatching { focus.requestFocus() } }
    Box(
        modifier
            .focusRequester(focus)
            .testTag(MARK_CANVAS_TAG)
            .semantics { contentDescription = help }
            .onFocusChanged { if (!it.isFocused) pointer = null }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || busy) return@onKeyEvent false
                val at = pointer ?: MarkPoint(0.5f, 0.5f)
                fun move(x: Float, y: Float) {
                    pointer = if (pointer == null) at else MarkPoint((at.x + x).coerceIn(0f, 1f), (at.y + y).coerceIn(0f, 1f))
                }
                when (event.key) {
                    Key.DirectionLeft -> move(-KEY_STEP, 0f)
                    Key.DirectionRight -> move(KEY_STEP, 0f)
                    Key.DirectionUp -> move(0f, -KEY_STEP)
                    Key.DirectionDown -> move(0f, KEY_STEP)
                    Key.Enter, Key.NumPadEnter, Key.Spacebar -> if (event.isMetaPressed || event.isCtrlPressed || pointer == null) return@onKeyEvent false else latestMark(PictureMark.Pin(at))
                    Key.Z -> if (event.isMetaPressed || event.isCtrlPressed) onUndo() else return@onKeyEvent false
                    else -> return@onKeyEvent false
                }
                true
            }
            .focusable()
            .pointerInput(busy) {
                if (busy) return@pointerInput
                awaitEachGesture {
                    fun place(at: Offset) = MarkPoint.at(at.x, at.y, size.width.toFloat(), size.height.toFloat())
                    val down = awaitFirstDown()
                    down.consume()
                    pointer = null
                    drawing = PictureMark.begin(latestTool, place(down.position))
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                        if (change == null || change.isConsumed) {
                            drawing = null
                            break
                        }
                        change.consume()
                        drawing = drawing?.extended(place(change.position))
                        if (!change.pressed) {
                            drawing?.finished()?.let { latestMark(it) }
                            drawing = null
                            break
                        }
                    }
                }
            },
    ) {
        Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        Canvas(Modifier.fillMaxSize()) {
            drawMarks(marks.all.map { it.mark } + listOfNotNull(drawing), 3.dp.toPx(), 12.dp.toPx(), measurer)
            pointer?.let { at ->
                val here = Offset(at.x * size.width, at.y * size.height)
                val arm = 12.dp.toPx()
                for ((color, width) in listOf(Color.White to 4.dp, MarkRed to 2.dp)) {
                    drawLine(color, here - Offset(arm, 0f), here + Offset(arm, 0f), width.toPx())
                    drawLine(color, here - Offset(0f, arm), here + Offset(0f, arm), width.toPx())
                }
            }
        }
    }
}

/** How far an arrow key moves the pointer, as a part of the picture. */
private const val KEY_STEP = 0.05f

/** Draw, Box and Pin, and Undo beside them. */
@Composable
private fun MarkTools(tool: MarkTool, onTool: (MarkTool) -> Unit, canUndo: Boolean, onUndo: () -> Unit, modifier: Modifier = Modifier) {
    val desktop = Nadi2Theme.isDesktop
    val height = if (desktop) 36.dp else 46.dp
    val shape = RoundedCornerShape(if (desktop) 10.dp else 23.dp)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.height(height).clip(shape).background(Color.White.copy(alpha = 0.12f)).padding(3.dp).selectableGroup()) {
            for ((choice, icon, label) in TOOLS) {
                val chosen = choice == tool
                val ink = if (chosen) Color(0xFF17181A) else Color.White
                Row(
                    Modifier.fillMaxHeight().clip(RoundedCornerShape(if (desktop) 8.dp else 20.dp)).background(if (chosen) Color.White else Color.Transparent)
                        .selectable(chosen, role = Role.RadioButton) { onTool(choice) }.padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Nadi2Icon(icon, if (desktop) 16.dp else 19.dp, ink)
                    Text(stringResource(label), color = ink, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium), maxLines = 1)
                }
            }
        }
        val undo = stringResource(Res.string.mark_undo)
        Box(
            Modifier.size(height).alpha(if (canUndo) 1f else 0.4f).clip(shape).background(Color.White.copy(alpha = 0.12f)).clickable(canUndo, role = Role.Button, onClick = onUndo).semantics { contentDescription = undo },
            contentAlignment = Alignment.Center,
        ) { Nadi2Icon(Nadi2Icons.Undo2, if (desktop) 16.dp else 20.dp, Color.White) }
    }
}

private val TOOLS: List<Triple<MarkTool, ImageVector, StringResource>> = listOf(
    Triple(MarkTool.DRAW, Nadi2Icons.PenLine, Res.string.mark_draw),
    Triple(MarkTool.BOX, Nadi2Icons.Square, Res.string.mark_box),
    Triple(MarkTool.PIN, Nadi2Icons.Pin, Res.string.mark_pin),
)

@Composable
private fun DarkButton(label: String, main: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false, onClick: () -> Unit) {
    val desktop = Nadi2Theme.isDesktop
    Box(
        modifier.height(if (desktop) 32.dp else 44.dp).alpha(if (enabled || busy) 1f else 0.4f).clip(RoundedCornerShape(if (desktop) 8.dp else 22.dp))
            .background(if (main) Color.White else Color.White.copy(alpha = 0.12f)).clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = if (desktop) 14.dp else 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        val ink = if (main) Color(0xFF17181A) else Color.White
        Text(label, Modifier.alpha(if (busy) 0f else 1f), color = ink, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
        if (busy) CircularProgressIndicator(Modifier.size(16.dp), color = ink, strokeWidth = 2.dp)
    }
}

/** What the mark with [number] asks for, and the button that deletes that mark. */
@Composable
private fun NoteField(
    number: Int,
    note: String,
    placeholder: String,
    enabled: Boolean,
    writeNow: Boolean,
    onWriting: () -> Unit,
    onNote: (String) -> Unit,
    onDelete: () -> Unit,
) {
    val desktop = Nadi2Theme.isDesktop
    val state = remember { TextFieldState(note) }
    val focus = remember { FocusRequester() }
    val manager = LocalFocusManager.current
    var writing by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(onNote)
    LaunchedEffect(state) { snapshotFlow { state.text.toString() }.drop(1).collect { latest(it) } }
    LaunchedEffect(writeNow) {
        if (writeNow) {
            runCatching { focus.requestFocus() }
            onWriting()
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.padding(end = 10.dp).size(24.dp).clip(CircleShape).background(MarkRed).border(2.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) {
            Text("$number", color = Color.White, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold)
        }
        val shape = RoundedCornerShape(if (desktop) 8.dp else 12.dp)
        Box(
            Modifier.weight(1f).heightIn(min = if (desktop) 36.dp else 44.dp).clip(shape).background(Color.White.copy(alpha = 0.1f))
                .then(if (writing) Modifier.border(1.5.dp, Color.White.copy(alpha = 0.75f), shape) else Modifier).padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            PlainTextField(
                state, placeholder, Nadi2Theme.type.control, Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { writing = it.hasFocus },
                enabled = enabled, singleLine = !desktop, placeholderColor = Color.White.copy(alpha = 0.6f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), onKeyboardAction = { manager.clearFocus() },
                inputTransformation = InputTransformation.maxLength(PictureMarks.MAX_NOTE), label = "${stringResource(Res.string.mark_note_of, number)}, $placeholder", maxLines = 4,
            )
        }
        Nadi2IconButton(
            Nadi2Icons.X, stringResource(Res.string.mark_delete, number), onDelete, Modifier.padding(start = if (desktop) 4.dp else 0.dp),
            tint = Color.White.copy(alpha = 0.6f), iconSize = if (desktop) 15.dp else 18.dp, square = desktop, enabled = enabled,
        )
    }
}
