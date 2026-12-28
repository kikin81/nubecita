package net.kikin.nubecita.feature.videos.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import net.kikin.nubecita.core.common.navigation.GuestAccessible

/**
 * Navigation 3 destination key for the full-screen vertical video feed
 * (TikTok/reels-style).
 *
 * [startPostUri] is the AtUri of the post to open on — the Trending Videos
 * carousel pushes `VideoFeed(thumb.postUri)` so tapping a thumbnail opens the
 * swipeable feed at that video. `null` opens at the top.
 *
 * ## Why identity, not an index
 *
 * This key previously carried a `startIndex: Int`, which was wrong in two ways
 * and shipped a real bug (nubecita-zdv8.13):
 *
 * 1. The carousel and the feed each fetch the trending page **independently**,
 *    at different times. Trending is live, so the two responses need not agree
 *    on content or order — position N does not denote the same post on both
 *    sides.
 * 2. The two sides also filtered differently: the carousel indexed the raw page
 *    including non-video posts, while the feed compacted them away, so a single
 *    non-video post shifted every index after it.
 *
 * A URI survives both: the feed looks the post up in whatever page it actually
 * loaded, and falls back to the top when the post has aged out of it.
 *
 * In Android XR Full Space the feed opens in the player's cinema instead (`VideoFeedOrCinema`).
 *
 * Lives in `:feature:videos:api` so entry points can push it without depending
 * on `:feature:videos:impl`.
 */
@Serializable
data class VideoFeed(
    val startPostUri: String? = null,
    /**
     * The author whose videos back this feed, or `null` for the global trending
     * feed. Named for the common case (a DID) but holds whatever actor identifier
     * the entry point has — a DID or a handle — since `getAuthorFeed`'s `actor`
     * accepts either.
     */
    val authorDid: String? = null,
    /**
     * The poster of the video at [startPostUri], when the entry point already
     * has it on screen (the Trending Videos carousel does). The feed draws it,
     * dimmed, under its loading indicator while the first page loads, so
     * opening a video continues from the thumbnail that was tapped instead of
     * cutting to black. `null` keeps the plain black loading state.
     */
    val startPosterUrl: String? = null,
) : NavKey,
    GuestAccessible
