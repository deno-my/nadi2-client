package com.nadi2.client.ui

import com.nadi2.client.ui.components.avatarEyeTilt
import com.nadi2.client.ui.components.avatarFamily
import com.nadi2.client.ui.components.avatarSeed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AvatarShapeTest {
    @Test
    fun seedIsStableAndNotNegative() {
        assertEquals(avatarSeed("b1"), avatarSeed("b1"))
        for (id in listOf("", "b1", "a very long bot identity string with spaces", "émoji 🙂")) {
            assertTrue(avatarSeed(id) >= 0, id)
        }
    }

    @Test
    fun familyAndEyeTiltComeFromTheSeed() {
        // The ids the screenshot harness uses draw the bodies of the design mockups.
        val expected = mapOf(
            "bot-nadi-225" to (0 to -3f), // cloud
            "bot-writer-13" to (2 to -4f), // round
            "bot-travel-154" to (1 to 0f), // drop
            "bot-researcher-688" to (3 to 3f), // star
        )
        for ((id, shape) in expected) {
            val seed = avatarSeed(id)
            assertEquals(shape.first, avatarFamily(seed), id)
            assertEquals(shape.second, avatarEyeTilt(seed), id)
        }
    }
}
