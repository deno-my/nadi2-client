package com.nadi2.client.ui.video

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.files.rememberMedia
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.video_play
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** A larger video is read only once it is played, so a chat does not fetch it just for its poster. */
private const val POSTER_MAX_BYTES = 60_000_000L

/** A video in a chat: its first picture with a play button and its length, then its name and size. */
@Composable
fun VideoCard(file: MessagePart.File, size: String?, target: ChatTarget, onPlay: () -> Unit, modifier: Modifier = Modifier) {
    val files = LocalChatFiles.current
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val poster = rememberMedia(
        file.artifactId, files,
        cached = { files?.cachedPoster(file.artifactId) },
        load = files?.takeIf { (file.size ?: 0) <= POSTER_MAX_BYTES }?.let { { it.poster(file.artifactId, file.name, file.mimeType, target) } },
    ).value
    val label = stringResource(Res.string.video_play, file.name)
    Column(modifier.widthIn(max = if (Nadi2Theme.isDesktop) 320.dp else 300.dp).fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF1B1D20))
                .clickable(onClick = onPlay)
                .clearAndSetSemantics {
                    contentDescription = label
                    role = Role.Button
                    onClick {
                        onPlay()
                        true
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            poster?.let { Image(it.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            Box(Modifier.size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                PlayGlyph(Modifier.offset(x = 1.dp).size(18.dp))
            }
            poster?.durationMillis?.takeIf { it > 0 }?.let {
                Text(
                    clock(it),
                    Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 6.dp, vertical = 2.dp),
                    color = Color.White, style = type.caption.copy(fontWeight = FontWeight.Medium),
                )
            }
        }
        Text(file.name, Modifier.padding(top = 6.dp), color = colors.foreground, style = type.body.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (size != null) Text(size, color = colors.mutedForeground, style = type.secondary)
    }
}
