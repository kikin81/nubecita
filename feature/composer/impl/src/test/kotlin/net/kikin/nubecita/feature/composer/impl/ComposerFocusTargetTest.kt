package net.kikin.nubecita.feature.composer.impl

import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.feature.composer.impl.state.ComposerPostState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ComposerFocusTargetTest {
    private val posts = persistentListOf(ComposerPostState(id = "p1"), ComposerPostState(id = "p2"))

    @Test
    fun `a request for a post in the thread wins`() {
        assertEquals("p2", composerFocusTarget(requested = "p2", posts = posts, activePostId = "p1", entryPending = true))
    }

    @Test
    fun `on entry the active post is focused`() {
        assertEquals("p1", composerFocusTarget(requested = null, posts = posts, activePostId = "p1", entryPending = true))
    }

    @Test
    fun `a request for a removed post is ignored and does not block the entry focus`() {
        assertEquals("p1", composerFocusTarget(requested = "gone", posts = posts, activePostId = "p1", entryPending = true))
        assertNull(composerFocusTarget(requested = "gone", posts = posts, activePostId = "p1", entryPending = false))
    }

    @Test
    fun `after entry nothing is focused without a request`() {
        assertNull(composerFocusTarget(requested = null, posts = posts, activePostId = "p1", entryPending = false))
    }
}
