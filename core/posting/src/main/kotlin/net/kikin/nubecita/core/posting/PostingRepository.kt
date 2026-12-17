package net.kikin.nubecita.core.posting

import io.github.kikin81.atproto.app.bsky.richtext.Facet
import io.github.kikin81.atproto.runtime.AtUri

/**
 * Authoring surface for AT Protocol `app.bsky.feed.post` records.
 *
 * Implementations are responsible for:
 *
 * 1. Reading bytes for each [ComposerAttachment] (typically via
 *    [android.content.ContentResolver]).
 * 2. Uploading those bytes **in parallel** via the SDK's
 *    `RepoService.uploadBlob(...)` and collecting the returned
 *    `Blob` references.
 * 3. Constructing the `app.bsky.feed.post` record with optional
 *    `reply` (when [ReplyRefs] is non-null) and optional `embed.images`
 *    (when attachments are non-empty).
 * 4. Submitting the record via `RepoService.createRecord(...)` and
 *    returning the resulting AT URI.
 *
 * The contract is "all-or-nothing": if any blob upload fails, the
 * record is **not** created and the call returns
 * `Result.failure(ComposerError.UploadFailed(index, cause))`. There is
 * no partial-success state for the composer to recover from.
 *
 * Failures are typed via [ComposerError], a [Throwable] hierarchy
 * carried through `kotlin.Result`'s exception channel — consumers
 * unwrap with `result.exceptionOrNull() as? ComposerError` and
 * `when`-match exhaustively.
 */
interface PostingRepository {
    /**
     * Submit a single `app.bsky.feed.post` record.
     *
     * @param text The record's `text` field. The caller is expected to
     *   have validated against the AT Protocol 300-grapheme limit; the
     *   repository does not re-validate.
     * @param attachments Up to 4 images (lexicon cap). Empty list for a
     *   text-only post. Order is preserved into the record's
     *   `embed.images` array.
     * @param replyTo Non-null in reply mode, carries both the parent
     *   and root [io.github.kikin81.atproto.com.atproto.repo.StrongRef]s.
     *   Null for a top-level new post.
     * @param langs BCP-47 language tags to set on the post's `langs`
     *   field. `null` means "let the repository derive a default from
     *   the device's primary locale" — the typical V1 case. An explicit
     *   non-null list overrides that default and lets a future per-post
     *   override UI plumb caller-chosen tags through. Invalid tags
     *   (those that don't round-trip through `Locale.forLanguageTag`)
     *   are dropped silently. Empty lists — explicit or after dropping
     *   invalid entries — produce a record with no `langs` field at all
     *   (`AtField.Missing`), letting custom feeds fall back to whatever
     *   server-side detection they prefer.
     * @param audience Who may reply / quote the post — **top-level posts only**.
     *   For [PostAudience.DEFAULT] (anyone replies, quotes allowed) nothing extra
     *   is written. Otherwise the matching `app.bsky.feed.threadgate` /
     *   `app.bsky.feed.postgate` records are created at the new post's rkey
     *   **best-effort** — a gate-write failure is logged and does NOT fail the post
     *   (the post is already live). **Ignored on replies** ([replyTo] non-null): a
     *   threadgate's rkey must match the thread root's, not a reply's. A gate-write
     *   failure is currently swallowed (not surfaced to the user); routing it to a
     *   "couldn't apply audience" snackbar needs this return type to carry the gate
     *   outcome and is tracked as nubecita-33bw.8.
     * @param quote The quoted post's
     *   [io.github.kikin81.atproto.com.atproto.repo.StrongRef] (`uri` + `cid`), or
     *   `null` for a non-quote post. When non-null the record carries an
     *   `app.bsky.embed.record` embed, or `app.bsky.embed.recordWithMedia` when
     *   [attachments] or [external] are also present. Orthogonal to [replyTo] — a
     *   post may both reply and quote (`reply` and `embed` are independent fields).
     *   An empty-text quote is valid: the embed itself is the content.
     * @param external A resolved external link card ([LinkPreview]), or `null`. When
     *   non-null and there are no [attachments], the record carries an
     *   `app.bsky.embed.external` embed (or `app.bsky.embed.recordWithMedia` when
     *   also quoting). Mutually exclusive with [attachments] — images win the media
     *   slot, so a card is dropped when images are present. The thumbnail is fetched
     *   and uploaded best-effort; a thumbnail failure does not fail the post.
     * @return `Result.success(uri)` on a successful submission carrying
     *   the new record's AT URI; `Result.failure(ComposerError)` on any
     *   typed failure mode.
     */
    suspend fun createPost(
        text: String,
        attachments: List<ComposerAttachment>,
        replyTo: ReplyRefs?,
        langs: List<String>? = null,
        audience: PostAudience = PostAudience.DEFAULT,
        quote: io.github.kikin81.atproto.com.atproto.repo.StrongRef? = null,
        external: LinkPreview? = null,
        video: ComposerVideoEmbed? = null,
    ): Result<AtUri>

    /**
     * Rewrite the viewer's own post [postUri] in place (Bluesky post editing).
     *
     * Reads the record from the account's repository (not the AppView's
     * copy), refuses with [ComposerError.PostChanged] unless its CID is still
     * [expectedCid], replaces the text with [text] (facets re-extracted from
     * it) and the languages with [langs] (empty removes them), and writes it
     * back with `putRecord` swapped on [expectedCid]. Every other field —
     * embed, reply, labels, `createdAt`, fields this client doesn't model —
     * is carried over byte for byte.
     *
     * Success means the repository took the write, not that Bluesky accepted
     * the edit: the AppView applies its own rules afterwards, and confirming
     * that is the caller's job.
     */
    suspend fun editPost(
        postUri: AtUri,
        expectedCid: String,
        text: String,
        langs: List<String>,
    ): Result<EditedPostRecord>
}

/**
 * What [PostingRepository.editPost] wrote: the new record's [cid] and its
 * content fields, so callers can show the edit before the AppView catches up.
 */
data class EditedPostRecord(
    val cid: String,
    val text: String,
    val facets: List<Facet>,
    val langs: List<String>,
)
