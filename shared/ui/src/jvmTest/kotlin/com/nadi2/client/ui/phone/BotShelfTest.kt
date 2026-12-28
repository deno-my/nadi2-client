package com.nadi2.client.ui.phone

import com.nadi2.client.data.phone.BotDoing
import com.nadi2.client.data.phone.HomeShelf
import com.nadi2.client.data.phone.InMemorySharedFolder
import com.nadi2.client.data.phone.ShelfBot
import com.nadi2.client.ui.BotFace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class BotShelfTest {
    private val folder = InMemorySharedFolder()
    private var reloads = 0
    private var drawn = 0
    private var color = "#2A92FE"
    private val shelf = BotShelf(folder, png = { drawn++; byteArrayOf(1) }, reload = { reloads++ })

    private fun bots(vararg ids: String, line: String = "hi") = HomeShelf("en", ids.map { ShelfBot(it, "s", "Personal", it.uppercase(), line, BotDoing.QUIET) })

    private val face: suspend (String) -> BotFace? = { BotFace(it, color, logo = false) }

    @Test
    fun theWidgetsAreDrawnAgainOnlyWhenSomethingTheyShowChanged() = runTest {
        shelf.show(bots("a", "b"), face)
        assertEquals(1, reloads)
        assertEquals(2, folder.names(BotShelf.PICTURES).size)
        shelf.show(bots("a", "b"), face)
        assertEquals(1, reloads)
        shelf.show(bots("a", "b", line = "new"), face)
        assertEquals(2, reloads)
        assertEquals(2, drawn, "A picture is drawn once")
    }

    @Test
    fun aBotThatIsGoneOrLooksOtherwiseLeavesNoPictureBehind() = runTest {
        shelf.show(bots("a", "b"), face)
        val before = folder.names(BotShelf.PICTURES).toSet()
        color = "#E48686"
        shelf.show(bots("a"), face)
        val after = folder.names(BotShelf.PICTURES)
        assertEquals(1, after.size)
        assertFalse(after.single() in before)
        assertTrue(after.single() in folder.read(BotShelf.FILE)!!.decodeToString())
    }

    @Test
    fun signingOutLeavesNothingAlsoWhileTheShelfIsBeingFilled() = runTest {
        shelf.show(bots("a"), face)
        folder.write("page-widgets.json", byteArrayOf(1))
        val slow = CompletableDeferred<Unit>()
        val filling = BotShelf(folder, png = { slow.await(); byteArrayOf(1) }, reload = {})
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { filling.show(bots("z"), face) }
        filling.clear()
        slow.complete(Unit)
        job.join()
        assertEquals(emptySet(), folder.files.keys)
    }
}
