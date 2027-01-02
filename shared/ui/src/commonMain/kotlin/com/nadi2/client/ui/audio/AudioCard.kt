package com.nadi2.client.ui.audio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.voice.MicrophoneTurn
import com.nadi2.client.data.voice.MicrophoneUser
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.files.LocalChatFileHost
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.files.rememberFileActions
import com.nadi2.client.ui.files.saveNotice
import com.nadi2.client.ui.formatSize
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.audio_failed
import com.nadi2.client.ui.resources.audio_loading
import com.nadi2.client.ui.resources.audio_pause
import com.nadi2.client.ui.resources.audio_play
import com.nadi2.client.ui.resources.audio_position
import com.nadi2.client.ui.resources.audio_position_value
import com.nadi2.client.ui.resources.files_loading
import com.nadi2.client.ui.resources.files_open_failed
import com.nadi2.client.ui.resources.files_save_file
import com.nadi2.client.ui.resources.read_in_call
import com.nadi2.client.ui.resources.speech_speed_button
import com.nadi2.client.ui.speech.LocalReadAloud
import com.nadi2.client.ui.speech.LocalSpeechSpeed
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.video.LocalVideoHost
import com.nadi2.client.ui.video.clock
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

internal const val AUDIO_PLAY_TAG = "audio-play"
internal const val AUDIO_BAR_TAG = "audio-bar"
internal const val AUDIO_SPEED_TAG = "audio-speed"

/** A jump of the arrow keys on the bar. */
private const val KEY_STEP_MS = 5_000L

/** What opens a card's player: the system's, or in tests one that is silent. */
internal val LocalAudioOpener = staticCompositionLocalOf<suspend (path: String, kind: AudioKind) -> AudioPlayer?> { ::openAudio }

/**
 * A sound file in a message, played where it is: a round play button, its name, and its kind and
 * size, with a download button. Once played, a bar to drag or click, the time passed and the
 * whole, and the speed of spoken replies. Only [kind]s that [playsHere] get this card.
 */
@Composable
fun AudioCard(file: MessagePart.File, kind: AudioKind, target: ChatTarget, modifier: Modifier = Modifier) {
    val files = LocalChatFiles.current
    val host = LocalChatFileHost.current
    val readAloud by rememberUpdatedState(LocalReadAloud.current)
    val videos by rememberUpdatedState(LocalVideoHost.current)
    val speed = LocalSpeechSpeed.current
    val scope = rememberCoroutineScope()
    val inCall = stringResource(Res.string.read_in_call)
    val latestHost by rememberUpdatedState(host)
    val opener = LocalAudioOpener.current
    val clip = remember(file.artifactId, target) {
        ClipState(
            open = {
                when (val read = files?.path(file.artifactId, target)) {
                    is Nadi2Result.Success -> opener(read.value, kind)
                    else -> null
                }
            },
            scope = scope,
            speed = { speed.value },
            others = combine(
                snapshotFlow { readAloud?.messageId != null },
                snapshotFlow { videos?.request != null },
                MicrophoneTurn.device.user.map { it == MicrophoneUser.CALL || it == MicrophoneUser.DICTATION },
            ) { reading, video, microphone -> reading || video || microphone },
            mayPlay = {
                when (MicrophoneTurn.device.user.value) {
                    MicrophoneUser.CALL -> {
                        latestHost?.onNotice?.invoke(inCall)
                        false
                    }
                    // The microphone would hear it.
                    MicrophoneUser.DICTATION -> false
                    else -> {
                        readAloud?.stop()
                        true
                    }
                }
            },
        )
    }
    DisposableEffect(clip) { onDispose { clip.release() } }
    val actions = rememberFileActions()
    var saving by remember(file.artifactId) { mutableStateOf(false) }
    val download: (() -> Unit)? = if (files == null) null else {
        {
            if (!saving) {
                saving = true
                scope.launch {
                    val read = files.path(file.artifactId, target)
                    saving = false
                    when (read) {
                        is Nadi2Result.Success -> {
                            val name = files.openName(read.value, file.name, file.mimeType)
                            actions.save(read.value, name, picture = false) { result -> scope.launch { saveNotice(result, file.name)?.let { host?.onNotice?.invoke(it) } } }
                        }
                        is Nadi2Result.Failure -> host?.onNotice?.invoke(getString(Res.string.files_open_failed, file.name))
                    }
                }
            }
        }
    }
    AudioCardView(
        name = file.name,
        detail = listOfNotNull(kind.label, file.size?.let(::formatSize)).joinToString(", "),
        status = clip.status,
        started = clip.started,
        positionMillis = clip.positionMillis,
        durationMillis = clip.durationMillis,
        speedLabel = speed.label,
        saving = saving,
        onToggle = clip::toggle,
        onSeek = clip::seek,
        onSpeed = speed::next,
        onDownload = download,
        modifier = modifier,
    )
}

/** How the card looks in each state, whatever plays it. */
@Composable
internal fun AudioCardView(
    name: String,
    detail: String,
    status: ClipStatus,
    started: Boolean,
    positionMillis: Long,
    durationMillis: Long,
    speedLabel: String,
    saving: Boolean,
    onToggle: () -> Unit,
    onSeek: (Long) -> Unit,
    onSpeed: () -> Unit,
    onDownload: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val shape = RoundedCornerShape(Nadi2Radius.card)
    Row(
        modifier
            .widthIn(min = 240.dp, max = 340.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(colors.fileCard)
            .hairline(colors.border, shape)
            .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PlayButton(name, status, onToggle)
        Column(Modifier.weight(1f)) {
            Text(name, color = colors.foreground, style = type.secondary.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (started) {
                SeekBar(positionMillis, durationMillis, onSeek)
            } else if (status == ClipStatus.FAILED) {
                Text(stringResource(Res.string.audio_failed), color = colors.destructive, style = type.caption, maxLines = 2)
            } else {
                Text(detail, color = colors.mutedForeground, style = type.caption, maxLines = 1)
            }
        }
        if (started) SpeedButton(speedLabel, onSpeed)
        if (onDownload != null) {
            if (saving) {
                val loading = stringResource(Res.string.files_loading)
                Box(Modifier.size(36.dp).clearAndSetSemantics { contentDescription = loading }, contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = colors.mutedForeground, strokeWidth = 2.dp)
                }
            } else {
                Nadi2IconButton(Nadi2Icons.Download, stringResource(Res.string.files_save_file, name), onClick = onDownload, tint = colors.mutedForeground)
            }
        }
    }
}

@Composable
private fun PlayButton(name: String, status: ClipStatus, onToggle: () -> Unit) {
    val colors = Nadi2Theme.colors
    val label = when (status) {
        ClipStatus.PLAYING -> stringResource(Res.string.audio_pause, name)
        ClipStatus.LOADING -> stringResource(Res.string.audio_loading, name)
        else -> stringResource(Res.string.audio_play, name)
    }
    Box(
        Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(colors.foreground)
            .clickable(onClick = onToggle)
            .testTag(AUDIO_PLAY_TAG)
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                onClick {
                    onToggle()
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        when (status) {
            ClipStatus.LOADING -> CircularProgressIndicator(Modifier.size(18.dp), color = colors.background, strokeWidth = 2.dp)
            ClipStatus.PLAYING -> PauseMark(colors.background, Modifier.size(12.dp))
            else -> PlayMark(colors.background, Modifier.offset(x = 1.dp).size(13.dp))
        }
    }
}

/** The bar with the time passed under its start and the whole under its end. */
@Composable
private fun SeekBar(positionMillis: Long, durationMillis: Long, onSeek: (Long) -> Unit) {
    val colors = Nadi2Theme.colors
    var dragged by remember { mutableStateOf<Float?>(null) }
    val latestDuration by rememberUpdatedState(durationMillis)
    val latestSeek by rememberUpdatedState(onSeek)
    val fraction = dragged ?: if (durationMillis > 0) (positionMillis.toFloat() / durationMillis).coerceIn(0f, 1f) else 0f
    val shown = dragged?.let { (it * durationMillis).toLong() } ?: positionMillis
    val label = stringResource(Res.string.audio_position)
    val value = stringResource(Res.string.audio_position_value, clock(shown), clock(durationMillis))
    fun seekTo(to: Float) = latestSeek((to.coerceIn(0f, 1f) * latestDuration).toLong())
    Column(Modifier.fillMaxWidth()) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(if (Nadi2Theme.isDesktop) 18.dp else 24.dp)
                .testTag(AUDIO_BAR_TAG)
                .pointerInput(Unit) { detectTapGestures { seekTo(it.x / size.width) } }
                // Taken once it moves sideways, so the message does not swipe to a reply.
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragged = (it.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = {
                            dragged?.let(::seekTo)
                            dragged = null
                        },
                        onDragCancel = { dragged = null },
                    ) { change, _ ->
                        change.consume()
                        dragged = (change.position.x / size.width).coerceIn(0f, 1f)
                    }
                }
                .onKeyEvent { event ->
                    val step = when (event.key) {
                        Key.DirectionLeft -> -KEY_STEP_MS
                        Key.DirectionRight -> KEY_STEP_MS
                        else -> return@onKeyEvent false
                    }
                    if (event.type == KeyEventType.KeyDown) latestSeek((positionMillis + step).coerceIn(0, latestDuration))
                    true
                }
                .focusable()
                .clearAndSetSemantics {
                    contentDescription = label
                    stateDescription = value
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                    setProgress { seekTo(it); true }
                },
        ) {
            val track = 4.dp.toPx()
            val thumb = 6.dp.toPx()
            val middle = size.height / 2
            drawRoundRect(colors.secondary, Offset(0f, middle - track / 2), Size(size.width, track), CornerRadius(track / 2))
            drawRoundRect(colors.foreground, Offset(0f, middle - track / 2), Size(size.width * fraction, track), CornerRadius(track / 2))
            drawCircle(colors.foreground, thumb, Offset((size.width * fraction).coerceIn(thumb, size.width - thumb), middle))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(clock(shown), color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1)
            Text(clock(durationMillis), color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1)
        }
    }
}

@Composable
private fun SpeedButton(label: String, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val name = stringResource(Res.string.speech_speed_button, label)
    Box(
        Modifier
            .heightIn(min = if (Nadi2Theme.isDesktop) 28.dp else 32.dp)
            .widthIn(min = 36.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.secondary)
            .clickable(onClick = onClick)
            .testTag(AUDIO_SPEED_TAG)
            .clearAndSetSemantics {
                contentDescription = name
                role = Role.Button
                onClick {
                    onClick()
                    true
                }
            }
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = colors.foreground, style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
    }
}

/** A filled triangle with soft corners. */
@Composable
private fun PlayMark(color: Color, modifier: Modifier) = Canvas(modifier) {
    val soft = size.width * 0.14f
    val path = Path().apply {
        moveTo(size.width * 0.12f + soft / 2, soft)
        lineTo(size.width - soft, size.height / 2)
        lineTo(size.width * 0.12f + soft / 2, size.height - soft)
        close()
    }
    drawPath(path, color)
    drawPath(path, color, style = Stroke(soft, join = StrokeJoin.Round))
}

@Composable
private fun PauseMark(color: Color, modifier: Modifier) = Canvas(modifier) {
    val bar = Size(size.width * 0.32f, size.height)
    val round = CornerRadius(size.width * 0.08f)
    drawRoundRect(color, Offset(size.width * 0.08f, 0f), bar, round)
    drawRoundRect(color, Offset(size.width * 0.6f, 0f), bar, round)
}
