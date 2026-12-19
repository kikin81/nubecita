package net.kikin.nubecita.feature.composer.impl.state

import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import net.kikin.nubecita.core.posting.PostingRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ComposerStateTest {
    @Test
    fun `activePost falls back to the first post when the id names none`() {
        val state = ComposerState(posts = persistentListOf(ComposerPostState(id = "a"), ComposerPostState(id = "b")), activePostId = "gone")

        assertEquals("a", state.activePost.id)
    }

    @Test
    fun `a thread is more than one post, and adding stops at the limit`() {
        val one = ComposerState()
        assertFalse(one.isThread)
        assertTrue(one.canAddPost)

        val full = ComposerState(posts = List(PostingRepository.MAX_THREAD_POSTS) { ComposerPostState(id = "p$it") }.toImmutableList(), activePostId = "p0")
        assertTrue(full.isThread)
        assertFalse(full.canAddPost)
    }
}
