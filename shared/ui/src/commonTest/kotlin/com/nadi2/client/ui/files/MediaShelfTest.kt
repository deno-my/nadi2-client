package com.nadi2.client.ui.files

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class MediaShelfTest {
    private val freed = mutableListOf<String>()

    private fun shelf(spare: Long, stays: Boolean = false, most: Int = Int.MAX_VALUE) =
        MediaShelf<String, String>(spare, stays, most, bytesOf = { 10 }, free = { freed += it })

    @Test
    fun whatNobodyShowsIsFreed() {
        val shelf = shelf(spare = 100)
        val one = shelf.put("a", "A")
        val two = assertNotNull(shelf.hold("a"))
        one.letGo()
        // Twice by one holder is once.
        one.letGo()
        assertTrue(freed.isEmpty())
        two.letGo()
        assertEquals(listOf("A"), freed)
        assertEquals(0, shelf.bytes)
        assertNull(shelf.hold("a"))
    }

    @Test
    fun aFewJustOutOfSightStayWhileOthersShow() {
        val shelf = shelf(spare = 20)
        val shown = shelf.put("shown", "S")
        for (n in 1..4) shelf.put("$n", "$n").letGo()
        assertEquals(listOf("1", "2"), freed)
        assertEquals(30, shelf.bytes)
        // Read again, it is the last to go.
        assertNotNull(shelf.hold("3")).letGo()
        shelf.put("5", "5").letGo()
        assertEquals(listOf("1", "2", "4"), freed)
        shown.letGo()
        assertEquals(0, shelf.size)
        assertEquals(setOf("1", "2", "3", "4", "5", "S"), freed.toSet())
    }

    @Test
    fun whatIsSlowToMakeStaysWithinItsBytesAndCount() {
        val shelf = shelf(spare = 20, stays = true)
        for (n in 1..3) shelf.put("$n", "$n").letGo()
        assertEquals(listOf("1"), freed)
        assertEquals(20, shelf.bytes)
        freed.clear()
        val few = shelf(spare = 1000, stays = true, most = 1)
        for (n in 1..2) few.put("$n", "$n").letGo()
        assertEquals(listOf("1"), freed)
    }

    @Test
    fun theFirstOfTwoReadsIsKept() {
        val shelf = shelf(spare = 0)
        val first = shelf.put("a", "first")
        val second = shelf.put("a", "second")
        assertEquals(listOf("second"), freed)
        assertSame(first.value, second.value)
        first.letGo()
        assertEquals(1, shelf.size)
        second.letGo()
        assertEquals(listOf("second", "first"), freed)
    }

    @Test
    fun signingOutLeavesWhatIsStillDrawnUntilItIsLetGo() {
        val shelf = shelf(spare = 100)
        val shown = shelf.put("shown", "S")
        shelf.put("spare", "P").letGo()
        shelf.clear()
        assertEquals(listOf("P"), freed)
        val again = shown.again()
        shown.letGo()
        assertEquals(listOf("P"), freed)
        again.letGo()
        assertEquals(listOf("P", "S"), freed)
    }
}
