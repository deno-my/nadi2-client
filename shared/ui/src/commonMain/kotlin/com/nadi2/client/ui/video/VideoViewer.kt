package com.nadi2.client.ui.video

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.ui.components.LocalWindowChrome
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.files.openFileName
import com.nadi2.client.ui.files.DarkSystemBars
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.files.rememberFileActions
import com.nadi2.client.ui.files.saveNotice
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.files_open_failed
import com.nadi2.client.ui.resources.video_failed
import com.nadi2.client.ui.resources.video_full
import com.nadi2.client.ui.resources.video_mute
import com.nadi2.client.ui.resources.video_pause
import com.nadi2.client.ui.resources.video_playing
import com.nadi2.client.ui.resources.video_small
import com.nadi2.client.ui.resources.video_speed
import com.nadi2.client.ui.resources.video_time
import com.nadi2.client.ui.resources.video_unmute
import com.nadi2.client.ui.resources.viewer_close
import com.nadi2.client.ui.resources.picture_download
import com.nadi2.client.ui.resources.viewer_share
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** Draws [host]'s video when one is open. */
@Composable
fun VideoLayer(host: VideoHost) {
    val request = host.request ?: return
    VideoViewer(request, onClose = host::close)
}

/** The video over the whole window: read to this device first, then played. */
@Composable
private fun VideoViewer(request: VideoRequest, onClose: () -> Unit) {
    val files = LocalChatFiles.current
    var path by remember(request) { mutableStateOf<String?>(null) }
    var player by remember(request) { mutableStateOf<VideoPlayer?>(null) }
    var failed by remember(request) { mutableStateOf(false) }
    val name = openFileName(request.file.name, request.file.mimeType, fallback = "video")
    LaunchedEffect(request) {
        when (val result = files?.path(request.file.artifactId, request.source)) {
            is Nadi2Result.Success -> {
                path = result.value
                player = videoPlayer(result.value, name).also { it.play() }
            }
            else -> failed = true
        }
    }
    DisposableEffect(player) {
        val mine = player
        onDispose { mine?.close() }
    }
    val actions = rememberFileActions()
    val scope = rememberCoroutineScope()
    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(notice) {
        if (notice != null) delay(3_500)
        notice = null
    }
    VideoStage(
        name = request.file.name,
        player = player,
        failed = if (failed) stringResource(Res.string.files_open_failed, request.file.name) else null,
        notice = notice,
        onSave = path?.let { p -> { actions.save(p, name, picture = false) { result -> scope.launch { notice = saveNotice(result, request.file.name) } } } },
        onShare = path?.takeIf { actions.canShare }?.let { p -> { anchor -> actions.share(p, name, anchor) } },
        onClose = onClose,
    )
}

/** The player's look and its controls, whatever plays the video. [player] is null while the video is read. */
@Composable
internal fun VideoStage(
    name: String,
    player: VideoPlayer?,
    failed: String?,
    notice: String?,
    onSave: (() -> Unit)?,
    onShare: ((Rect?) -> Unit)?,
    onClose: () -> Unit,
) {
    val desktop = Nadi2Theme.isDesktop
    val focus = remember { FocusRequester() }
    var full by remember { mutableStateOf(false) }
    val clock = rememberVideoClock(player)
    // At full screen the controls go while the video plays and the pointer rests.
    var touched by remember { mutableIntStateOf(0) }
    var controls by remember { mutableStateOf(true) }
    LaunchedEffect(touched, full, clock.playing) {
        controls = true
        if (!full || !clock.playing) return@LaunchedEffect
        delay(CONTROLS_STAY_MS)
        controls = false
    }
    fun toggle() = if (clock.playing) player?.pause() else {
        if (clock.duration > 0 && clock.position >= clock.duration - END_MS) player?.seek(0)
        player?.play()
    }
    // Full screen swaps the pressed button away and the focus with it; the keys still work after.
    LaunchedEffect(full) { runCatching { focus.requestFocus() } }
    DarkSystemBars()
    if (full) WholeScreen(wide = clock.aspect > 1f)
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(if (desktop && !full) Color.Black.copy(alpha = 0.86f) else Color.Black)
            .semantics { paneTitle = name }
            // Nothing under the player hears the pointer.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        touched++
                    }
                }
            }
            .focusRequester(focus)
            .focusable()
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.Escape -> if (full) full = false else onClose()
                    Key.Spacebar -> toggle()
                    Key.DirectionLeft -> player?.seek((clock.position - SKIP_MS).coerceAtLeast(0))
                    Key.DirectionRight -> player?.seek((clock.position + SKIP_MS).coerceAtMost(clock.duration))
                    else -> return@onKeyEvent false
                }
                touched++
                true
            },
    ) {
        val sides = if (!desktop || full) 0.dp else (maxWidth * 0.11f).coerceIn(24.dp, 140.dp)
        val bar: @Composable (Modifier) -> Unit = { modifier ->
            VideoControls(player, clock, full, modifier, onToggle = ::toggle, onFull = { full = !full })
        }
        val picture: @Composable (Modifier) -> Unit = { modifier ->
            Box(modifier, contentAlignment = Alignment.Center) {
                val wrong = failed ?: if (clock.failed) stringResource(Res.string.video_failed) else null
                when {
                    wrong != null -> Text(wrong, color = Color.White, style = Nadi2Theme.type.body)
                    player == null || clock.aspect <= 0f -> CircularProgressIndicator(Modifier.size(28.dp), color = Color.White, strokeWidth = 2.dp)
                }
                if (player != null && wrong == null) {
                    player.Picture(
                        (if (clock.aspect > 0f) Modifier.aspectRatio(clock.aspect) else Modifier.size(1.dp))
                            .clip(RoundedCornerShape(if (desktop && !full) 8.dp else 0.dp))
                            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = ::toggle),
                    )
                }
            }
        }
        if (full) {
            picture(Modifier.fillMaxSize())
            if (controls) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))))
                        .then(if (desktop) Modifier.padding(start = 40.dp, end = 40.dp, top = 70.dp, bottom = 28.dp) else Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(start = 16.dp, end = 16.dp, top = 50.dp, bottom = 12.dp)),
                ) { bar(Modifier) }
            }
        } else {
            Column(Modifier.fillMaxSize().then(if (desktop) Modifier else Modifier.windowInsetsPadding(WindowInsets.safeDrawing))) {
                VideoHeader(name, onSave, onShare, onClose)
                picture(Modifier.weight(1f).fillMaxWidth().padding(horizontal = sides).padding(top = if (desktop) 32.dp else 0.dp))
                bar(if (desktop) Modifier.padding(start = sides, end = sides, top = 36.dp, bottom = 92.dp) else Modifier.padding(start = 18.dp, end = 18.dp, bottom = 26.dp))
            }
        }
        notice?.let {
            Text(
                it, Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xE6202124)).padding(horizontal = 18.dp, vertical = 12.dp),
                color = Color.White, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium),
            )
        }
    }
}

private const val CONTROLS_STAY_MS = 2_500L
private const val SKIP_MS = 5_000L

/** Closer to the end than this, the video is over, and play starts it again. */
private const val END_MS = 120L

/** What the controls show of a player, read while it is on screen. */
private class VideoClock {
    var position by mutableLongStateOf(0L)
    var duration by mutableLongStateOf(0L)
    var playing by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var aspect by mutableStateOf(0f)
}

@Composable
private fun rememberVideoClock(player: VideoPlayer?): VideoClock {
    val clock = remember(player) { VideoClock() }
    LaunchedEffect(player) {
        if (player == null) return@LaunchedEffect
        while (true) {
            clock.position = player.positionMillis
            clock.duration = player.durationMillis
            clock.playing = player.playing
            clock.failed = player.failed
            clock.aspect = player.aspect
            delay(100)
        }
    }
    return clock
}

@Composable
private fun VideoHeader(name: String, onSave: (() -> Unit)?, onShare: ((Rect?) -> Unit)?, onClose: () -> Unit) {
    val desktop = Nadi2Theme.isDesktop
    val density = LocalDensity.current.density
    var anchor by remember { mutableStateOf<Rect?>(null) }
    Row(
        Modifier.fillMaxWidth().padding(start = if (desktop) LocalWindowChrome.current.titleBarInset + 12.dp else 14.dp, end = if (desktop) 16.dp else 14.dp, top = if (desktop) 16.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(name, Modifier.weight(1f), color = Color.White, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (onSave != null) BarButton(Nadi2Icons.Download, stringResource(Res.string.picture_download), labelled = desktop, onClick = onSave)
        if (onShare != null) {
            BarButton(
                Nadi2Icons.Share, stringResource(Res.string.viewer_share), labelled = desktop,
                modifier = Modifier.onGloballyPositioned { c -> anchor = c.boundsInWindow().let { Rect(it.left / density, it.top / density, it.right / density, it.bottom / density) } },
            ) { onShare(anchor) }
        }
        BarButton(Nadi2Icons.X, stringResource(Res.string.viewer_close), labelled = false, onClick = onClose)
    }
}

@Composable
private fun BarButton(icon: ImageVector, label: String, labelled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val desktop = Nadi2Theme.isDesktop
    Row(
        modifier
            .height(if (desktop) 28.dp else 36.dp)
            .clip(RoundedCornerShape(if (desktop) 6.dp else 18.dp))
            .background(Color.White.copy(alpha = 0.14f))
            .clickable(role = Role.Button, onClick = onClick)
            .then(if (labelled) Modifier else Modifier.semantics { contentDescription = label })
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Nadi2Icon(icon, 15.dp, Color.White)
        if (labelled) Text(label, color = Color.White, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.Medium))
    }
}

@Composable
private fun VideoControls(player: VideoPlayer?, clock: VideoClock, full: Boolean, modifier: Modifier, onToggle: () -> Unit, onFull: () -> Unit) {
    val desktop = Nadi2Theme.isDesktop
    val type = Nadi2Theme.type.control.copy(fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum")
    var muted by remember(player) { mutableStateOf(false) }
    var speed by remember(player) { mutableIntStateOf(0) }
    // Where the thumb is dragged to, shown until the player gets there.
    var dragged by remember(player) { mutableStateOf<Long?>(null) }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (desktop) 6.dp else 4.dp)) {
        Glyph(stringResource(if (clock.playing) Res.string.video_pause else Res.string.video_playing), onToggle) {
            if (clock.playing) PauseGlyph(Modifier.size(16.dp)) else PlayGlyph(Modifier.size(16.dp))
        }
        Text(clock(dragged ?: clock.position), color = Color.White, style = type)
        Scrubber(
            dragged ?: clock.position, clock.duration, Modifier.weight(1f).padding(horizontal = 8.dp),
            onDrag = { dragged = it },
            onSeek = {
                player?.seek(it)
                clock.position = it
                dragged = null
            },
        )
        Text(clock(clock.duration), color = Color.White, style = type)
        Glyph(stringResource(if (muted) Res.string.video_unmute else Res.string.video_mute), { muted = !muted; player?.setMuted(muted) }) {
            Nadi2Icon(if (muted) Nadi2Icons.VolumeOff else Nadi2Icons.Volume, 19.dp, Color.White)
        }
        if (desktop) {
            val (_, label) = SPEEDS[speed]
            Glyph(stringResource(Res.string.video_speed, label), { speed = (speed + 1) % SPEEDS.size; player?.setSpeed(SPEEDS[speed].first) }) {
                Text(label, color = Color.White, style = type, maxLines = 1, softWrap = false)
            }
        }
        Glyph(stringResource(if (full) Res.string.video_small else Res.string.video_full), onFull) {
            Nadi2Icon(if (full) Nadi2Icons.Minimize else Nadi2Icons.Maximize, 18.dp, Color.White)
        }
    }
}

/** A control drawn bare on the picture, with room to press. */
@Composable
private fun Glyph(label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(if (Nadi2Theme.isDesktop) 32.dp else 40.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun Scrubber(position: Long, duration: Long, modifier: Modifier, onDrag: (Long) -> Unit, onSeek: (Long) -> Unit) {
    val part = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val label = stringResource(Res.string.video_time)
    val said = "${clock(position)} / ${clock(duration)}"
    Canvas(
        modifier
            .height(28.dp)
            .semantics {
                contentDescription = label
                stateDescription = said
                progressBarRangeInfo = ProgressBarRangeInfo(part, 0f..1f)
                setProgress {
                    onSeek((it.coerceIn(0f, 1f) * duration).toLong())
                    true
                }
            }
            .pointerInput(duration) {
                if (duration <= 0) return@pointerInput
                fun at(x: Float) = ((x / size.width).coerceIn(0f, 1f) * duration).toLong()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    var to = at(down.position.x)
                    onDrag(to)
                    horizontalDrag(down.id) {
                        it.consume()
                        to = at(it.position.x)
                        onDrag(to)
                    }
                    onSeek(to)
                }
            },
    ) {
        val track = 4.dp.toPx()
        val top = (size.height - track) / 2
        val round = CornerRadius(track / 2)
        drawRoundRect(Color.White.copy(alpha = 0.3f), Offset(0f, top), Size(size.width, track), round)
        drawRoundRect(Color.White, Offset(0f, top), Size(size.width * part, track), round)
        drawCircle(Color.White, 6.dp.toPx(), Offset(size.width * part, size.height / 2))
    }
}

/** The filled play triangle, its corners a little round. */
@Composable
internal fun PlayGlyph(modifier: Modifier) = Canvas(modifier) {
    val soft = size.width * 0.14f
    val path = Path().apply {
        moveTo(size.width * 0.18f + soft / 2, soft)
        lineTo(size.width - soft, size.height / 2)
        lineTo(size.width * 0.18f + soft / 2, size.height - soft)
        close()
    }
    drawPath(path, Color.White)
    drawPath(path, Color.White, style = Stroke(soft, join = StrokeJoin.Round))
}

@Composable
private fun PauseGlyph(modifier: Modifier) = Canvas(modifier) {
    val bar = Size(size.width * 0.34f, size.height)
    val round = CornerRadius(size.width * 0.1f)
    drawRoundRect(Color.White, Offset(size.width * 0.05f, 0f), bar, round)
    drawRoundRect(Color.White, Offset(size.width * 0.61f, 0f), bar, round)
}
