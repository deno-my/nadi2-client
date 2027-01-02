package com.nadi2.client.ui.files

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.artifacts.Artifact
import com.nadi2.client.data.thread.FileSource
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.artifacts.ArtifactBody
import com.nadi2.client.ui.artifacts.ArtifactNotice
import com.nadi2.client.ui.artifacts.rememberArtifactCommands
import com.nadi2.client.ui.artifacts.rememberArtifactView
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.pages.LocalOpenPage
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.artifact_copy_text
import com.nadi2.client.ui.resources.artifact_download
import com.nadi2.client.ui.resources.artifact_open_in
import com.nadi2.client.ui.resources.common_close
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** The widest a line of the preview gets, with its edges. */
private val TextWidth = 784.dp

/** A Markdown or text [file] of the chat [source], over that chat: the preview the Artifacts page has, where a table of a chat shows. */
@Composable
internal fun TextFileViewer(file: MessagePart.File, source: FileSource, onClose: () -> Unit) {
    // A page shows in the chat, which the file lies over.
    val openAndClose: ((String, String) -> Unit)? = LocalOpenPage.current?.let { open -> { id, title -> onClose(); open(id, title) } }
    CompositionLocalProvider(LocalOpenPage provides openAndClose) {
        FileLayer(TextWidth, onClose) { Content(file, source, onClose, it.fillMaxHeight()) }
    }
}

@Composable
private fun Content(file: MessagePart.File, source: FileSource, onClose: () -> Unit, modifier: Modifier) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val tint = colors.mutedForeground
    var notice by remember { mutableStateOf<String?>(null) }
    val view = rememberArtifactView(remember(file) { Artifact(file.artifactId, name = file.name, mimeType = file.mimeType, size = file.size ?: 0) }, source)
    val commands = rememberArtifactCommands(view) { notice = it }
    Box(modifier, contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.fillMaxHeight()) {
            Row(
                Modifier.fillMaxWidth().padding(start = if (desktop) Nadi2Spacing.xl else 20.dp, end = Nadi2Spacing.lg, top = if (desktop) Nadi2Spacing.md else 0.dp, bottom = Nadi2Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f).padding(end = Nadi2Spacing.sm)) { FileTitle(file.name) }
                if (commands.canCopy) Nadi2IconButton(Nadi2Icons.Copy, stringResource(Res.string.artifact_copy_text), commands::copy, tint = tint, square = true)
                Nadi2IconButton(Nadi2Icons.Download, stringResource(Res.string.artifact_download), commands::save, tint = tint, square = true, enabled = commands.ready)
                Nadi2IconButton(Nadi2Icons.ArrowUpRight, stringResource(Res.string.artifact_open_in), commands::openElsewhere, tint = tint, square = true, enabled = commands.ready)
                Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.common_close), onClose, tint = tint, square = true)
            }
            HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.border)
            ArtifactBody(view, commands, Modifier.weight(1f).fillMaxWidth())
        }
        ArtifactNotice(notice, { notice = null }, Modifier.padding(bottom = 28.dp))
    }
}
