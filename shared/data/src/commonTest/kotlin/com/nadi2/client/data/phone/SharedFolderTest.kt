package com.nadi2.client.data.phone

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class SharedFolderTest {
    private val now = Instant.parse("2026-12-25T06:00:00Z")

    private fun share(age: Int, id: String) = "shared/${(now - age.minutes).epochSeconds}-$id"

    @Test
    fun aShareThatWasNeverFinishedIsDeletedAfterAnHour() {
        val folder = InMemorySharedFolder()
        val finished = listOf("${share(90, "sent")}/0/Menu.txt", "${share(90, "sent")}/share.json")
        val open = "${share(5, "open")}/0/Menu.txt"
        (finished + open + "${share(90, "closed")}/0/Menu.txt" + "shared/odd/0/Menu.txt" + "home-bots.json").forEach { folder.write(it, byteArrayOf(1)) }

        folder.dropUnfinishedShares("shared", now)

        assertEquals((finished + open + "home-bots.json").toSet(), folder.files.keys.toSet())
    }
}
