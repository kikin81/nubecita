package net.kikin.nubecita.feature.composer.impl.internal

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PostMenuSlotTest {
    @Test
    fun `a single post keeps the full width`() {
        assertEquals(PostMenuSlot.None, postMenuSlot(isThread = false, isEditing = false, isActive = true))
    }

    @Test
    fun `edit mode keeps the full width`() {
        assertEquals(PostMenuSlot.None, postMenuSlot(isThread = true, isEditing = true, isActive = true))
    }

    @Test
    fun `a thread's active post has the menu and the others keep its width`() {
        assertEquals(PostMenuSlot.Menu, postMenuSlot(isThread = true, isEditing = false, isActive = true))
        assertEquals(PostMenuSlot.Reserved, postMenuSlot(isThread = true, isEditing = false, isActive = false))
    }
}
