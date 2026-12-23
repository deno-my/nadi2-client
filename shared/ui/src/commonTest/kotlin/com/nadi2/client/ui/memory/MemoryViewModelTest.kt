package com.nadi2.client.ui.memory

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.memory.MemoryApi
import com.nadi2.client.data.memory.MemoryBudget
import com.nadi2.client.data.memory.MemoryDocument
import com.nadi2.client.data.memory.MemoryOwner
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.memory_conflict
import com.nadi2.client.ui.resources.memory_remove_failed
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class FakeMemoryApi(vararg notes: MemoryDocument) : MemoryApi {
    val notes = notes.toMutableList()
    var refuse: Nadi2Error? = null

    override suspend fun documents(owner: MemoryOwner, botId: String?) = Nadi2Result.Success(notes.toList())

    override suspend fun budget(botId: String) = Nadi2Result.Success(MemoryBudget(omitted = listOf(MemoryBudget.Use(2_048))))

    override suspend fun save(document: MemoryDocument, content: String): Nadi2Result<MemoryDocument> {
        refuse?.let { return Nadi2Result.Failure(it) }
        val index = notes.indexOfFirst { it.id == document.id }
        if (notes[index].revision != document.revision) return Nadi2Result.Failure(Nadi2Error.Http(409, "Changed"))
        notes[index] = document.copy(content = content, revision = document.revision + 1)
        return Nadi2Result.Success(notes[index])
    }

    override suspend fun remove(documentId: String): Nadi2Result<Unit> {
        refuse?.let { return Nadi2Result.Failure(it) }
        notes.removeAll { it.id == documentId }
        return Nadi2Result.Success(Unit)
    }
}

class MemoryViewModelTest {
    private val main = MemoryDocument("n1", "MEMORY.md", "Likes tea", 1)
    private val tone = MemoryDocument("n2", "tone.md", "Warm", 1)

    private fun TestScope.loaded(api: MemoryApi) = MemoryViewModel(api, MemoryOwner.BOT, "b1", this).also {
        it.load()
        advanceUntilIdle()
    }

    @Test
    fun aSavedNoteClosesWithItsNewWords() = runTest {
        val vm = loaded(FakeMemoryApi(main, tone))
        assertEquals(2, vm.state.value.lostKilobytes)
        vm.open(tone)
        vm.draft.setTextAndPlaceCursorAtEnd("Warm and plain")
        vm.save()
        advanceUntilIdle()
        assertNull(vm.state.value.open)
        assertEquals("Warm and plain", vm.state.value.documents?.last()?.content)
    }

    @Test
    fun aNoteChangedElsewhereKeepsWhatWasTypedAndCannotBeSavedOverIt() = runTest {
        val api = FakeMemoryApi(main)
        val vm = loaded(api)
        vm.open(main)
        api.notes[0] = main.copy(content = "Likes coffee", revision = 2)
        vm.draft.setTextAndPlaceCursorAtEnd("Likes cocoa")
        vm.save()
        advanceUntilIdle()
        assertTrue(vm.state.value.conflict)
        assertEquals(Res.string.memory_conflict, vm.state.value.problem)
        assertEquals("Likes cocoa", vm.draft.text.toString())
        vm.save()
        advanceUntilIdle()
        assertEquals("Likes coffee", api.notes.single().content)
        // Reopened, it is the latest version.
        vm.close()
        vm.open(assertNotNull(vm.state.value.documents).single())
        assertEquals("Likes coffee", vm.draft.text.toString())
        assertFalse(vm.state.value.conflict)
    }

    @Test
    fun anOpenNoteFollowsTheBotUntilSomethingIsTyped() = runTest {
        val api = FakeMemoryApi(main)
        val vm = loaded(api)
        vm.open(main)
        api.notes[0] = main.copy(content = "Likes coffee", revision = 2)
        vm.load()
        advanceUntilIdle()
        assertEquals("Likes coffee", vm.draft.text.toString())
        vm.draft.setTextAndPlaceCursorAtEnd("Likes cocoa")
        api.notes[0] = main.copy(content = "Likes milk", revision = 3)
        vm.load()
        advanceUntilIdle()
        assertEquals("Likes cocoa", vm.draft.text.toString())
        assertEquals(2, vm.state.value.open?.revision)
    }

    @Test
    fun theMainNoteStaysAndAnotherCanGo() = runTest {
        val api = FakeMemoryApi(main, tone)
        val vm = loaded(api)
        vm.open(main)
        vm.remove()
        advanceUntilIdle()
        assertEquals(2, api.notes.size)
        vm.open(tone)
        api.refuse = Nadi2Error.Network("offline")
        vm.remove()
        advanceUntilIdle()
        assertEquals(Res.string.memory_remove_failed, vm.state.value.problem)
        api.refuse = null
        vm.remove()
        advanceUntilIdle()
        assertNull(vm.state.value.open)
        assertEquals(listOf(main), vm.state.value.documents)
    }

    @Test
    fun aListThatNeverHeldAnythingStaysOutOfSight() = runTest {
        val seed = main.copy(content = "# Writer\n\n")
        val api = FakeMemoryApi(seed)
        val vm = loaded(api)
        assertFalse(vm.state.value.shown)
        api.notes[0] = main
        vm.load()
        advanceUntilIdle()
        api.notes[0] = seed
        vm.load()
        advanceUntilIdle()
        assertTrue(vm.state.value.shown)
    }
}
