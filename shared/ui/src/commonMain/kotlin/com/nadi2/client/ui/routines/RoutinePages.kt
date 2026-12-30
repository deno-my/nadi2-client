package com.nadi2.client.ui.routines

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.ui.cards.NewRoutine
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.routines_new
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** A page opened from the bot profile, in its place; Back leaves it. */
sealed interface ProfileStep {
    data object Backups : ProfileStep

    data object Routines : ProfileStep

    /** What the bot is told to do, and what other bots read about it. */
    data object Instructions : ProfileStep

    data object InstructionHistory : ProfileStep

    /** The apps the bot can use. */
    data object Apps : ProfileStep

    /** The tools the bot goes without. */
    data object Tools : ProfileStep

    /** The note open in the bot's memory, or with [own] in what it keeps for the person alone. */
    data class Memory(val own: Boolean) : ProfileStep

    /** A routine to change, or a new one when [routineId] is null; [copyOf] starts it as a copy of another, and [start] with words of its own. */
    data class Editor(val routineId: String?, val copyOf: String? = null, val start: NewRoutine? = null) : ProfileStep

    data class History(val routineId: String) : ProfileStep
}

/** The + at the top of the routine list. */
@Composable
fun RoutinesAddButton(onNew: () -> Unit) {
    val desktop = Nadi2Theme.isDesktop
    Nadi2IconButton(
        Nadi2Icons.Plus, stringResource(Res.string.routines_new), onNew,
        tint = if (desktop) Nadi2Theme.colors.mutedForeground else Nadi2Theme.colors.foreground,
        iconSize = if (desktop) 16.dp else 24.dp, square = desktop,
    )
}

/** The editor and the run history pages. */
@Composable
fun RoutinePages(
    viewModel: RoutinesViewModel,
    page: ProfileStep,
    botName: String,
    wide: Boolean,
    catalog: ModelCatalog,
    onClose: () -> Unit,
    onBack: () -> Unit,
    open: (ProfileStep) -> Unit,
    onOpenRun: (groupId: String?, messageId: String) -> Unit,
) {
    when (page) {
        is ProfileStep.Editor -> RoutineEditorPage(
            viewModel, page, botName, wide, catalog, onClose, onBack, open,
            history = { RunHistoryInline(viewModel, it, onOpenRun) },
            lastRun = { lastRunText(it) },
        )
        is ProfileStep.History -> RunHistoryPage(viewModel, page.routineId, wide, onClose, onBack, onOpenRun)
        else -> LaunchedEffect(page) { onBack() }
    }
}
