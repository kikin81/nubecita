# Composer Threads Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Write a thread in the composer and publish it in one atomic `com.atproto.repo.applyWrites` batch as a self-reply chain; drafts hold a thread too.

**Architecture:** atproto-kotlin gains DAG-CBOR encoding, record CIDs and TID generation. `:core:posting` builds one batch (posts, threadgate, postgates) with rkeys and CIDs fixed on the device; `:core:posts`' `OutgoingPostStore` keeps one entry per post tied by a thread id and retries idempotently. The composer's flat state becomes a list of per-post states, each backed by a `ComposerPostEditor` that owns that post's `TextFieldState`, scanners and uploads.

**Tech Stack:** Kotlin 2.3, Compose M3 Expressive, Hilt, atproto-kotlin (`runtime` is Kotlin Multiplatform, tests in `commonTest` with `kotlin.test`), JUnit 5 + MockK + Turbine, AGP screenshot test suites.

**Spec:** `docs/superpowers/specs/2026-12-18-composer-threads-design.md` (executors read both; `§n` below points into it).

## Global Constraints

- Thread cap: `PostingRepository.MAX_THREAD_POSTS = 25`. Server hard limit: 200 writes per batch.
- Per post: at most 300 graphemes **and** 3,000 UTF-8 bytes. Draft text: `DraftRepository.MAX_GRAPHEMES` (1,000) per post.
- One write path: every post, single or thread, goes through `applyWrites` with `validate = true`.
- Rkeys are TIDs, strictly increasing from post 1 to N, picked once per submit and reused by every retry. `createdAt` is the send time for post 1 and +1 ms per following post.
- A reply reference between thread posts is `at://<did>/app.bsky.feed.post/<rkey>` plus the CID computed from the exact JSON sent.
- Gates only when the thread has no reply target: one threadgate at post 1's rkey when replies are limited; a postgate at every post's rkey when quotes are off.
- Edit mode stays one post: no add button, no ⋮ menu, no drafts.
- Flavored modules (use `testProductionDebugUnitTest` / `lintProductionDebug`): `:core:posting`, `:core:posts`, `:core:drafts`, `:core:analytics`, `:feature:composer:impl`, `:app`. Unflavored: `:designsystem`, `:feature:postdetail:impl`.
- An interface change updates every implementor in the same task, bench fakes included (`core/*/src/bench/`); compile the bench variant (`:app:compileBenchDebugKotlin`) before committing such a task.
- New strings ship with their `values-b+es+419` and `values-pt-rBR` translations in the same commit (use the `translate-strings` skill).
- Screenshot baselines are never committed from a Mac: add the `update-baselines` label and let CI's bot commit them; `gh stack sync` before the next push.
- No `!!`. No `--no-verify`. Commits: Conventional, `Refs: <bd-id>` footer, no attribution lines. Never push to `main`.
- Real-network checks run from a build on a device already signed in to Francisco's own account. Nobody types or reads that account's password. Announce each real post before sending it; delete it afterwards. The account's handle is never written into this public repo.
- Emulators `Nubecita_Social`, `Pixel_10_Pro` and `Pixel_10_Pro_Fold` hold real sessions: never install a bench build on them or clear their data.

## Review Focus

1. **Text that is short in graphemes but long in bytes** (300 family-emoji sequences is far over 3,000 bytes) → Post is disabled and the counter is in its error state, instead of the server rejecting the batch. (Task 4 test `emoji text within 300 graphemes but over 3000 bytes is over limit`.)
2. **A post removed while its video is still uploading** → the upload is cancelled and nothing is written to state for a post id that no longer exists. (Task 5.1 test `removing a post cancels its upload and ignores its late result`.)
3. **Retry while offline** → the "did it land?" lookup fails, the thread stays Failed and no batch is sent. (Task 2 test `retry stays failed when the lookup fails`.)
4. **An image upload fails on post 3 of 5** → no `applyWrites` call is made and the error names post 3. (Task 1 test `upload failure in a later post sends nothing and names the post`.)
5. **A thread draft from the official app with an empty post in the middle** → it opens, Post stays disabled until the post has content, and a save writes it back without dropping or shifting that post. (Task 6 test `empty middle post round-trips at its own origin`.)

---

## Stack layout

Three things land on their own, in this order, before the stack:

- **Task S** in `~/code/atproto-kotlin` (its own bd issue, PR and release there).
- **Task D** (`nubecita-mwb8`): this plan, the spec and the OpenSpec change `openspec/changes/add-composer-threads/`, as a docs PR to `main`.
- **Task P** (`nubecita-wq6b`): a standalone `refactor(posting)` PR to `main`.

Tasks 1–9 are bd epic `nubecita-951m`'s children `nubecita-951m.1` … `.9`, in task order, one `gh stack`, one PR per task, each PR titled with the task's commit subject. Per-child gate: lint and unit tests of the touched modules. Top-of-stack gate (Task 9): `./gradlew :app:assembleDebug`, `spotlessCheck lint :app:checkSortDependencies`, `jacocoTestReportAggregated`, and the compose-expert skill on `git diff origin/main...HEAD`.

---

### Task S (atproto-kotlin): record CIDs and TIDs in `runtime`

Work in a fresh worktree of `~/code/atproto-kotlin` off `origin/main` (the local checkout is on a stale branch). Follow that repo's `AGENTS.md` for its bd and PR conventions. Run tests with `./gradlew :runtime:jvmTest`; finish with `./gradlew check`.

**Files** (all under `runtime/src/commonMain/kotlin/io/github/kikin81/atproto/runtime/`, tests mirrored under `commonTest`):
- Create: `DagCbor.kt`, `Sha256.kt` (internal), `Base32.kt` (internal), `RecordCid.kt`, `Tids.kt`
- Test: `DagCborTest.kt`, `Sha256Test.kt`, `RecordCidTest.kt`, `RecordCidGoldenTest.kt`, `TidsTest.kt`

**Interfaces — Produces:**
- `public fun encodeDagCbor(value: JsonElement): ByteArray` — throws `IllegalArgumentException` for a non-integer number, an integer outside `Long`, or a malformed `$link` / `$bytes` object.
- `public fun computeRecordCid(record: JsonObject): Cid` — the input is what `encodeRecord(...)` returns (it carries `$type`).
- `public object Tids { fun next(previous: Tid? = null, nowMicros: Long = <system clock>, clockId: Int = <random 0..1023>): Tid; fun timestampMicros(tid: Tid): Long }`

- [ ] **S.1 DAG-CBOR.** Failing tests first (`DagCborTest`), asserting hex of the output:
  - `{"b":1,"aa":2,"a":3}` → `a361610361620162616102` (keys by UTF-8 length, then bytewise)
  - integers: `23`→`17`, `24`→`1818`, `255`→`18ff`, `256`→`190100`, `65535`→`19ffff`, `65536`→`1a00010000`, `4294967296`→`1b0000000100000000`, `-1`→`20`, `-25`→`3818`
  - `null`→`f6`, `true`→`f5`, `false`→`f4`, `"é"`→`62c3a9`, `[]`→`80`, `{}`→`a0`
  - `1.5` and `1e3` throw `IllegalArgumentException`
  - `{"$bytes":"AQID"}` → `43010203`
  - `{"$link":"bafyreigbtj4x7ip5legnfznufuopl4sg4knzc2cof6duas4b3q2fy6swua"}` → tag 42 over a 37-byte string: assert the output starts with `d82a58250001711220` and is 41 bytes long
  - a `$link` that is not a base32 CIDv1 (`"Qm…"`, `"zb2…"`) throws
  Then implement. A map with exactly one key `$link` (string value) is a CID link: tag 42, byte string of `0x00` + the decoded CID bytes. A map with exactly one key `$bytes` is a byte string. Everything else is a plain map.
- [ ] **S.2 SHA-256, base32 and the CID.** Failing tests: `Sha256Test` — `""` → `e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855`, `"abc"` → `ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad`, and a 1,000-byte input of `0x61` checked against the JVM's `MessageDigest` in a `jvmTest`. `RecordCidTest` — `computeRecordCid(JsonObject(emptyMap()))` → `bafyreigbtj4x7ip5legnfznufuopl4sg4knzc2cof6duas4b3q2fy6swua`; `{"b":1,"aa":2,"a":3}` → `bafyreicxw42edr4omm743u4ki2flxxtouo6dhad2rsbwuyd6ebx42dfptq`. Implement SHA-256 in pure Kotlin in `commonMain` (no new dependency; iOS has no `MessageDigest`). CID string = `"b"` + lower-case unpadded base32 of `01 71 12 20` + digest.
- [ ] **S.3 TIDs.** Failing tests (`TidsTest`): the result is 13 characters from `234567abcdefghijklmnopqrstuvwxyz`, first character in `234567abcdefghij`; `next(nowMicros = 1_700_000_000_000_000, clockId = 0)` round-trips through `timestampMicros`; `next(previous = t, nowMicros = <earlier than t>)` returns a TID whose `timestampMicros` is `t`'s + 1; 100 chained calls with a frozen clock are strictly increasing as strings. Implement: 64-bit value = `timestampMicros shl 10 or clockId`, base32-sortable, big-endian, 13 characters.
- [ ] **S.4 Golden records.** `RecordCidGoldenTest` holds `(json, cid)` pairs as Kotlin string constants and asserts `computeRecordCid(Json.parseToJsonElement(json).jsonObject).raw == cid` for each. Sources, and nothing else:
  - the three entries of `bluesky-social/atproto-interop-tests` → `data-model/data-model-fixtures.json` (CC0). For these also assert `encodeDagCbor(json)` equals the decoded `cbor_base64`.
  - public `app.bsky.feed.post` records of the project's own account (`nubecita.app`), fetched with unauthenticated `com.atproto.repo.listRecords`, choosing at least one each of: plain text with non-ASCII, facets + langs, images, external, record (quote), reply. Record which embed types that account has never posted (expected: gallery, video, recordWithMedia) in the PR description; Task 1's real-network check supplies those and a follow-up SDK PR adds them.
- [ ] **S.5** `./gradlew check` → PASS. Commit `feat(runtime): compute record CIDs and generate TIDs`, open the PR. After Francisco merges it, semantic-release publishes a minor version; note the version number for Task P.

---

### Task D: docs PR

- [ ] Branch `docs/<bd-id>-add-composer-threads` off `main`. Commit the spec, this plan, and the OpenSpec change `openspec/changes/add-composer-threads/` (proposal, design pointing at the spec, tasks mirroring Tasks P and 1–9, and delta specs for `feature-composer`, `core-posting`, `core-drafts`, `post-audience`; the post-audience delta replaces "gate write failure does not fail the post" with "gates are written in the same batch as the post"). `openspec validate add-composer-threads --strict` → valid. PR to `main` with `Closes: <docs bd id>`.

---

### Task P: `refactor(posting): publish through one applyWrites batch`

Standalone PR off `main`, after Task S's version is on Maven Central.

**Files:**
- Modify: `gradle/libs.versions.toml` (`atproto` → Task S's version), `core/posting/build.gradle.kts` (add `:core:logging`, keep dependencies sorted)
- Create: `core/posting/src/main/kotlin/net/kikin/nubecita/core/posting/internal/ThreadBatch.kt`
- Modify: `core/posting/.../internal/DefaultPostingRepository.kt` (replace `createRecord` + `applyAudienceGates` with the batch; delete `applyAudienceGates`)
- Test: `core/posting/src/test/.../internal/ThreadBatchTest.kt` (new), `DefaultPostingRepositoryTest.kt` (update)

**Interfaces — Produces:**
```kotlin
internal data class PreparedPost(val text: String, val facets: List<Facet>, val embed: AtField<PostEmbedUnion>, val langs: List<String>)
internal data class ThreadBatch(val writes: List<ApplyWritesRequestWritesUnion>, val posts: List<StrongRef>)
internal fun buildThreadBatch(did: String, posts: List<PreparedPost>, rkeys: List<String>, replyTo: ReplyRefs?, audience: PostAudience, now: Instant): ThreadBatch
internal class PostCidMismatchException(val position: Int) : Exception("Computed CID differs from the server's for post #$position")
```
`ThreadBatch.posts[i]` is the computed reference of post i. Use the embed union type `resolveEmbed` already returns. In this task `buildThreadBatch` requires `posts.size == 1`; Task 1 lifts that.

- [ ] **P.1** Failing tests in `ThreadBatchTest` for one post (fixed `did`, rkey `3lddddddddd2a`, `now = 2026-12-18T12:00:00Z`):
  - `single post is one create at the given rkey` — one `ApplyWritesCreate`, collection `app.bsky.feed.post`, `rkey` as given, record `createdAt == "2026-12-18T12:00:00Z"`, `$type` present.
  - `computed reference matches the sent JSON` — `posts[0].cid == computeRecordCid(<the write's record JsonObject>)` and `posts[0].uri == at://<did>/app.bsky.feed.post/3lddddddddd2a`.
  - `limited replies add a threadgate at the post rkey`; `quotes off adds a postgate at the post rkey`; `default audience adds no gate`; `a reply target adds no gate whatever the audience` — assert collections (`app.bsky.feed.threadgate`, `app.bsky.feed.postgate`), rkeys, and that each gate's `post` field is the post's URI. Reuse the existing threadgate rule mapping.
  - `reply target is written as the post's reply` — `reply.root` and `reply.parent` equal `replyTo`'s.
- [ ] **P.2** `./gradlew :core:posting:testProductionDebugUnitTest --tests '*ThreadBatchTest*'` → FAIL (unresolved `buildThreadBatch`). Implement it. → PASS.
- [ ] **P.3** Update `DefaultPostingRepositoryTest`: every existing `createRecord` assertion becomes an assertion on the single `applyWrites` request (`validate == true`, `repo == did`); add `gates travel in the same request as the post` (one request, no later `createRecord`), `a mismatching returned cid is reported and the post still succeeds` (mock `CrashReporter`, verify `recordException(ofType<PostCidMismatchException>())`, result is success), `absent results returns the computed uri` (response `results = null`).
- [ ] **P.4** Change `createPost`: after uploads/facets/embed (unchanged), build a `PreparedPost`, call `buildThreadBatch(did, listOf(it), listOf(Tids.next().raw), replyTo, audience, Clock.System.now())`, send `repo.applyWrites(ApplyWritesRequest(repo = AtIdentifier(did), validate = true, writes = batch.writes))`, compare CIDs, return the URI. Inject `CrashReporter`. `create_post` analytics stays where it is. Tests → PASS; `./gradlew :core:posting:lintProductionDebug :app:compileBenchDebugKotlin` → PASS.
- [ ] **P.5 Real-network check 1** (spec §12). Announce it to Francisco first. On a device already signed in to his account with a local `productionDebug` build: post once with limited replies and quotes off. In logcat the repository's debug line shows the computed CID equal to the returned one; `com.atproto.repo.getRecord` (unauthenticated) finds the threadgate and the postgate at the post's rkey. Delete the post. Put the outcome in the PR description.
- [ ] **P.6** Commit `refactor(posting): publish through one applyWrites batch`; PR to `main` with `Closes: <P bd id>` and a note that `nubecita-33bw.8` is closed by it (close that issue after merge).

---

### Task 1: `feat(posting): publish a thread`

**Files:**
- Create: `core/posting/src/main/kotlin/net/kikin/nubecita/core/posting/ThreadSubmission.kt`
- Modify: `PostingRepository.kt`, `internal/ThreadBatch.kt`, `internal/DefaultPostingRepository.kt`, `core/posting/src/bench/.../BenchFakePostingRepository.kt`, `feature/composer/impl/src/test/.../ForwardingOutgoingPostStore.kt` if it stops compiling
- Create then delete in Task 9: `app/src/debug/java/net/kikin/nubecita/debug/ThreadProbeReceiver.kt` and its `app/src/debug/AndroidManifest.xml` entry
- Test: `ThreadBatchTest.kt`, `DefaultPostingRepositoryTest.kt`

**Interfaces — Produces:**
```kotlin
data class ThreadPostContent(val text: String, val attachments: List<ComposerAttachment> = emptyList(), val quote: StrongRef? = null, val external: LinkPreview? = null, val video: ComposerVideoEmbed? = null)
data class ThreadSubmission(val posts: List<ThreadPostContent>, val rkeys: List<String>, val replyTo: ReplyRefs? = null, val langs: List<String>? = null, val audience: PostAudience = PostAudience.DEFAULT)
    // init: posts non-empty, posts.size == rkeys.size, posts.size <= MAX_THREAD_POSTS, rkeys strictly increasing
interface PostingRepository {
    fun newRkeys(count: Int): List<String>                                             // strictly increasing TIDs
    suspend fun publishThread(submission: ThreadSubmission): Result<List<AtUri>>       // URIs in post order
    suspend fun confirmPublished(submission: ThreadSubmission): Result<List<AtUri>?>   // null = post 1's record does not exist
    companion object { const val MAX_THREAD_POSTS = 25 }
}
data class ComposerError.UploadFailed(val attachmentIndex: Int, override val cause: Throwable, val postIndex: Int = 0)
```
`createPost` becomes `publishThread(ThreadSubmission(listOf(content), newRkeys(1), …)).map { it.first() }`. `create_post` is logged once per `publishThread` success, and once by `confirmPublished` when it finds the thread (`hasMedia` / `isQuote` / `hasExternal` true if any post has one; `isReply = replyTo != null`).

- [ ] **1.1** Failing `ThreadBatchTest` cases for three posts: `posts are created in order at the given rkeys`; `createdAt is one millisecond apart` (`…12:00:00Z`, `…12:00:00.001Z`, `…12:00:00.002Z`); `each post replies to the one before and roots at the first` (post 2: root = parent = `posts[0]`; post 3: root = `posts[0]`, parent = `posts[1]`; each CID recomputed from the sent JSON of the referenced write); `a reply thread roots at the target's root` (post 1: `replyTo` as given; post 2: root = `replyTo.root`, parent = `posts[0]`); `threadgate only on the first post, postgate on every post` (limited replies + quotes off, 3 posts → 3 post creates, 1 threadgate at rkey 1, 3 postgates); `reply thread has no gates`. Remove the `size == 1` requirement. → PASS.
- [ ] **1.2** Failing `DefaultPostingRepositoryTest` cases: `publishThread sends one applyWrites and returns uris in order`; `upload failure in a later post sends nothing and names the post` (third post's upload throws → `UploadFailed(postIndex = 2, …)`, zero `applyWrites` calls); `langs are resolved once and written on every post`; `newRkeys returns strictly increasing tids`; `confirmPublished returns the thread uris when post 1 exists and logs create_post`; `confirmPublished returns null on RecordNotFound`; `confirmPublished fails on a network error`; `no session is Unauthorized and sends nothing`. Implement. `confirmPublished` uses `repo.getRecord(repo = did, collection = app.bsky.feed.post, rkey = rkeys[0])`.
- [ ] **1.3** Bench fake: `newRkeys` returns `count` fresh TIDs, `publishThread` returns one made-up URI per post under `did:plc:bench`, `confirmPublished` returns `null`. `./gradlew :core:posting:testProductionDebugUnitTest :core:posting:lintProductionDebug :app:compileBenchDebugKotlin` → PASS.
- [ ] **1.4 Debug probe.** `ThreadProbeReceiver` (debug source set only, `exported=false`; trigger: `adb shell am broadcast -n net.kikin.nubecita/.debug.ThreadProbeReceiver --es first "<text>" --es second "<text>"`): calls `publishThread` with two posts and logs the returned URIs under tag `ThreadProbe`. An optional `--ez again true` sends the same rkeys a second time and logs the server's error name.
- [ ] **1.5 Real-network check 2** (spec §12). Announce it first. Send the two-post probe from the signed-in device. Verify with unauthenticated `getRecord`: post 2's `reply.parent.cid` equals post 1's CID as the server reports it; no `PostCidMismatchException` in logcat; the app shows 1/2 and 2/2; record what the server answers to the repeated rkey in the PR description and in bd. Also post, read back and delete one record for each embed type Task S listed as missing, and open the follow-up SDK PR that adds them as golden records. Delete every test post.
- [ ] **1.6** Commit `feat(posting): publish a thread in one batch`.

---

### Task 2: `feat(posts): outgoing threads in the store`

**Files:**
- Modify: `core/posting/.../OutgoingPost.kt`, `OutgoingPostStore.kt`; `core/posts/.../internal/DefaultOutgoingPostStore.kt`; `feature/postdetail/impl/.../PostDetailViewModel.kt` (`visibleIn`); `app/src/main/java/net/kikin/nubecita/shell/MainShell.kt` (failure snackbar); `feature/composer/impl/src/test/.../ForwardingOutgoingPostStore.kt`
- Test: `core/posts/src/test/.../DefaultOutgoingPostStoreTest.kt`, `core/posting/src/test/.../OutgoingPostTest.kt` (new), the post-detail ViewModel test that covers outgoing replies

**Interfaces — Produces:**
```kotlin
data class ThreadDraft(val posts: List<ThreadPostContent>, val replyTo: ReplyRefs? = null, val replyToUri: String? = null, val langs: List<String>? = null, val audience: PostAudience = PostAudience.DEFAULT, val ownedCopyUris: List<Uri> = emptyList(), val draftId: String? = null)
interface OutgoingPostStore { fun submitThread(thread: ThreadDraft): String /* thread id */ }   // submit/retry/discard keep their signatures
data class OutgoingPost(…, val threadId: String, val threadIndex: Int, val threadSize: Int)
fun List<OutgoingPost>.failedThreadIds(): Set<String>     // in OutgoingPost.kt
```
Entry i's `draft` is a `PostDraft` with that post's content; `draft.replyToUri` is the thread's `replyToUri` for entry 0 and the previous entry's `post.id` for the rest (local id while Sending/Failed, real URI once Sent). `submit(draft)` is `submitThread` of one post. `retry(localId)` and `discard(localId)` act on the entry's whole thread.

- [ ] **2.1** Failing store tests: `a thread adds one entry per post, newest thread first, in post order`; `entries of a thread chain by reply uri`; `rkeys are requested once and reused on retry` (capture both `ThreadSubmission`s, equal `rkeys`); `all entries move to Sent together and take the server uris, reply uris included`; `all entries move to Failed together`; `retry finds a landed thread and does not resend` (`confirmPublished` returns URIs → Sent, zero further `publishThread` calls); `retry stays failed when the lookup fails`; `retry resends when the thread is not there` (`confirmPublished` → `null`); `discard removes the whole thread and deletes its copies once`; `owned copies and the source draft are deleted once per thread on Sent`; `reply count is noted only for the thread's own reply target`; `trimming keeps the newest 20 sent threads and never part of one` (21 threads of 2 → 40 entries); `a single post still works through submit`.
- [ ] **2.2** Implement in `DefaultOutgoingPostStore` (keep a private map thread id → `ThreadDraft` + rkeys + local ids; `send` first calls `confirmPublished` only on a retry). `./gradlew :core:posts:testProductionDebugUnitTest` → PASS.
- [ ] **2.3** `OutgoingPostTest`: `failedThreadIds returns one id for a failed thread of three`. `MainShell` keys its "couldn't send" snackbar on `failedThreadIds()` and retries with any local id of that thread.
- [ ] **2.4** Post detail: failing test `outgoing chain shows under the focus at once` (outgoing entries A→B→C where A replies to the focus: all three visible, in order, before any is loaded). Change `visibleIn` so a visible outgoing entry's `post.id` joins `parents` (walk entries in thread order). `./gradlew :feature:postdetail:impl:testDebugUnitTest` → PASS.
- [ ] **2.5** `./gradlew :core:posts:lintProductionDebug :feature:postdetail:impl:lintDebug :app:compileBenchDebugKotlin :app:compileProductionDebugKotlin` → PASS. Commit `feat(posts): keep an outgoing thread as one retryable unit`.

---

### Task 3: `refactor(composer): state as a list of posts`

No visible change; no screenshot baseline changes. Exactly one post exists after this task.

**Files:**
- Create: `feature/composer/impl/.../state/ComposerPostState.kt`, `feature/composer/impl/.../internal/ComposerPostEditor.kt`
- Modify: `state/ComposerState.kt`, `ComposerViewModel.kt`, `ComposerScreen.kt`, `internal/ComposerDraftContent.kt`, every composer test and screenshot fixture that builds a `ComposerState`
- Test: `feature/composer/impl/src/test/.../internal/ComposerPostEditorTest.kt` (new); existing ViewModel tests stay green

**Interfaces — Produces:**
```kotlin
@Immutable internal data class ComposerPostState(
    val id: String,
    val graphemeCount: Int = 0, val isOverLimit: Boolean = false,
    val attachments: ImmutableList<ComposerAttachment> = persistentListOf(),
    val video: ComposerVideo? = null, val externalLink: <today's type>, val pickedGif: <today's type>, val restoredLink: RestoredLink? = null,
    val quotePostUri: String? = null, val quotePostLoad: QuoteLoadStatus = <today's default>,
) { val isGalleryMissingAlt: Boolean; val hasGif: Boolean; fun hasContent(text: CharSequence): Boolean }
@Immutable internal data class AltEditTarget(val postId: String, val index: Int)   // index VIDEO_ALT_EDIT_TARGET = the video

// ComposerState: these fields move into ComposerPostState and are removed from ComposerState;
// it gains:
val posts: ImmutableList<ComposerPostState>   // never empty
val activePostId: String
val altEditTarget: AltEditTarget?
val activePost: ComposerPostState get()

internal class ComposerPostEditor(
    val id: String,
    initialText: String,
    scope: CoroutineScope,                       // a child of viewModelScope; close() cancels it
    deps: ComposerPostEditor.Deps,               // quotePostFetcher, externalLinkMetadataRepository, videoUploadRepository, sharedMediaStore, applicationScope
    private val update: ((ComposerPostState) -> ComposerPostState) -> Unit,
    private val onMentionQuery: (String?) -> Unit,
) {
    val textFieldState: TextFieldState
    val videoProgress: StateFlow<Float?>
    fun close()                                  // cancels upload, link and quote fetches; deletes owned copies
}
// ComposerViewModel:
fun textFieldState(postId: String): TextFieldState
val textFieldState: TextFieldState               // the active post's; kept so the screen changes little in this task
```
Everything that today hangs off the single field moves into the editor: the snapshot collector, `quoteLinkScanner`, `externalLinkScanner`, `externalFetchJob`, `quoteFetchJob`, `videoUploadJob`, `_videoProgress`, `cardedLinkText`, `ownedCopyUris`, and the handlers that only touch one post (attachments, alt text, GIF, video, link, quote). Thread-wide logic stays in the ViewModel: languages, audience, reply parent, drafts, edit mode, submit, typeahead (`queryFlow` is fed by the active editor's `onMentionQuery`). `handleSubmit` builds a one-post `ThreadDraft` and calls `submitThread`.

- [ ] **3.1** Failing `ComposerPostEditorTest`: `typing updates the grapheme count`; `a pasted post link starts a quote fetch and strips the link once loaded`; `a pasted url starts a link-card fetch`; `close cancels a running video upload`; `close deletes owned copies`; `an update after close is ignored`. Drive snapshots with `Snapshot.sendApplyNotifications()` + `runCurrent()`.
- [ ] **3.2** Add the two state types and the editor; move the logic; make the ViewModel hold `private val editors = mutableListOf<ComposerPostEditor>()` with one editor. Update the screen to read `state.activePost.*` and fixtures to build `posts = persistentListOf(ComposerPostState(id = "p1", …))`.
- [ ] **3.3** `./gradlew :feature:composer:impl:testProductionDebugUnitTest` → every pre-existing test passes with only fixture construction changed. `./gradlew :feature:composer:impl:compileProductionDebugScreenshotTestKotlin :feature:composer:impl:lintProductionDebug` → PASS. Push and confirm CI's `screenshot` job passes with **no** baseline change; any diff here is a regression to fix, not to rebaseline.
- [ ] **3.4** Commit `refactor(composer): hold composer state as a list of posts`.

---

### Task 4: `fix(composer): enforce the 3,000-byte text limit`

**Files:** Modify `state/ComposerPostState.kt` (`val byteCount: Int = 0`), `internal/ComposerPostEditor.kt`, `ComposerViewModel.kt` (`const val MAX_TEXT_BYTES = 3000`). Test: `ComposerPostEditorTest.kt`, `ComposerViewModelTest.kt`.

- [ ] **4.1** Failing tests: `emoji text within 300 graphemes but over 3000 bytes is over limit` (300 × `👨‍👩‍👧‍👦` → `graphemeCount == 300`, `byteCount == 7500`, `isOverLimit == true`); `ascii text at 300 graphemes is within limit`; `post is disabled while over the byte limit` (`canSubmit` false). Implement: `isOverLimit = graphemeCount > MAX_GRAPHEMES || byteCount > MAX_TEXT_BYTES`; the counter shows its existing over-limit state.
- [ ] **4.2** Tests + `lintProductionDebug` → PASS. Commit `fix(composer): enforce the 3,000-byte post text limit`.

---

### Task 5: `feat(composer): add, remove and reorder posts, and post a thread`

From here the feature is visible. Three sub-tasks, one PR.

**Interfaces — Produces:**
```kotlin
// ComposerEvent, new:
data object AddPost; data class RemovePost(val postId: String); data class ConfirmRemovePost(val postId: String)
data class MovePost(val postId: String, val up: Boolean); data class PostFocused(val postId: String)
// ComposerEvent, changed: every event raised from a post's own row gains `val postId: String`:
// RemoveAttachment, MoveAttachment, OpenAltEditor, SetAltText, RemoveQuote, RetryQuoteLoad, RemoveExternalLink,
// RemoveGif, RemoveVideo, RetryVideoUpload, OpenVideoAltEditor, SetVideoAlt, PasteImages.
// Toolbar events (AddAttachments, GifPicked, VideoPicked) act on state.activePostId.
// ComposerEffect, new:
data class FocusPost(val postId: String)
// ComposerState, new derived:
val canAddPost: Boolean      // posts.size < MAX_THREAD_POSTS && !isEditing && !submitStatus.isBusy
val isThread: Boolean        // posts.size > 1
// NubecitaIconName.PostAdd("")
```

#### 5.1 ViewModel

**Files:** `state/ComposerEvent.kt`, `state/ComposerEffect.kt`, `state/ComposerState.kt`, `ComposerViewModel.kt`. Test: `ComposerViewModelThreadTest.kt` (new).

- [ ] Failing tests: `add inserts after the active post, activates it and asks for focus`; `add is refused at 25 posts, in edit mode and while submitting`; `remove closes the editor and drops the post`; `removing the active post activates the previous one with the cursor at the end`; `removing the first post activates the new first`; `the last post cannot be removed`; `removing a post with content asks first, an empty one goes at once` (`RemovePost` on a post with content emits the confirm dialog action; `ConfirmRemovePost` removes); `removing a post cancels its upload and ignores its late result`; `move up and down swap neighbours and keep the post active`; `move is refused at the ends`; `focusing another post closes the typeahead and cancels its query`; `toolbar events act on the active post`; `alt editor targets the post that opened it`; `post is disabled when any post is empty, over a limit, missing gallery alt, has an unloaded quote or an unfinished video`; `submit hands the store one thread in order with thread-wide langs, audience and reply target`; `a reply thread sends no audience` (matches today's reply rule); `reply, quote, mention and share routes seed the first post`.
- [ ] Implement. `./gradlew :feature:composer:impl:testProductionDebugUnitTest` → PASS.

#### 5.2 Icon and toolbar

**Files:** `designsystem/.../icon/NubecitaIconName.kt` (+ regenerated `designsystem/src/main/res/font/material_symbols_rounded.ttf` via `scripts/update_material_symbols.sh`; commit the enum and the font together), `internal/ComposerFloatingToolbar.kt`, strings (+ es, pt-BR).

- [ ] `ComposerFloatingToolbar` gains `canAddPost: Boolean`, `showAddPost: Boolean`, `onAddPostClick: () -> Unit` (defaulted parameters go after `modifier`). The button sits last in the pill after a divider, icon `NubecitaIconName.PostAdd`, content description "Add another post". Screenshot fixtures: toolbar with the button at 280dp width, es-419, disabled state.

#### 5.3 Screen

**Files:** `ComposerScreen.kt`; create `internal/ComposerPostRow.kt` and `internal/ComposerPostMenu.kt`; `internal/ComposerDialogAction.kt` (delete-post confirmation); strings (+ es, pt-BR); `src/screenshotTest/` fixtures.

- [ ] The body column renders `state.posts` with `key(post.id)`: avatar rail with a connector line between posts, the post's text field (`viewModel.textFieldState(post.id)`), and that post's media, card or quote. The author name shows on the first post only; `ComposerSummaryLine` shows once under the first post; the reply parent stays above the first post. A post that is not active uses `onSurfaceVariant` for its text (no alpha). A field gaining focus sends `PostFocused`; `FocusPost` requests focus on that post's field and brings it into view.
- [ ] The ⋮ menu (`ComposerPostMenu`) shows on the active post when `state.isThread`: Move up (disabled on the first), Move down (disabled on the last), Delete post. Not shown in edit mode.
- [ ] The top-bar counter reads the active post. An inactive post with `isOverLimit` shows its own count under its text in `colorScheme.error`.
- [ ] Accessibility: each field's label is "Post {i} of {n}" when `isThread`; the Post button's label is "Post thread of {n}" when `isThread`.
- [ ] Screenshot fixtures (light and dark unless noted): three-post thread; ⋮ menu open; blocking inactive post; tablet dialog with a thread (`@PreviewNubecitaScreenPreviews`); es-419 thread. Single-post fixtures change only by the new toolbar button.
- [ ] `./gradlew :feature:composer:impl:compileProductionDebugScreenshotTestKotlin :feature:composer:impl:lintProductionDebug :designsystem:lintDebug` → PASS. Run the compose-expert skill on this task's diff and fix what it finds. Commit `feat(composer): write and post a thread`; label the PR `update-baselines`.

---

### Task 6: `feat(drafts): drafts hold a thread`

**Files:** `core/drafts/.../SavedDraft.kt`, `DraftRepository.kt`, `SavedDraftFixtures.kt`, `internal/DraftWireMapper.kt`, `internal/DefaultDraftRepository.kt`; callers that stop compiling: `feature/composer/impl/.../internal/ComposerDraftContent.kt`, `DraftRowLabels.kt`, `ComposerViewModel.kt` (minimal, one-post adaptation; Task 7 does the real work), `app/.../appfunctions/NubecitaAppFunctions.kt`, `core/posts/.../DefaultOutgoingPostStore.kt` if it reads `DraftContent`. Test: `DraftWireMapperTest.kt`, `DefaultDraftRepositoryTest.kt`.

**Interfaces — Produces:**
```kotlin
@Immutable data class DraftPostContent(val text: String, val quote: StrongRef? = null, val linkUri: String? = null,
    val attachments: ImmutableList<ComposerAttachment> = persistentListOf(), val origin: Int? = null)
@Immutable data class DraftContent(val posts: ImmutableList<DraftPostContent>, val langs: ImmutableList<String>?, val audience: PostAudience)
enum class DraftBlocker { TooManyPosts, ContentWarning, ListReplyRule, Unreadable }     // Thread is renamed
interface DraftRepository { suspend fun save(content: DraftContent, draftId: String? = null, dropOtherDeviceMedia: Boolean = false, openedPostCount: Int? = null): Result<String> }
DraftError.ChangedElsewhere        // data object
```
`origin` is the index of the post in the draft as opened; `null` for a post added since.

- [ ] **6.1** Failing `DraftWireMapperTest` cases: `a three-post draft reads as three posts with origins 0,1,2`; `26 posts is TooManyPosts, 25 opens`; `a content warning on the third post blocks the draft`; `an unreadable shape on a later post blocks the draft`; `media counts are summed across posts`; `another device's media on any post locks the draft`; write side — `posts are written from the base post at their origin` (base post 1 has `topic` and another device's video; the content reorders it to position 0 → the written post 0 carries that `topic` and video); `a new post starts from an empty base`; `a base post nobody points at is dropped`; `empty middle post round-trips at its own origin`; `langs and gates are written once on the draft`. `toWireDraft` takes `imageRefs: List<List<DraftEmbedImage>>` (one list per post).
- [ ] **6.2** Failing `DefaultDraftRepositoryTest` cases: `save fails with ChangedElsewhere when the base has a different post count than opened, and sends nothing`; `save with a matching count updates`; `TooLong is checked on every post`; `a new thread draft is created with every post's images written`; `images dropped from any post are deleted after an update`. Implement; `save` adds no extra read.
- [ ] **6.3** `./gradlew :core:drafts:testProductionDebugUnitTest :core:drafts:lintProductionDebug :app:compileProductionDebugKotlin :app:compileBenchDebugKotlin :feature:composer:impl:testProductionDebugUnitTest` → PASS (the composer still saves and opens one-post drafts; a thread draft shows as blocked there until Task 7 — keep the drafts list treating `postCount > 1` as not openable in this task). Commit `feat(drafts): read and write thread drafts`.

---

### Task 7: `feat(composer): save and open thread drafts`

**Files:** `state/ComposerPostState.kt` (`val originIndex: Int? = null`), `state/ComposerState.kt` (`val openedDraftPostCount: Int? = null`), `internal/ComposerDraftContent.kt`, `ComposerViewModel.kt`, `internal/DraftRowLabels.kt`, `internal/DraftsPickerContent.kt`, strings (+ es, pt-BR). Test: `ComposerViewModelDraftTest.kt`, `DraftRowLabelsTest` if present.

- [ ] **7.1** Failing tests: `opening a thread draft closes the current editors and builds one per post with origins`; `saving sends every post with its origin and the opened post count`; `after a save origins are reset to the new positions and the opened count is the new size`; `a reordered then saved thread keeps each post's origin`; `ChangedElsewhere tells the user, detaches the draft id and clears origins` (the next `SaveDraft` calls `save(draftId = null)`); `a video on any post is left out of the save without a prompt`; `a reply thread cannot be saved` (unchanged rule); `unchanged-draft and content-to-lose checks look at every post`; `a draft of more than 25 posts is listed and not openable`; `a thread draft row shows its post count`.
- [ ] **7.2** Implement. Tests + `lintProductionDebug` → PASS. If a drafts-list fixture changes, label `update-baselines`. Commit `feat(composer): save and reopen thread drafts`.

---

### Task 8: `feat(analytics): thread size on create_post`

**Files:** `core/analytics/.../AnalyticsEvent.kt` (`CreatePost` gains `val threadPosts: String`, param `"thread_posts"`), `core/posting/.../internal/DefaultPostingRepository.kt`, `docs/analytics.md` (registry row: question "do people write threads, and how long"; slot count 40 of 50). Test: `DefaultPostingRepositoryTest.kt`, the analytics validator test.

- [ ] **8.1** Failing tests: `thread_posts buckets` — 1→`"1"`, 2→`"2-3"`, 3→`"2-3"`, 4→`"4-9"`, 9→`"4-9"`, 10→`"10+"`, 25→`"10+"`; `a thread logs one create_post`. Implement `internal fun threadPostsBucket(count: Int): String`. Tests → PASS.
- [ ] **8.2** Commit `feat(analytics): record thread size on create_post`. Tell Francisco the dimension must be registered with his local Admin-API script before the release is promoted.

---

### Task 9: `test(journeys): thread fixtures, journey and device pass`

**Files:** `core/drafts/src/bench/.../BenchFakeDraftRemote.kt` (one three-post thread draft, one 26-post draft); `app/src/journeysTest/composer_thread.journey.xml`; `CLAUDE.md` (editor exception: one `TextFieldState` per post, held by `ComposerPostEditor`; add `composer_thread` to the journeys paragraph); delete `app/src/debug/java/net/kikin/nubecita/debug/ThreadProbeReceiver.kt` and its manifest entry.

- [ ] **9.1** Journey steps (bench build, a bench AVD or a device without a real session): open the composer, type post 1, tap Add another post, type post 2, add an image to post 2, add post 3, open ⋮ on post 3 and Move up, open ⋮ on the last post and Delete post (confirm), tap Post, verify the first post in the feed, open it and verify the second under it, open the profile's Replies tab and verify the second there; reopen the composer, write two posts, close and save as draft, open Drafts, verify the row says 2 posts, open it and verify both posts. Run it on a phone-sized device and at tablet width (`Nubecita_Bench_Fold_4x3` unfolded or `Nubecita_Bench_Desktop`).
- [ ] **9.2 Real-network check 3** (spec §12). Announce it first. From the signed-in device with a local `productionDebug` build: a four-post thread with an image on one post and quotes off; airplane mode on, Post, see one "couldn't send" snackbar and one failed entry group; airplane mode off, Retry, verify exactly four posts exist and each has a postgate; save a two-post draft, reopen it, and open the same draft in the official app to confirm it reads there. Delete everything posted.
- [ ] **9.3** Full gate: `./gradlew :app:assembleDebug`, then `./gradlew spotlessCheck lint :app:checkSortDependencies` in its own invocation, then `./gradlew jacocoTestReportAggregated`. Run the compose-expert skill on `git diff origin/main...HEAD` and fix what it finds.
- [ ] **9.4** Commit `test(journeys): cover writing and posting a thread`. Before `gh stack merge --squash --yes`: check every PR title, confirm no PR has unresolved threads, and that at least one child is titled `feat`.

---

## After the stack

- Close the epic and every child in bd; archive the OpenSpec change; close `nubecita-33bw.8` if Task P did not already.
- Release order (spec §13): promote the threads release at normal priority; about a week later a fixes-only patch at priority 5 for `nubecita-fcpo`, not while a Play review is pending.
- `nubecita-24xp`: `scripts/release-slides/stage_post.py --reply` becomes a two-post thread (the script lives on that issue's branch, not on `main`).
