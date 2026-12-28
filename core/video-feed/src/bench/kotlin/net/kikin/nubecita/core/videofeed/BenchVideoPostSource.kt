package net.kikin.nubecita.core.videofeed

import net.kikin.nubecita.core.posts.BenchPostSource
import net.kikin.nubecita.data.models.PostUi
import javax.inject.Inject

/**
 * Answers the bench `PostRepository.getPost` from the video feed's own fixtures, so the player opened
 * from the feed (Android XR Full Space) shows that video instead of the bench video fallback.
 */
internal class BenchVideoPostSource
    @Inject
    constructor(
        private val source: FakeVideoFeedSource,
    ) : BenchPostSource {
        override suspend fun findPost(uri: String): PostUi? =
            source
                .loadPage(cursor = null)
                .getOrNull()
                ?.items
                ?.firstOrNull { it.id == uri }
    }
