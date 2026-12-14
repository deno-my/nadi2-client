package com.nadi2.client.ui

import com.nadi2.client.ui.components.SHIPPED_SHAPES
import com.nadi2.client.ui.components.shapePath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Not a common test: Android's unit tests have no real `Path`. */
class BotOutlineTest {

    @Test
    fun everyShapeHasAnOutlineInsideTheAvatar() {
        assertEquals(8, SHIPPED_SHAPES.size)
        for (index in SHIPPED_SHAPES.indices) {
            val bounds = assertNotNull(shapePath(index)).getBounds()
            // The bounds take in the curves' control points, which lie a little outside a rounded corner.
            assertTrue(bounds.left >= -66f && bounds.right <= 66f && bounds.top >= -66f && bounds.bottom <= 66f, "$index: $bounds")
            assertTrue(bounds.width > 70f, "$index: $bounds")
        }
    }
}
