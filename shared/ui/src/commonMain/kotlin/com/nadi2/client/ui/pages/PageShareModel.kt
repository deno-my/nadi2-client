package com.nadi2.client.ui.pages

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.pages.PageGrant
import com.nadi2.client.data.pages.PagePerson
import com.nadi2.client.data.pages.PageVisibility
import com.nadi2.client.data.pages.PagesApi
import com.nadi2.client.data.pages.unsure
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal enum class ShareProblem { READ, CHANGE, ADD, REMOVE }

/** Who can open one page, read as the person looks at it and changed only by what they press. */
@Stable
internal class PageShareModel(
    private val api: PagesApi,
    private val scope: CoroutineScope,
    val pageId: String,
    val title: String,
    known: PageVisibility?,
    private val onChanged: (PageVisibility) -> Unit,
) {
    /** Null while it is not known: not read yet, or a change whose answer was lost. */
    var visibility: PageVisibility? by mutableStateOf(known)
        private set
    var shareUrl: String? by mutableStateOf(null)
        private set
    var owner: PagePerson? by mutableStateOf(null)
        private set

    /** Who it was shared with; null until read. */
    var people: List<PageGrant>? by mutableStateOf(null)
        private set
    var busy: Boolean by mutableStateOf(false)
        private set
    var problem: ShareProblem? by mutableStateOf(null)
        private set
    val email = TextFieldState()

    /** The address to give out, once someone it is for can open it. */
    val link: String?
        get() = shareUrl?.takeIf { !busy && (visibility == PageVisibility.LINK || visibility == PageVisibility.PEOPLE && !people.isNullOrEmpty()) }

    val canAdd: Boolean get() = !busy && email.text.trim().let { it.length in 3..MAX_EMAIL && '@' in it } && people.orEmpty().size < MAX_PEOPLE

    fun load() = work { read() }

    private suspend fun read(): ShareProblem? {
        when (val result = api.sharing(pageId)) {
            is Nadi2Result.Failure -> return ShareProblem.READ
            is Nadi2Result.Success -> {
                val before = visibility
                visibility = result.value.visibility
                shareUrl = result.value.shareUrl
                result.value.owner?.let { owner = it }
                if (before != result.value.visibility) onChanged(result.value.visibility)
            }
        }
        return if (visibility == PageVisibility.PEOPLE) readPeople() else null
    }

    private suspend fun readPeople(): ShareProblem? = when (val result = api.grants(pageId)) {
        is Nadi2Result.Success -> {
            people = result.value
            null
        }
        is Nadi2Result.Failure -> ShareProblem.READ
    }

    fun choose(next: PageVisibility) {
        if (next == visibility) return
        work {
            when (val result = api.setVisibility(pageId, next)) {
                is Nadi2Result.Success -> {
                    visibility = result.value.visibility
                    shareUrl = result.value.shareUrl
                    people = null
                    onChanged(result.value.visibility)
                    if (visibility == PageVisibility.PEOPLE) readPeople() else null
                }
                is Nadi2Result.Failure -> {
                    // It may be shared by now, so the screen must not say who it was before.
                    if (result.error.unsure) {
                        visibility = null
                        shareUrl = null
                        read()
                    }
                    ShareProblem.CHANGE
                }
            }
        }
    }

    fun add() {
        val to = email.text.trim().toString()
        if (!canAdd) return
        work {
            when (val result = api.grant(pageId, to)) {
                is Nadi2Result.Success -> {
                    people = people.orEmpty().filterNot { it.id == result.value.id } + result.value
                    if (email.text.trim().toString() == to) email.clearText()
                    null
                }
                is Nadi2Result.Failure -> ShareProblem.ADD.also { if (result.error.unsure) readPeople() }
            }
        }
    }

    fun remove(person: PageGrant) = work {
        when (val result = api.revoke(pageId, person.id)) {
            is Nadi2Result.Success -> {
                people = people?.filterNot { it.id == person.id }
                null
            }
            is Nadi2Result.Failure -> ShareProblem.REMOVE.also { if (result.error.unsure) readPeople() }
        }
    }

    /** One thing at a time. */
    private fun work(job: suspend () -> ShareProblem?) {
        if (busy) return
        busy = true
        problem = null
        scope.launch {
            try {
                problem = job()
            } finally {
                busy = false
            }
        }
    }

    private companion object {
        const val MAX_EMAIL = 254
        const val MAX_PEOPLE = 50
    }
}
