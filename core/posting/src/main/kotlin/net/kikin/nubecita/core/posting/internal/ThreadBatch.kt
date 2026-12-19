package net.kikin.nubecita.core.posting.internal

import io.github.kikin81.atproto.app.bsky.feed.Post
import io.github.kikin81.atproto.app.bsky.feed.PostEmbedUnion
import io.github.kikin81.atproto.app.bsky.feed.PostReplyRef
import io.github.kikin81.atproto.app.bsky.feed.Postgate
import io.github.kikin81.atproto.app.bsky.feed.PostgateDisableRule
import io.github.kikin81.atproto.app.bsky.feed.PostgateEmbeddingRulesUnion
import io.github.kikin81.atproto.app.bsky.feed.Threadgate
import io.github.kikin81.atproto.app.bsky.feed.ThreadgateAllowUnion
import io.github.kikin81.atproto.app.bsky.feed.ThreadgateFollowerRule
import io.github.kikin81.atproto.app.bsky.feed.ThreadgateFollowingRule
import io.github.kikin81.atproto.app.bsky.feed.ThreadgateMentionRule
import io.github.kikin81.atproto.app.bsky.richtext.Facet
import io.github.kikin81.atproto.com.atproto.repo.ApplyWritesCreate
import io.github.kikin81.atproto.com.atproto.repo.ApplyWritesRequestWritesUnion
import io.github.kikin81.atproto.com.atproto.repo.StrongRef
import io.github.kikin81.atproto.runtime.AtField
import io.github.kikin81.atproto.runtime.AtUri
import io.github.kikin81.atproto.runtime.Datetime
import io.github.kikin81.atproto.runtime.Language
import io.github.kikin81.atproto.runtime.Nsid
import io.github.kikin81.atproto.runtime.RecordKey
import io.github.kikin81.atproto.runtime.computeRecordCid
import io.github.kikin81.atproto.runtime.encodeRecord
import kotlinx.serialization.json.JsonObject
import net.kikin.nubecita.core.posting.PostAudience
import net.kikin.nubecita.core.posting.ReplyAudience
import net.kikin.nubecita.core.posting.ReplyRefs
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

private const val POST_COLLECTION = "app.bsky.feed.post"
private const val THREADGATE_COLLECTION = "app.bsky.feed.threadgate"
private const val POSTGATE_COLLECTION = "app.bsky.feed.postgate"

/** A post whose blobs are uploaded, facets resolved and embed chosen; ready to be written. */
internal data class PreparedPost(
    val text: String,
    val facets: List<Facet>,
    val embed: AtField<PostEmbedUnion>,
    val langs: List<String>,
)

/**
 * The `com.atproto.repo.applyWrites` writes for one publish, plus the computed
 * reference of each post. `posts[i]` is post `i`'s URI and CID, computed on the
 * device from the exact JSON in [writes].
 */
internal data class ThreadBatch(
    val writes: List<ApplyWritesRequestWritesUnion>,
    val posts: List<StrongRef>,
)

/**
 * The result the server returned for a post differs from the reference the device
 * computed. [embedType] is the `$type` of the record's embed (null when none), to
 * help find which record shape disagrees; it carries no post content.
 */
internal class PostCidMismatchException(
    val position: Int,
    val computed: String,
    val returned: String,
    val embedType: String?,
) : Exception("Computed CID differs from the server's for post #$position: computed=$computed returned=$returned embed=$embedType")

/**
 * Builds the single atomic batch that publishes [posts]: one `app.bsky.feed.post`
 * create per post at the matching [rkeys] entry, followed by the audience gates.
 *
 * Gates are written for a top-level post only ([replyTo] == null): a threadgate when
 * the [ReplyAudience] is not [ReplyAudience.Everyone], a postgate when quotes are
 * off. Both share the post's rkey, as the lexicon requires. A threadgate's rkey must
 * match the thread root's, so a reply gets neither.
 *
 * Each record's `JsonObject` is built once; that same object goes into the write and
 * into [computeRecordCid], so the computed CID is the one the server assigns to the
 * bytes actually sent.
 *
 * Currently exactly one post is supported.
 */
@OptIn(ExperimentalTime::class)
internal fun buildThreadBatch(
    did: String,
    posts: List<PreparedPost>,
    rkeys: List<String>,
    replyTo: ReplyRefs?,
    audience: PostAudience,
    now: Instant,
): ThreadBatch {
    require(posts.size == 1) { "buildThreadBatch supports exactly one post, got ${posts.size}" }
    require(rkeys.size == posts.size) { "need one rkey per post: ${posts.size} posts, ${rkeys.size} rkeys" }

    val prepared = posts.single()
    val rkey = rkeys.single()
    val createdAt = Datetime(now.toString())

    val postRecord =
        encodeRecord(
            Post.serializer(),
            Post(
                text = prepared.text,
                createdAt = createdAt,
                reply =
                    replyTo
                        ?.let { AtField.Defined(PostReplyRef(parent = it.parent, root = it.root)) }
                        ?: AtField.Missing,
                embed = prepared.embed,
                facets = if (prepared.facets.isEmpty()) AtField.Missing else AtField.Defined(prepared.facets),
                langs =
                    if (prepared.langs.isEmpty()) {
                        AtField.Missing
                    } else {
                        AtField.Defined(prepared.langs.map(::Language))
                    },
            ),
            POST_COLLECTION,
        )
    val postUri = AtUri("at://$did/$POST_COLLECTION/$rkey")
    val postRef = StrongRef(uri = postUri, cid = computeRecordCid(postRecord))

    val writes = mutableListOf<ApplyWritesRequestWritesUnion>(createWrite(POST_COLLECTION, rkey, postRecord))

    // Gates are top-level only: a reply never carries either.
    val isTopLevel = replyTo == null
    if (isTopLevel && audience.reply != ReplyAudience.Everyone) {
        val threadgate =
            Threadgate(
                allow = AtField.Defined(threadgateAllowRules(audience.reply)),
                createdAt = createdAt,
                post = postUri,
            )
        writes += createWrite(THREADGATE_COLLECTION, rkey, encodeRecord(Threadgate.serializer(), threadgate, THREADGATE_COLLECTION))
    }
    if (isTopLevel && !audience.allowQuotes) {
        val postgate =
            Postgate(
                createdAt = createdAt,
                embeddingRules = AtField.Defined(listOf<PostgateEmbeddingRulesUnion>(PostgateDisableRule())),
                post = postUri,
            )
        writes += createWrite(POSTGATE_COLLECTION, rkey, encodeRecord(Postgate.serializer(), postgate, POSTGATE_COLLECTION))
    }

    return ThreadBatch(writes = writes, posts = listOf(postRef))
}

private fun createWrite(
    collection: String,
    rkey: String,
    record: JsonObject,
): ApplyWritesCreate =
    ApplyWritesCreate(
        collection = Nsid(collection),
        rkey = AtField.Defined(RecordKey(rkey)),
        value = record,
    )

// Maps the reply audience to threadgate allow rules. Nobody → empty list
// (no one); a combination → exactly the checked groups' rules. Everyone is
// unreachable here (the caller omits the threadgate entirely).
private fun threadgateAllowRules(reply: ReplyAudience): List<ThreadgateAllowUnion> =
    when (reply) {
        ReplyAudience.Everyone, ReplyAudience.Nobody -> emptyList()
        is ReplyAudience.Combination ->
            buildList {
                if (reply.followers) add(ThreadgateFollowerRule())
                if (reply.following) add(ThreadgateFollowingRule())
                if (reply.mentioned) add(ThreadgateMentionRule())
            }
    }
