package net.kikin.nubecita.feature.composer.impl.internal

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ThreadPositionLabelTest {
    @Test
    fun `a single post has no position`() {
        assertNull(threadPositionLabel(position = 0, postCount = 1))
    }

    @Test
    fun `a thread's posts count from one`() {
        assertEquals(1 to 3, threadPositionLabel(position = 0, postCount = 3))
        assertEquals(3 to 3, threadPositionLabel(position = 2, postCount = 3))
    }
}
