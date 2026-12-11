package net.kikin.nubecita.wear.di

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import net.kikin.nubecita.core.wearcontract.WearFeedKey
import net.kikin.nubecita.wear.R
import net.kikin.nubecita.wear.bench.BENCH_ACCOUNT
import net.kikin.nubecita.wear.bench.BenchScenario
import net.kikin.nubecita.wear.bench.BenchScenarios
import net.kikin.nubecita.wear.data.WatchFeedRepository
import net.kikin.nubecita.wear.data.db.WatchFeedEntity
import net.kikin.nubecita.wear.data.db.WatchPostEntity
import java.io.File
import javax.inject.Inject

/**
 * Bench flavor: a fixed, fictional feed for Play Store screenshots and
 * journeys, with no phone or Data Layer. Images ship as raw resources and are
 * copied to files once, because the real store hands the UI file paths.
 * Whatever was posted from the watch this process leads the Following feed.
 * The marketing scenario swaps the Following feed for the Play listing's.
 */
@Module
@InstallIn(SingletonComponent::class)
internal interface BenchWatchFeedModule {
    @Binds
    fun bindWatchFeedRepository(impl: BenchWatchFeedRepository): WatchFeedRepository
}

internal class BenchWatchFeedRepository
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val posted: BenchPostedPosts,
    ) : WatchFeedRepository {
        override fun feeds(accountDid: String): Flow<List<WatchFeedEntity>> =
            BenchScenarios.current.map { scenario ->
                if (scenario == BenchScenario.NoFeeds) return@map emptyList()
                listOf(
                    WatchFeedEntity(accountDid, WearFeedKey.FOLLOWING, null, UPDATED_AT),
                    WatchFeedEntity(accountDid, PHOTOS_KEY, "Morning Photos", UPDATED_AT),
                )
            }

        override fun posts(
            accountDid: String,
            feedKey: String,
        ): Flow<List<WatchPostEntity>> =
            combine(posted.posts, BenchScenarios.current) { mine, scenario ->
                val files = images()
                val following = if (scenario == BenchScenario.Marketing) marketing(files) else following(files)
                val posts = if (feedKey == PHOTOS_KEY) photos(files) else own(mine) + following
                posts.mapIndexed { index, post -> post.copy(accountDid = accountDid, feedKey = feedKey, position = index) }
            }

        // Newest first; the id is the post's place in the process, so it is stable as more arrive.
        private fun own(mine: List<BenchPostedPosts.Posted>) = mine.mapIndexed { index, posted -> post("own$index", "Nubecita", BENCH_ACCOUNT.handle, null, posted.text, 0).copy(createdAtMs = posted.atMs) }.asReversed()

        private suspend fun images(): Map<Int, String> =
            withContext(Dispatchers.IO) {
                val dir = File(context.filesDir, "bench_images").apply { mkdirs() }
                IMAGES.associateWith { res ->
                    val file = File(dir, "$res.webp")
                    if (!file.exists()) context.resources.openRawResource(res).use { input -> file.outputStream().use(input::copyTo) }
                    file.absolutePath
                }
            }

        private fun following(img: Map<Int, String>) =
            listOf(
                post("p1", "Ana Ruiz", "ana.example.social", img[R.raw.bench_avatar_1], "Golden hour from the pier tonight. Worth the cold hands.", 6, likes = 128, liked = true, thumb = img[R.raw.bench_thumb_sunset], images = 1),
                post("p2", "Ben Okafor", "ben.example.social", img[R.raw.bench_avatar_2], "Shipped the release. Time for a long walk without a laptop.", 18, likes = 42, replies = 7),
                post("p3", "Cleo Marsh", "cleo.example.social", img[R.raw.bench_avatar_3], "The lake was perfectly still this morning.", 41, likes = 310, reposts = 24, thumb = img[R.raw.bench_thumb_lake], images = 3, bookmarked = true),
                post("p4", "Ana Ruiz", "ana.example.social", img[R.raw.bench_avatar_1], "Anyone else read on their watch now? Tiny screen, big feelings.", 75, likes = 19, replies = 3, repostedBy = "ben.example.social"),
                post("p5", "Ben Okafor", "ben.example.social", img[R.raw.bench_avatar_2], "City lights from the train home.", 120, likes = 88, thumb = img[R.raw.bench_thumb_city], video = true),
                // Long name and multi-paragraph text: the round-screen clipping case.
                post("p6", "HEY, SLOW DOWN! 20 IS PLENTY ON OUR NEIGHBORHOOD STREETS", "slowdown.example.social", img[R.raw.bench_avatar_3], LONG_POST_TEXT, 240, likes = 12, replies = 2),
                // Repost line, long name and an image: the tallest feed card.
                post("p7", "depths of wikipedia with a long display name", "depths.example.social", img[R.raw.bench_avatar_3], "i can't believe we just let this guy decide what we can end sentences with", 120, likes = 67, replies = 2, reposts = 8, repostedBy = "jay.edidin.example.social", thumb = img[R.raw.bench_thumb_lake], images = 1),
            )

        // The people, words and photos of the phone's `marketing` bench scenario
        // (core/auth/src/bench/assets/xrpc-marketing), so the watch's listing
        // images show the same timeline as the phone's.
        private fun marketing(img: Map<Int, String>) =
            listOf(
                post("m1", "Jess Moreno", "jess.trails", img[R.raw.bench_mk_avatar_jess], MARKETING_RIDGE_TEXT, 14, likes = 842, replies = 24, reposts = 61, liked = true, thumb = img[R.raw.bench_mk_thumb_ridge], images = 4),
                post("m2", "Marcus Lee", "marcus.lee", img[R.raw.bench_mk_avatar_marcus], "Jonas once told me he would never grow anything he could not eat in one sitting. Look at him now. 🍅", 26, likes = 187, replies = 6, reposts = 9, thumb = img[R.raw.bench_mk_thumb_tomato], images = 1),
                post("m3", "Third Wave Roasters", "thirdwave.coffee", img[R.raw.bench_mk_avatar_roasters], "New on the bar this week: a washed Yirgacheffe. Jasmine, peach, and not a trace of bitterness. ☕", 48, likes = 318, replies = 12, reposts = 22, thumb = img[R.raw.bench_mk_thumb_coffee], images = 1),
                post("m4", "Amélie Laurent", "amelie.laurent", img[R.raw.bench_mk_avatar_amelie], "Dimanche pluvieux, une théière, et toute la bibliothèque pour moi.", 75, likes = 164, replies = 5, reposts = 11, thumb = img[R.raw.bench_mk_thumb_sketchbook], images = 1),
                // The poster is a frame of Tears of Steel, credited in the post as on the phone.
                post("m5", "Daniel Costa", "daniel.costa", img[R.raw.bench_mk_avatar_daniel], "Rewatched Tears of Steel last night. The bridge scene still holds up. 🎬 (CC BY · Blender Foundation · mango.blender.org)", 120, likes = 96, replies = 4, reposts = 7, thumb = img[R.raw.bench_mk_thumb_film], video = true),
            )

        private fun photos(img: Map<Int, String>) =
            listOf(
                post("q1", "Cleo Marsh", "cleo.example.social", img[R.raw.bench_avatar_3], "First light over the hills.", 12, likes = 204, thumb = img[R.raw.bench_thumb_sunset], images = 1),
                post("q2", "Ana Ruiz", "ana.example.social", img[R.raw.bench_avatar_1], "Still water, still mind.", 55, likes = 97, thumb = img[R.raw.bench_thumb_lake], images = 2),
            )

        private fun post(
            id: String,
            name: String,
            handle: String,
            avatar: String?,
            text: String,
            minutesAgo: Int,
            likes: Int = 0,
            replies: Int = 0,
            reposts: Int = 0,
            liked: Boolean = false,
            bookmarked: Boolean = false,
            repostedBy: String? = null,
            thumb: String? = null,
            images: Int = 0,
            video: Boolean = false,
        ) = WatchPostEntity(
            accountDid = "",
            feedKey = "",
            position = 0,
            uri = "at://did:plc:bench/app.bsky.feed.post/$id",
            cid = "bench-$id",
            authorDid = "did:plc:bench-$handle",
            authorHandle = handle,
            authorDisplayName = name,
            authorAvatarPath = avatar,
            text = text,
            createdAtMs = UPDATED_AT - minutesAgo * 60_000L,
            replyCount = replies,
            repostCount = reposts,
            likeCount = likes,
            repostedBy = repostedBy,
            likeUri = if (liked) "at://did:plc:bench/app.bsky.feed.like/$id" else null,
            bookmarked = bookmarked,
            imageCount = images,
            isVideo = video,
            hasContentWarning = false,
            thumbnailPath = thumb,
        )

        private companion object {
            const val PHOTOS_KEY = "uri-bench-photos"
            const val LONG_POST_TEXT =
                "HEY, MYSTERY CAR. Not sure exactly how fast. Too fast, though.\n\n" +
                    "At roughly 31 mph (11 mph over the limit), about 1 in 3 people hit on foot are seriously injured, and 1 in 10 more at higher speeds. " +
                    "Twenty is plenty on streets where people live, walk and cross with their kids."

            const val MARKETING_RIDGE_TEXT = "Three days on the ridge: first light at the pass, the long walk in, and the map that got us there."

            // Fixed so screenshots read "Updated …" against the bench clock.
            val UPDATED_AT: Long = System.currentTimeMillis() - 4 * 60_000L

            val IMAGES =
                listOf(
                    R.raw.bench_avatar_1,
                    R.raw.bench_avatar_2,
                    R.raw.bench_avatar_3,
                    R.raw.bench_thumb_sunset,
                    R.raw.bench_thumb_lake,
                    R.raw.bench_thumb_city,
                    R.raw.bench_mk_avatar_jess,
                    R.raw.bench_mk_avatar_marcus,
                    R.raw.bench_mk_avatar_roasters,
                    R.raw.bench_mk_avatar_amelie,
                    R.raw.bench_mk_avatar_daniel,
                    R.raw.bench_mk_thumb_ridge,
                    R.raw.bench_mk_thumb_tomato,
                    R.raw.bench_mk_thumb_coffee,
                    R.raw.bench_mk_thumb_sketchbook,
                    R.raw.bench_mk_thumb_film,
                )
        }
    }
