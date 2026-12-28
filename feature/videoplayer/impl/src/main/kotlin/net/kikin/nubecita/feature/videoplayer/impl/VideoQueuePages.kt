package net.kikin.nubecita.feature.videoplayer.impl

import net.kikin.nubecita.core.videofeed.VideoFeedSource
import net.kikin.nubecita.data.models.PostUi

/** The videos of a feed in its own order, read page by page from [source]. For one coroutine at a time. */
internal class VideoQueuePages(
    private val source: VideoFeedSource,
) {
    // By uri: a feed can repeat a post.
    private val posts = LinkedHashMap<String, PostUi>()
    private var cursor: String? = null

    val videos: List<PostUi> get() = posts.values.toList()

    var isAtEnd: Boolean = false
        private set

    /** True when it got further; false at the end, or when the page failed to load. */
    suspend fun loadMore(): Boolean {
        if (isAtEnd) return false
        val page = source.loadPage(cursor).getOrNull() ?: return false
        val sizeBefore = posts.size
        page.items.forEach { posts.putIfAbsent(it.id, it) }
        cursor = page.cursor
        // A page with nothing new ends it too, or a feed that goes round in circles would be read forever.
        isAtEnd = page.cursor == null || posts.size == sizeBefore
        return posts.size > sizeBefore
    }

    /** Reads on until [post] is there. It comes first when the feed has moved on without it. */
    suspend fun loadUpTo(post: PostUi) {
        var pages = 0
        while (post.id !in posts && pages < MAX_SEEK_PAGES && loadMore()) pages++
        if (post.id in posts) return
        val loaded = posts.toMap()
        posts.clear()
        posts[post.id] = post
        posts.putAll(loaded)
    }

    private companion object {
        /** As in the vertical video feed. */
        const val MAX_SEEK_PAGES = 6
    }
}
