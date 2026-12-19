package net.kikin.nubecita.core.posting.internal

import io.github.kikin81.atproto.com.atproto.repo.StrongRef
import io.github.kikin81.atproto.runtime.AtUri
import io.github.kikin81.atproto.runtime.Tids
import net.kikin.nubecita.core.posting.ComposerAttachment
import net.kikin.nubecita.core.posting.ComposerVideoEmbed
import net.kikin.nubecita.core.posting.EditedPostRecord
import net.kikin.nubecita.core.posting.LinkPreview
import net.kikin.nubecita.core.posting.PostAudience
import net.kikin.nubecita.core.posting.PostingRepository
import net.kikin.nubecita.core.posting.ReplyRefs
import net.kikin.nubecita.core.posting.ThreadSubmission
import java.util.UUID
import javax.inject.Inject

/**
 * Bench-flavor [PostingRepository]: returns a synthetic AtUri with no network.
 *
 * The bench flavor serves reads but not post writes: the bench HTTP engine
 * (`:core:auth` bench) has no fixtures for a submit's handle lookups and record
 * writes, so the real `DefaultPostingRepository` would fail every submit. This
 * fake makes the offline bench build's
 * compose → submit flow (new post, reply, quote) succeed end to end, which is
 * what an on-device walkthrough of quote-compose needs.
 *
 * It ignores [attachments] (no blob upload) and the [audience] / [quote] gates
 * (no threadgate/postgate/embed records) — the composer's success path only
 * needs a non-null URI to mark the outgoing post sent. Each call mints a
 * random rkey so URIs stay unique within and across app launches (stateless —
 * no collisions even if a future surface persists created posts by URI).
 */
internal class BenchFakePostingRepository
    @Inject
    constructor() : PostingRepository {
        override suspend fun createPost(
            text: String,
            attachments: List<ComposerAttachment>,
            replyTo: ReplyRefs?,
            langs: List<String>?,
            audience: PostAudience,
            quote: StrongRef?,
            external: LinkPreview?,
            video: ComposerVideoEmbed?,
        ): Result<AtUri> = Result.success(AtUri("at://did:plc:bench/app.bsky.feed.post/${UUID.randomUUID()}"))

        override fun newRkeys(count: Int): List<String> = List(count) { Tids.next().raw }

        override suspend fun publishThread(submission: ThreadSubmission): Result<List<AtUri>> = Result.success(submission.rkeys.map { AtUri("at://did:plc:bench/app.bsky.feed.post/$it") })

        // The bench never keeps a thread that was lost: a retry always sends it again.
        override suspend fun confirmPublished(submission: ThreadSubmission): Result<List<AtUri>?> = Result.success(null)

        // Keeps the CID: the bench post repository serves fixed fixtures, so a
        // changed CID would never show up and the editor's confirmation wait
        // would time out. Unchanged, it confirms on the first read and the edit
        // shows through the interaction-cache overlay. Facets are left empty:
        // the bench never resolves mention handles.
        override suspend fun editPost(
            postUri: AtUri,
            expectedCid: String,
            text: String,
            langs: List<String>,
        ): Result<EditedPostRecord> = Result.success(EditedPostRecord(cid = expectedCid, text = text, facets = emptyList(), langs = langs))
    }
