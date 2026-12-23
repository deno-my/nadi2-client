package com.nadi2.client.ui.spaces

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.spaces.SpaceItem
import com.nadi2.client.ui.NameQuestion
import com.nadi2.client.ui.components.CheckRow
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.dialogTitleStyle
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.home_create
import com.nadi2.client.ui.resources.home_new_space
import com.nadi2.client.ui.resources.home_new_space_body
import com.nadi2.client.ui.resources.home_space_name
import com.nadi2.client.ui.resources.spaces_continue
import com.nadi2.client.ui.resources.spaces_use_plugins
import com.nadi2.client.ui.resources.spaces_use_servers
import com.nadi2.client.ui.resources.spaces_use_skills
import com.nadi2.client.ui.resources.spaces_use_title
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.userText
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * Makes a space in the organization of the space [beside]: its name first, and then, for someone
 * with skills, plugins or MCP servers of their own, which of them it may use. [onMade] opens it.
 */
@Composable
internal fun NewSpaceQuestion(store: ChatListStore, beside: String?, onDone: () -> Unit, onMade: (String) -> Unit) {
    var choosing by remember { mutableStateOf<Pair<String, List<SpaceItem>>?>(null) }
    val made = choosing
    if (made != null) {
        SpaceItemsQuestion(made.second, { store.spaces.allow(made.first, it) }) {
            onDone()
            onMade(made.first)
        }
        return
    }
    NameQuestion(
        stringResource(Res.string.home_new_space), stringResource(Res.string.home_space_name), stringResource(Res.string.home_create), onDone,
        message = stringResource(Res.string.home_new_space_body),
        onSent = { if (choosing == null) onDone() },
    ) { name ->
        store.createSpace(name, beside).also { result ->
            val id = result.getOrNull()?.takeIf { it.isNotEmpty() } ?: return@also
            // Without any to choose from, or an answer, the space is ready.
            val items = store.spaces.items(id).getOrNull().orEmpty()
            if (items.isEmpty()) onMade(id) else choosing = id to items
        }
    }
}

/** What a new space may use. It is made already, so the question has no way back. */
@Composable
private fun SpaceItemsQuestion(items: List<SpaceItem>, save: suspend (List<SpaceItem>) -> Nadi2Result<Unit>, onSaved: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val scope = rememberCoroutineScope()
    val chosen = remember { mutableStateListOf<SpaceItem>().apply { addAll(items.filter { it.availability.allSpaces }) } }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<Nadi2Error?>(null) }
    val groups = listOf(SpaceItem.SKILL to Res.string.spaces_use_skills, SpaceItem.PLUGIN to Res.string.spaces_use_plugins, SpaceItem.MCP_SERVER to Res.string.spaces_use_servers)
        .mapNotNull { (kind, title) -> items.filter { it.kind == kind }.takeIf { it.isNotEmpty() }?.let { title to it } }
    Nadi2Dialog(onDismiss = {}) {
        DialogSurface(width = if (desktop) 380.dp else null) {
            Text(stringResource(Res.string.spaces_use_title), Modifier.semantics { heading() }, color = colors.foreground, style = dialogTitleStyle)
            Column(
                Modifier.padding(top = Nadi2Spacing.md).fillMaxWidth().heightIn(max = 340.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(if (desktop) Nadi2Spacing.md else Nadi2Spacing.lg),
            ) {
                for ((title, ofKind) in groups) Column(verticalArrangement = Arrangement.spacedBy(if (desktop) Nadi2Spacing.sm else Nadi2Spacing.md)) {
                    Text(stringResource(title), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
                    for (item in ofKind) CheckRow(item.name, item in chosen, { if (it) chosen += item else chosen -= item }, enabled = !busy)
                }
            }
            problem?.let { Text(it.userText(), Modifier.padding(top = Nadi2Spacing.sm).semantics { liveRegion = LiveRegionMode.Polite }, color = colors.destructive, style = Nadi2Theme.type.caption) }
            Spacer(Modifier.height(Nadi2Spacing.lg))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Nadi2Button(stringResource(Res.string.spaces_continue), {
                    busy = true
                    scope.launch {
                        when (val saved = save(items.filter { it in chosen })) {
                            is Nadi2Result.Success -> onSaved()
                            is Nadi2Result.Failure -> problem = saved.error
                        }
                        busy = false
                    }
                }, pill = !desktop, busy = busy, enabled = !busy)
            }
        }
    }
}
