package com.nadi2.client.ui.storage

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.storage.StorageUsage
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.SettingsArea
import com.nadi2.client.ui.SettingsAreaPage
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.artifacts.rowTime
import com.nadi2.client.ui.cards.formatCount
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.detail
import com.nadi2.client.ui.formatSize
import com.nadi2.client.ui.icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.organization.Named
import com.nadi2.client.ui.organization.PartsRow
import com.nadi2.client.ui.organization.Quiet
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.credit_team_computer
import com.nadi2.client.ui.resources.settings_storage
import com.nadi2.client.ui.resources.storage_and_space
import com.nadi2.client.ui.resources.storage_artifacts
import com.nadi2.client.ui.resources.storage_bot
import com.nadi2.client.ui.resources.storage_by_bot
import com.nadi2.client.ui.resources.storage_by_bot_footer
import com.nadi2.client.ui.resources.storage_computer
import com.nadi2.client.ui.resources.storage_computer_for
import com.nadi2.client.ui.resources.storage_computer_of
import com.nadi2.client.ui.resources.storage_computer_unnamed
import com.nadi2.client.ui.resources.storage_computers
import com.nadi2.client.ui.resources.storage_computers_count
import com.nadi2.client.ui.resources.storage_computers_footer
import com.nadi2.client.ui.resources.storage_deleted_bots
import com.nadi2.client.ui.resources.storage_empty
import com.nadi2.client.ui.resources.storage_failed
import com.nadi2.client.ui.resources.storage_files
import com.nadi2.client.ui.resources.storage_files_count
import com.nadi2.client.ui.resources.storage_footer
import com.nadi2.client.ui.resources.storage_in_use
import com.nadi2.client.ui.resources.storage_largest
import com.nadi2.client.ui.resources.storage_none
import com.nadi2.client.ui.resources.storage_not_measured
import com.nadi2.client.ui.resources.storage_not_saved
import com.nadi2.client.ui.resources.storage_on_team
import com.nadi2.client.ui.resources.storage_page_image
import com.nadi2.client.ui.resources.storage_page_image_unnamed
import com.nadi2.client.ui.resources.storage_people
import com.nadi2.client.ui.resources.storage_private_file
import com.nadi2.client.ui.resources.storage_saved
import com.nadi2.client.ui.resources.storage_shared
import com.nadi2.client.ui.resources.storage_split
import com.nadi2.client.ui.resources.storage_total
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

internal data class StorageState(val usage: StorageUsage? = null, val failed: Nadi2Error? = null)

/** Settings, Cloud storage: what the bots of the organization in use keep on the server. */
class StorageViewModel(
    private val read: suspend () -> Nadi2Result<StorageUsage>,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(StorageState())

    internal val state: StateFlow<StorageState> = mutableState.asStateFlow()

    fun load() {
        scope.launch {
            when (val answer = read()) {
                is Nadi2Result.Success -> mutableState.value = StorageState(answer.value)
                is Nadi2Result.Failure -> mutableState.update { it.copy(failed = answer.error) }
            }
        }
    }
}

/** For an owner or admin alone. */
class StorageArea(
    private val model: StorageViewModel,
    /** Opens the list of files; null where it is not shown. */
    private val onArtifacts: (() -> Unit)?,
    /** The colour or photo of a bot the app knows. */
    private val lookOf: (botId: String) -> String? = { null },
) : SettingsArea {
    override fun open() = model.load()

    override fun back() = false

    @Composable
    override fun pages(): List<SettingsAreaPage> = listOf(
        SettingsAreaPage("storage", stringResource(Res.string.settings_storage)) {
            val state by model.state.collectAsStateWithLifecycle()
            val usage = state.usage
            if (state.failed != null) RetryLine(stringResource(Res.string.storage_failed), model::load)
            if (usage != null) StoragePage(usage, onArtifacts, lookOf) else if (state.failed == null) Spinner()
        },
    )
}

@Composable
private fun StoragePage(usage: StorageUsage, onArtifacts: (() -> Unit)?, lookOf: (String) -> String?) {
    Total(usage)
    if (usage.bots.isNotEmpty()) ByBot(usage, lookOf)
    if (usage.computerList.isNotEmpty()) Computers(usage)
    Largest(usage, onArtifacts)
}

@Composable
private fun Total(usage: StorageUsage) = SettingsSection(null, footer = stringResource(Res.string.storage_footer)) {
    custom {
        val colors = Nadi2Theme.colors
        val desktop = Nadi2Theme.isDesktop
        val files = usage.files
        val computers = usage.computers
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(Res.string.storage_in_use, formatSize(usage.totalBytes)), color = colors.foreground, style = Nadi2Theme.type.title)
            Row(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(colors.border), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                // A share too small to see still shows that it is there.
                val least = usage.totalBytes * 0.01f
                if (files.bytes > 0) Box(Modifier.weight(files.bytes.toFloat().coerceAtLeast(least)).fillMaxHeight().background(colors.link))
                if (computers.bytes > 0) Box(Modifier.weight(computers.bytes.toFloat().coerceAtLeast(least)).fillMaxHeight().background(colors.success))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (desktop) 36.dp else 16.dp)) {
                val part = if (desktop) Modifier else Modifier.weight(1f)
                Kind(colors.link, stringResource(Res.string.storage_files), pluralStringResource(Res.plurals.storage_files_count, files.count, formatSize(files.bytes), formatCount(files.count)), part)
                Kind(colors.success, stringResource(Res.string.storage_computers), if (desktop) pluralStringResource(Res.plurals.storage_computers_count, computers.count, formatSize(computers.bytes), computers.count) else formatSize(computers.bytes), part)
            }
        }
    }
}

@Composable
private fun Kind(ink: Color, name: String, detail: String, modifier: Modifier) = Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Box(Modifier.padding(top = 5.dp).size(9.dp).clip(CircleShape).background(ink))
    Column {
        Text(name, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.secondary)
        Quiet(detail)
    }
}

private val COLUMN = 110.dp

@Composable
private fun ByBot(usage: StorageUsage, lookOf: (String) -> String?) {
    val desktop = Nadi2Theme.isDesktop
    val shares = usage.bots.any { it.computer.kind == StorageUsage.SHARED }
    SettingsSection(stringResource(Res.string.storage_by_bot), footer = stringResource(Res.string.storage_by_bot_footer).takeIf { desktop && shares }) {
        if (desktop) custom {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Quiet(stringResource(Res.string.storage_bot), Modifier.weight(1f))
                for (head in listOf(Res.string.storage_files, Res.string.storage_computer, Res.string.storage_total)) Quiet(stringResource(head), Modifier.width(COLUMN))
            }
        }
        for (kept in usage.bots) custom { BotRow(kept, kept.space.name.takeIf { usage.severalSpaces }, lookOf) }
    }
}

@Composable
private fun BotRow(kept: StorageUsage.OfBot, space: String?, lookOf: (String) -> String?) = PartsRow {
    val desktop = Nadi2Theme.isDesktop
    val colors = Nadi2Theme.colors
    val size = if (desktop) 24.dp else 34.dp
    val bot = kept.bot
    if (bot != null) BotAvatar(lookOf(bot.id), bot.id, size) else Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Nadi2Icon(if (kept.owner == StorageUsage.DELETED_BOTS) Nadi2Icons.Trash2 else Nadi2Icons.FileUp, if (desktop) 16.dp else 20.dp, colors.mutedForeground)
    }
    val name = bot?.name ?: stringResource(if (kept.owner == StorageUsage.DELETED_BOTS) Res.string.storage_deleted_bots else Res.string.storage_people)
    val files = formatSize(kept.fileBytes)
    val computer = kept.computer
    if (desktop) {
        Named(name, space, Modifier.weight(1f))
        Text(files, Modifier.width(COLUMN), color = colors.foreground, style = Nadi2Theme.type.secondary)
        val own = computer.bytes?.takeIf { computer.kind == StorageUsage.OWN }
        val said = when {
            own != null -> formatSize(own)
            computer.kind == StorageUsage.OWN -> stringResource(Res.string.storage_not_measured)
            computer.kind == StorageUsage.SHARED -> stringResource(Res.string.storage_shared)
            else -> stringResource(Res.string.storage_none)
        }
        Text(said, Modifier.width(COLUMN), color = if (own != null) colors.foreground else colors.mutedForeground, style = Nadi2Theme.type.secondary)
        Text(formatSize(kept.totalBytes), Modifier.width(COLUMN), color = colors.foreground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.SemiBold))
    } else {
        val under = when (computer.kind) {
            StorageUsage.SHARED -> stringResource(Res.string.storage_on_team)
            StorageUsage.OWN -> stringResource(Res.string.storage_split, files, computer.bytes?.let { formatSize(it) } ?: stringResource(Res.string.storage_not_measured).lowercase())
            else -> null
        }
        Named(name, if (under != null && space != null) stringResource(Res.string.storage_and_space, under, space) else under ?: space, Modifier.weight(1f))
        Text(formatSize(kept.totalBytes), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
    }
}

@Composable
private fun Computers(usage: StorageUsage) {
    val names = usage.computerList.map { computerName(it) }
    val saved = usage.computerList.map { computer ->
        val time = computer.savedAt?.let { stringResource(Res.string.storage_saved, rowTime(it).replaceFirstChar { first -> first.lowercase() }) } ?: stringResource(Res.string.storage_not_saved)
        if (usage.severalSpaces && computer.spaceName.isNotEmpty()) stringResource(Res.string.storage_and_space, time, computer.spaceName) else time
    }
    val sizes = usage.computerList.map { it.bytes?.let { bytes -> formatSize(bytes) } ?: stringResource(Res.string.storage_not_measured) }
    SettingsSection(stringResource(Res.string.storage_computers), footer = stringResource(Res.string.storage_computers_footer)) {
        for (i in usage.computerList.indices) row(names[i], icon = Nadi2Icons.HardDrive, subtitle = saved[i], trailing = SettingsTrailing.Value(sizes[i]))
    }
}

@Composable
private fun computerName(computer: StorageUsage.Computer): String {
    val bot = computer.botName
    val person = computer.personName
    return when {
        computer.scope == "team" -> stringResource(Res.string.credit_team_computer)
        bot != null && person != null -> stringResource(Res.string.storage_computer_for, bot, person)
        bot != null -> stringResource(Res.string.storage_computer_of, bot)
        else -> stringResource(Res.string.storage_computer_unnamed)
    }
}

@Composable
private fun Largest(usage: StorageUsage, onArtifacts: (() -> Unit)?) {
    val files = usage.largestFiles
    if (files.isEmpty() && onArtifacts == null) return
    val names = files.map { file ->
        when {
            file.kind == StorageUsage.PAGE_IMAGE -> file.name?.let { stringResource(Res.string.storage_page_image, it) } ?: stringResource(Res.string.storage_page_image_unnamed)
            else -> file.name ?: stringResource(Res.string.storage_private_file)
        }
    }
    val from = files.map { listOfNotNull(it.botName ?: stringResource(Res.string.storage_people), it.spaceName.takeIf { name -> usage.severalSpaces && name.isNotEmpty() }).joinToString(", ") }
    val manage = stringResource(Res.string.storage_artifacts)
    val empty = stringResource(Res.string.storage_empty)
    SettingsSection(stringResource(Res.string.storage_largest)) {
        if (files.isEmpty()) row(empty)
        for ((i, file) in files.withIndex()) row(names[i], icon = if (file.kind == StorageUsage.PAGE_IMAGE) Nadi2Icons.Image else Nadi2Icons.File, subtitle = from[i], trailing = SettingsTrailing.Value(formatSize(file.bytes)))
        if (onArtifacts != null) row(manage, icon = Nadi2Icons.Layers, trailing = SettingsTrailing.Chevron, onClick = onArtifacts)
    }
}
