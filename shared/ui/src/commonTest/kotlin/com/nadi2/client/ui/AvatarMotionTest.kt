package com.nadi2.client.ui

import com.nadi2.client.ui.components.untilAvatarFrame
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AvatarMotionTest {
    @Test
    fun theFramesOfBotsAtWorkAreThirtyASecondAtTheSameMomentsForAll() {
        val start = 1_765_000_000_000
        val frames = generateSequence(start) { it + untilAvatarFrame(it) }.drop(1).takeWhile { it <= start + 10_000 }.toList()
        assertEquals(300, frames.size)
        // A bot that starts, or wakes late, joins the same frames.
        for (late in start..start + 100) assertTrue(late + untilAvatarFrame(late) in frames, "from $late")
    }
}
