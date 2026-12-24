package com.nadi2.client.ui.apps

import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.said
import com.nadi2.client.data.apps.LibrarySkill
import com.nadi2.client.data.apps.ReadySkill
import com.nadi2.client.data.apps.SkillImport
import com.nadi2.client.data.apps.SkillLibrary
import com.nadi2.client.data.apps.SkillsApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SkillsState(
    val library: SkillLibrary? = null,
    /** Why the skills could not be read, while there are none to show. */
    val error: String? = null,
    /** An add or a removal is on its way. */
    val busy: Boolean = false,
    /** Why the last change was refused. */
    val refused: String? = null,
)

/** What a skill's page shows: one of the person's, a ready-made one, or both once it is added. */
internal class SkillSubject(val own: LibrarySkill?, val ready: ReadySkill?) {
    val name: String get() = own?.name ?: ready?.name.orEmpty()
    val line: String get() = own?.line ?: ready?.line.orEmpty()
    val category: String? get() = own?.category ?: ready?.category
}

/** The skill [key] opens, or null when it is not a skill's or is gone. */
internal fun SkillLibrary.subject(key: String): SkillSubject? = when {
    key.startsWith(AppsViewModel.SKILL_PREFIX) -> {
        val id = key.removePrefix(AppsViewModel.SKILL_PREFIX)
        skills.firstOrNull { it.id == id }?.let { own -> SkillSubject(own, ready.firstOrNull { it.skillId == id }) }
    }
    key.startsWith(AppsViewModel.READY_PREFIX) -> ready.firstOrNull { it.name == key.removePrefix(AppsViewModel.READY_PREFIX) }?.let { ready ->
        SkillSubject(skills.firstOrNull { it.id == ready.skillId }, ready)
    }
    else -> null
}

internal val String.isSkillKey: Boolean get() = startsWith(AppsViewModel.SKILL_PREFIX) || startsWith(AppsViewModel.READY_PREFIX)

/** The person's skills and the ready-made ones, and every change to them. */
class SkillsModel(val api: SkillsApi, private val work: CoroutineScope) {
    private val mutableState = MutableStateFlow(SkillsState())
    val state: StateFlow<SkillsState> = mutableState.asStateFlow()

    suspend fun load() {
        when (val result = api.library()) {
            is Nadi2Result.Success -> mutableState.update { it.copy(library = result.value, error = null) }
            is Nadi2Result.Failure -> mutableState.update { it.copy(error = result.error.said.takeIf { _ -> it.library == null }) }
        }
    }

    fun reload() {
        work.launch { load() }
    }

    fun dismiss() = mutableState.update { it.copy(refused = null) }

    /** Lets only [botIds] use the skill. Shows at once, and goes back if the server refuses. */
    fun setBots(skill: LibrarySkill, botIds: List<String>) {
        replace(skill.copy(botIds = botIds))
        work.launch {
            when (val result = api.setBots(skill.id, botIds)) {
                is Nadi2Result.Success -> replace(skill.copy(botIds = result.value))
                is Nadi2Result.Failure -> {
                    replace(skill)
                    mutableState.update { it.copy(refused = result.error.said) }
                }
            }
        }
    }

    fun add(skill: ReadySkill) = change { api.addReady(skill.name) }

    fun remove(skill: LibrarySkill, onRemoved: () -> Unit) = change(onRemoved) { api.remove(skill.id) }

    /** Saves [content] over the skill [id], or as a new one. Answers what is wrong with it, or null. */
    suspend fun save(id: String?, content: String, organization: Boolean): String? = said(if (id != null) api.rewrite(id, content) else api.write(content, organization))

    suspend fun import(found: SkillImport, organization: Boolean): String? = said(api.import(found, organization))

    private suspend fun said(result: Nadi2Result<*>): String? {
        if (result is Nadi2Result.Failure) return result.error.said
        load()
        return null
    }

    private fun change(onDone: () -> Unit = {}, block: suspend () -> Nadi2Result<Unit>) {
        if (state.value.busy) return
        mutableState.update { it.copy(busy = true, refused = null) }
        work.launch {
            val result = block()
            if (result is Nadi2Result.Success) {
                onDone()
                load()
            }
            mutableState.update { it.copy(busy = false, refused = (result as? Nadi2Result.Failure)?.error?.message) }
        }
    }

    private fun replace(skill: LibrarySkill) = mutableState.update { s -> s.copy(library = s.library?.let { all -> all.copy(skills = all.skills.map { if (it.id == skill.id) skill else it }) }) }
}
