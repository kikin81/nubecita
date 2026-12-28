package net.kikin.nubecita.feature.mediaviewer.impl

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PostDetailsPlacementTest {
    @Test
    fun `over the photo the details come and go with the other controls`() {
        assertEquals(PostDetailsPlacement.OverPhoto, postDetailsPlacement(floatsBelow = false, isTransitionRunning = false))
        assertEquals(PostDetailsPlacement.OverPhoto, postDetailsPlacement(floatsBelow = false, isTransitionRunning = true))
    }

    @Test
    fun `below the panel they wait until the navigation bar there is gone`() {
        assertEquals(PostDetailsPlacement.Hidden, postDetailsPlacement(floatsBelow = true, isTransitionRunning = true))
        assertEquals(PostDetailsPlacement.BelowPanel, postDetailsPlacement(floatsBelow = true, isTransitionRunning = false))
    }
}
