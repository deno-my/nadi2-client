package com.nadi2.client.ui.apps

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.apps.AppMark
import com.nadi2.client.data.apps.LibrarySkill
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.apps_load_failed_text
import com.nadi2.client.ui.resources.apps_try_again
import com.nadi2.client.ui.resources.skill_taught
import com.nadi2.client.ui.resources.skills_load_failed
import com.nadi2.client.ui.resources.skills_no_match
import com.nadi2.client.ui.resources.skills_none
import com.nadi2.client.ui.resources.skills_none_text
import com.nadi2.client.ui.resources.skills_yours
import org.jetbrains.compose.resources.stringResource

/** A skill in a list. [opens] is the page it opens, null for one a bot was taught, which its chat shows. */
internal class SkillRow(val key: String, val name: String, val line: String, val mark: String?, val added: Boolean, val opens: String?) {
    val appMark: AppMark get() = if (added) AppMark.CONNECTED else AppMark.NONE
}

internal class SkillGroup(val title: String, val rows: List<SkillRow>)

/** The groups of the Skills tab that [query] leaves, or null while a spinner, an error or "no match" shows in their place. */
@Composable
internal fun skillGroups(model: AppsViewModel, query: String): List<SkillGroup>? {
    val state by model.skills.state.collectAsState()
    val library = state.library
    if (library == null) {
        Box(Modifier.fillMaxSize()) {
            if (state.error == null) Spinner()
            else EmptyState(
                stringResource(Res.string.skills_load_failed), stringResource(Res.string.apps_load_failed_text), Modifier.align(Alignment.TopCenter).padding(top = 80.dp),
                icon = Nadi2Icons.BookOpen, actionLabel = stringResource(Res.string.apps_try_again), actionIcon = Nadi2Icons.RefreshCw, onAction = model.skills::reload,
            )
        }
        return null
    }
    val words = query.trim().lowercase().split(' ').filter { it.isNotEmpty() }
    fun List<SkillRow>.matching() = filter { row -> words.all { it in "${row.name} ${row.line}".lowercase() } }
    // A ready-made one that is added stays among the ready-made, with its check.
    val own = library.skills.filter { it.kind != LibrarySkill.READY_MADE }.map { SkillRow("own ${it.id}", it.name, skillLine(it), it.mark, added = false, opens = AppsViewModel.SKILL_PREFIX + it.id) } +
        library.taught.map { SkillRow("taught ${it.id}", it.name, stringResource(Res.string.skill_taught, it.botName), null, added = false, opens = null) }
    val groups = buildList {
        add(SkillGroup(stringResource(Res.string.skills_yours), own.matching()))
        library.ready.groupBy { it.category }.forEach { (category, skills) ->
            add(SkillGroup(category, skills.map { SkillRow("ready ${it.name}", it.name, it.line, it.mark, added = it.skillId != null, opens = AppsViewModel.READY_PREFIX + it.name) }.matching()))
        }
    }.filter { it.rows.isNotEmpty() }
    if (groups.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
            EmptyState(
                stringResource(if (words.isEmpty()) Res.string.skills_none else Res.string.skills_no_match, query.trim()), stringResource(Res.string.skills_none_text),
                Modifier.align(Alignment.TopCenter).padding(top = 60.dp), icon = if (words.isEmpty()) Nadi2Icons.BookOpen else Nadi2Icons.SearchX,
            )
        }
        return null
    }
    return groups
}
