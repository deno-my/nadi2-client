package com.nadi2.client.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.said
import com.nadi2.client.data.apps.BotAccess
import com.nadi2.client.data.apps.LibrarySkill
import com.nadi2.client.data.apps.SkillDocument
import com.nadi2.client.data.apps.SkillImport
import com.nadi2.client.data.apps.SkillsApi
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.LabelledField
import com.nadi2.client.ui.LinkText
import com.nadi2.client.ui.MarkdownContent
import com.nadi2.client.ui.ProviderField
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.CheckRow
import com.nadi2.client.ui.components.Chip
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.monoField
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.app_save
import com.nadi2.client.ui.resources.apps_try_again
import com.nadi2.client.ui.resources.skill_add
import com.nadi2.client.ui.resources.skill_added
import com.nadi2.client.ui.resources.skill_built_in
import com.nadi2.client.ui.resources.skill_empty
import com.nadi2.client.ui.resources.skill_files
import com.nadi2.client.ui.resources.skill_import
import com.nadi2.client.ui.resources.skill_imported
import com.nadi2.client.ui.resources.skill_install_shared
import com.nadi2.client.ui.resources.skill_load_failed
import com.nadi2.client.ui.resources.skill_new
import com.nadi2.client.ui.resources.skill_no_description
import com.nadi2.client.ui.resources.skill_not_added
import com.nadi2.client.ui.resources.skill_preview
import com.nadi2.client.ui.resources.skill_remove
import com.nadi2.client.ui.resources.skill_remove_action
import com.nadi2.client.ui.resources.skill_remove_also
import com.nadi2.client.ui.resources.skill_remove_everywhere
import com.nadi2.client.ui.resources.skill_remove_text
import com.nadi2.client.ui.resources.skill_remove_title
import com.nadi2.client.ui.resources.skill_repo
import com.nadi2.client.ui.resources.skill_share
import com.nadi2.client.ui.resources.skill_source
import com.nadi2.client.ui.resources.skill_view_source
import com.nadi2.client.ui.resources.skill_yours
import com.nadi2.client.ui.resources.skills_edit
import com.nadi2.client.ui.resources.skills_when
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** What a new skill starts from. The server reads it, so it is the same in every language. */
private const val TEMPLATE = """---
name: my-skill
description: What this skill does and when the agent should use it.
---

Steps the agent should follow.
"""

/** A skill's tile: the letters of a ready-made one, or the first two of its name. */
@Composable
internal fun SkillTile(name: String, mark: String?, size: Dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.22f)).background(Nadi2Theme.colors.muted).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        val words = name.split('-', ' ', '_').filter { it.isNotEmpty() }
        val own = (if (words.size > 1) "${words[0].first()}${words[1].first()}" else name.take(2)).uppercase()
        val type = Nadi2Theme.type
        Text(mark ?: own, color = Nadi2Theme.colors.foreground, style = (if (size > 50.dp) type.headline else type.secondary).copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
    }
}

/** What kind a skill is: its category, or whose it is. */
@Composable
internal fun skillKind(skill: SkillSubject): String = skill.category?.takeIf { it.isNotEmpty() } ?: stringResource(
    when (skill.own?.kind) {
        LibrarySkill.YOURS -> Res.string.skill_yours
        LibrarySkill.BUILT_IN -> Res.string.skill_built_in
        else -> Res.string.skill_imported
    },
)

/** The line under a skill in a list. */
@Composable
internal fun skillLine(skill: LibrarySkill): String = skill.line?.takeIf { it.isNotBlank() } ?: skill.description.trim().ifEmpty { stringResource(Res.string.skill_no_description) }

/** One skill: its bots, when they use it, where it is from and its SKILL.md. */
@Composable
internal fun ColumnScope.SkillBody(model: SkillsModel, skill: SkillSubject, bots: List<ChatRow>, header: Boolean, onClosed: () -> Unit, where: @Composable (LibrarySkill) -> Unit = {}) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    val uri = LocalUriHandler.current
    val state by model.state.collectAsState()
    val own = skill.own
    var removing by remember(own?.id) { mutableStateOf(false) }
    var writing by remember(own?.id) { mutableStateOf(false) }
    var document by remember(own?.id, skill.name) { mutableStateOf<SkillDocument?>(null) }
    var failed by remember(own?.id, skill.name) { mutableStateOf(false) }
    var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(own?.id, skill.name, tries) {
        failed = false
        when (val answer = if (own != null) model.api.document(own.id) else model.api.readyDocument(skill.name)) {
            is Nadi2Result.Success -> document = answer.value
            is Nadi2Result.Failure -> failed = true
        }
    }
    if (header) Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        SkillTile(skill.name, skill.ready?.mark ?: own?.mark, 76.dp)
        Spacer(Modifier.height(10.dp))
        Text(skill.name, Modifier.semantics { heading() }, color = colors.foreground, style = type.title, textAlign = TextAlign.Center)
        if (skill.line.isNotBlank()) Text(skill.line, color = colors.mutedForeground, style = type.secondary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Nadi2Spacing.sm))
        Chip(skillKind(skill))
    }
    if (own == null && skill.ready != null && header) AddSkillButton(model, skill, Modifier.fillMaxWidth())
    if (own != null) {
        // A new bot has every skill, so all of them having it is every bot.
        val ids = bots.map { it.id }
        val access = BotAccess(allBots = own.botIds.containsAll(ids), botIds = own.botIds)
        BotAccessSection(access, bots) { next -> model.setBots(own, if (next.allBots) ids else next.botIds) }
        where(own)
    }
    state.refused?.let { ErrorLine(it) }
    val about = own?.description.orEmpty()
    if (about.isNotBlank()) Part(stringResource(Res.string.skills_when)) { Text(about.trim(), color = colors.foreground, style = type.body) }
    (own?.source ?: skill.ready?.source)?.let { source ->
        Part(stringResource(Res.string.skill_source)) { LinkText(source.label, { runCatching { uri.openUri(source.url) } }) }
    }
    Part("SKILL.md") {
        val read = document
        when {
            read != null -> if (read.body.isBlank()) Text(stringResource(Res.string.skill_empty), color = colors.mutedForeground, style = type.secondary) else MarkdownContent(read.body)
            failed -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
                Text(stringResource(Res.string.skill_load_failed), color = colors.destructive, style = type.secondary)
                LinkText(stringResource(Res.string.apps_try_again), { tries++ })
            }
            else -> Box(Modifier.fillMaxWidth().height(80.dp)) { Spinner() }
        }
    }
    if (own != null && (own.editable || own.removable)) {
        val edit = stringResource(Res.string.skills_edit)
        val remove = stringResource(Res.string.skill_remove)
        if (desktop) Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            if (own.editable) Nadi2Button(edit, { writing = true }, variant = ButtonVariant.OUTLINE, icon = Nadi2Icons.Pencil, enabled = document != null)
            if (own.removable) Nadi2Button(remove, { removing = true }, variant = ButtonVariant.OUTLINE, icon = Nadi2Icons.Trash2, ink = colors.destructive)
        } else SettingsSection(null) {
            if (own.editable) row(edit, icon = Nadi2Icons.Pencil, onClick = { if (document != null) writing = true })
            if (own.removable) row(remove, icon = Nadi2Icons.Trash2, titleColor = colors.destructive, iconTint = colors.destructive, onClick = { removing = true })
        }
    }
    if (removing && own != null) ConfirmDialog(
        title = stringResource(if (own.everySpace) Res.string.skill_remove_everywhere else Res.string.skill_remove_title, own.name),
        message = if (own.removesAlso.isEmpty()) stringResource(Res.string.skill_remove_text) else stringResource(Res.string.skill_remove_also, own.removesAlso.joinToString(", ")),
        confirmLabel = stringResource(Res.string.skill_remove_action),
        onConfirm = {
            removing = false
            model.remove(own, onClosed)
        },
        onDismiss = { removing = false }, destructive = true,
    )
    val content = document?.content
    if (writing && own != null && content != null) WriteSkillDialog(model, own.id, content) {
        writing = false
        tries++
    }
}

@Composable
internal fun AddSkillButton(model: SkillsModel, skill: SkillSubject, modifier: Modifier = Modifier) {
    val state by model.state.collectAsState()
    val ready = skill.ready ?: return
    Nadi2Button(stringResource(Res.string.skill_add), { model.add(ready) }, modifier, icon = Nadi2Icons.Plus, pill = !Nadi2Theme.isDesktop, busy = state.busy)
}

@Composable
private fun Part(title: String, content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(title, Modifier.semantics { heading() }, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
    content()
}

/** A SKILL.md to write, or the one of the skill [id] to change. */
@Composable
internal fun WriteSkillDialog(model: SkillsModel, id: String? = null, content: String = TEMPLATE, onDismiss: () -> Unit) {
    val state by model.state.collectAsState()
    val text = rememberTextFieldState(content)
    var share by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    FormDialog(stringResource(if (id == null) Res.string.skill_new else Res.string.skills_edit), onDismiss) {
        Nadi2TextField(
            text, "", enabled = !saving, singleLine = false, minHeight = 260.dp, maxLines = 18, textStyle = monoField(), label = "SKILL.md",
            inputTransformation = InputTransformation.maxLength(SkillsApi.MAX_CONTENT),
        )
        if (id == null && state.library?.canShare == true) CheckRow(stringResource(Res.string.skill_share), share, { share = it }, enabled = !saving)
        error?.let { ErrorLine(it) }
        FormButtons(stringResource(Res.string.app_save), {
            saving = true
            scope.launch {
                error = model.save(id, text.text.toString(), share)
                saving = false
                if (error == null) onDismiss()
            }
        }, onDismiss, enabled = text.text.isNotBlank(), busy = saving)
    }
}

/** "Import from GitHub": a repo or folder, what it would add, then Add. */
@Composable
internal fun ImportSkillDialog(model: SkillsModel, onDismiss: () -> Unit) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val uri = LocalUriHandler.current
    val state by model.state.collectAsState()
    val source = rememberTextFieldState()
    var found by remember { mutableStateOf<SkillImport?>(null) }
    var share by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val typed = source.text.toString()
    // What was found is of the address it was asked for.
    LaunchedEffect(typed) {
        found = null
        error = null
    }
    val preview = {
        if (!busy && SkillsApi.isRepo(typed)) {
            busy = true
            error = null
            scope.launch {
                when (val answer = model.api.preview(typed.trim())) {
                    is Nadi2Result.Success -> found = answer.value
                    is Nadi2Result.Failure -> error = answer.error.said
                }
                busy = false
            }
        }
    }
    FormDialog(stringResource(Res.string.skill_import), onDismiss) {
        val label = stringResource(Res.string.skill_repo)
        LabelledField(label, error = error) {
            ProviderField(
                source, label, placeholder = "github.com/owner/repo#skills/name", pastes = true, mono = true, enabled = !busy, failed = error != null, focuses = true,
                inputTransformation = InputTransformation.maxLength(SkillsApi.MAX_SOURCE), onSubmit = { preview() },
            )
        }
        val shown = found
        if (shown == null) {
            FormButtons(stringResource(Res.string.skill_preview), { preview() }, onDismiss, enabled = SkillsApi.isRepo(typed), busy = busy)
            return@FormDialog
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(shown.name, color = colors.foreground, style = type.body.copy(fontWeight = FontWeight.SemiBold))
            if (shown.description.isNotBlank()) Text(shown.description, color = colors.mutedForeground, style = type.secondary)
            shown.link?.let { link -> LinkText(stringResource(Res.string.skill_view_source), { runCatching { uri.openUri(link.url) } }) }
        }
        val files = shown.skills.map { pluralStringResource(Res.plurals.skill_files, it.files, it.files) }
        if (shown.skills.isNotEmpty()) SettingsSection(null) {
            shown.skills.forEachIndexed { index, skill -> row(skill.name, subtitle = listOf(skill.description, files[index]).filter { it.isNotBlank() }.joinToString("\n")) }
        }
        if (shown.notAdded.isNotEmpty()) Text(stringResource(Res.string.skill_not_added, shown.notAdded.joinToString(", ")), color = colors.mutedForeground, style = type.caption)
        if (!shown.added && state.library?.canShare == true) CheckRow(stringResource(Res.string.skill_install_shared), share, { share = it }, enabled = !busy)
        FormButtons(stringResource(if (shown.added) Res.string.skill_added else Res.string.skill_add), {
            busy = true
            scope.launch {
                error = model.import(shown, share)
                busy = false
                if (error == null) onDismiss()
            }
        }, onDismiss, enabled = !shown.added && shown.skills.isNotEmpty(), busy = busy)
    }
}
