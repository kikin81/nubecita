package net.kikin.nubecita.feature.composer.impl

import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.feature.composer.impl.internal.ComposerFocusRequest
import net.kikin.nubecita.feature.composer.impl.state.ComposerPostState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ComposerFocusTargetTest {
    private val posts = persistentListOf(ComposerPostState(id = "p1"), ComposerPostState(id = "p2"))
    private val entry = ComposerFocusRequest("p1", ComposerFocusRequest.ENTRY)

    @Test
    fun `a request for a post in the thread wins`() {
        val request = ComposerFocusRequest("p2", serial = 1)
        assertEquals(request, composerFocusTarget(requested = request, posts = posts, activePostId = "p1", entryPending = true))
    }

    @Test
    fun `on entry the active post is focused`() {
        assertEquals(entry, composerFocusTarget(requested = null, posts = posts, activePostId = "p1", entryPending = true))
    }

    @Test
    fun `a request for a removed post is ignored and does not block the entry focus`() {
        val gone = ComposerFocusRequest("gone", serial = 1)
        assertEquals(entry, composerFocusTarget(requested = gone, posts = posts, activePostId = "p1", entryPending = true))
        assertNull(composerFocusTarget(requested = gone, posts = posts, activePostId = "p1", entryPending = false))
    }

    @Test
    fun `after entry nothing is focused without a request`() {
        assertNull(composerFocusTarget(requested = null, posts = posts, activePostId = "p1", entryPending = false))
    }

    @Test
    fun `a repeat request for the same post is a new request`() {
        assertNotEquals(ComposerFocusRequest("p2", serial = 1), ComposerFocusRequest("p2", serial = 2))
    }
}
