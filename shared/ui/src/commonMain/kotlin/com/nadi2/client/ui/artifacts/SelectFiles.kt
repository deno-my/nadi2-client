package com.nadi2.client.ui.artifacts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.artifacts.Artifact
import com.nadi2.client.data.artifacts.ArtifactsApi
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.files_delete_text
import com.nadi2.client.ui.resources.files_delete_title
import com.nadi2.client.ui.resources.files_select_all
import com.nadi2.client.ui.resources.files_select_delete
import com.nadi2.client.ui.resources.files_select_none
import com.nadi2.client.ui.resources.files_select_too_many
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The files being selected on a computer's Artifacts page, to delete them together. */
@Stable
internal class FilePicking {
    /** The ids selected; null while nothing is being selected. */
    var picked: Set<String>? by mutableStateOf(null)
        private set

    val on: Boolean get() = picked != null

    fun start() {
        picked = emptySet()
    }

    fun end() {
        picked = null
    }

    fun toggle(id: String) {
        picked = picked?.let { if (id in it) it - id else it + id }
    }

    /** Selects [ids], or none when they all are. */
    fun toggleAll(ids: Set<String>) {
        picked = if (ids.all { it in picked.orEmpty() }) emptySet() else ids
    }

    /** What Delete takes: only files that show, as the others cannot be checked by eye. */
    fun among(shown: List<Artifact>): Set<String> = shown.filter { it.canRemove && it.id in picked.orEmpty() }.mapTo(LinkedHashSet()) { it.id }
}

/** Over the list while files are selected: all or none of them, and Delete, which asks first. */
@Composable
internal fun FilePickBar(viewModel: ArtifactsViewModel, picking: FilePicking, shown: List<Artifact>) {
    val all = shown.filter { it.canRemove }.mapTo(LinkedHashSet()) { it.id }
    val picked = picking.among(shown)
    val tooMany = picked.size > ArtifactsApi.MAX_REMOVED
    var asking by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(start = 6.dp, end = Nadi2Spacing.md, bottom = Nadi2Spacing.sm)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Nadi2Button(
                stringResource(if (all.isNotEmpty() && picked.size == all.size) Res.string.files_select_none else Res.string.files_select_all), { picking.toggleAll(all) },
                variant = ButtonVariant.GHOST, size = ButtonSize.SMALL, enabled = all.isNotEmpty() && !deleting,
            )
            Nadi2Button(
                stringResource(Res.string.files_select_delete), { asking = true },
                variant = ButtonVariant.DESTRUCTIVE, size = ButtonSize.SMALL, icon = Nadi2Icons.Trash2, enabled = picked.isNotEmpty() && !tooMany && !deleting,
            )
        }
        if (tooMany) Text(
            stringResource(Res.string.files_select_too_many, ArtifactsApi.MAX_REMOVED),
            Modifier.padding(start = 6.dp, top = Nadi2Spacing.xs).semantics { liveRegion = LiveRegionMode.Polite },
            color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption,
        )
    }
    if (asking) ConfirmDialog(
        title = pluralStringResource(Res.plurals.files_delete_title, picked.size, picked.size),
        message = pluralStringResource(Res.plurals.files_delete_text, picked.size),
        confirmLabel = stringResource(Res.string.files_select_delete),
        onConfirm = {
            asking = false
            deleting = true
            viewModel.removeMany(picked) { gone ->
                deleting = false
                if (gone) picking.end()
            }
        },
        onDismiss = { asking = false },
        destructive = true,
    )
}
