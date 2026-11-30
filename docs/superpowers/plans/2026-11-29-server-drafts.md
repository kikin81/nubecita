# Server Drafts Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let someone save a new post or quote as a draft on their Bluesky account from the
composer, list and reopen drafts, and keep a draft's images on the device that saved it.

**Architecture:** A new flavored module `:core:drafts` owns everything about drafts. A thin
`DraftRemote` is the only flavor-split piece (production: `DraftService`; bench: in-memory).
`DefaultDraftRepository` sits on top of it in both flavors and holds the logic: wire mapping,
update-from-the-server's-copy, confirm-then-create, the image store and the orphan sweep. The
composer gets three new events (`SaveDraft`, `DraftPicked`, `DraftDeleted`) and a
`DraftsViewModel` behind a sheet; no new route, no event bus.

**Tech Stack:** Kotlin, Jetpack Compose (Material 3 Expressive), Hilt, MVI on `MviViewModel`,
atproto-kotlin 10.5.0 (`io.github.kikin81.atproto.app.bsky.draft.*`), JUnit 5 + MockK +
Turbine + Ktor `MockEngine`, AGP screenshot tests.

**Spec:** `openspec/changes/add-server-drafts/design.md` (decisions are cited as D1–D11).

**Landing:** one bd epic, one `gh stack`. Each task below is one bd child, one branch
`feat/<bd-id>-<slug>` and one PR, in this order. The openspec docs PR goes to `main` on its
own first.

| Task | bd child | What |
|---|---|---|
| 1 | `nubecita-4ok.1` | `:core:drafts`: repository, models, bench stand-in, device id |
| 2 | `nubecita-4ok.2` | Composer: save, load, update and post a draft |
| 3 | `nubecita-4ok.3` | Drafts list and top-bar button |
| 4 | `nubecita-4ok.4` | Draft image store: save, reference checks, cleanup |
| 5 | `nubecita-4ok.5` | Image notices in the composer |

## Global Constraints

- Flavored modules touched: `:core:drafts`, `:core:posting`, `:core:posts`, `:core:auth`,
  `:feature:composer:impl`. Use `testProductionDebugUnitTest`, `lintProductionDebug`,
  `compileBenchDebugKotlin`, `compileProductionDebugScreenshotTestKotlin`. Unflavored:
  `:core:common`, `:core:feed-mapping`, `:core:image`. Confirm with
  `git grep -l nubecita.android.flavors -- <module-directory>` before running a task name.
- No type from `io.github.kikin81.atproto.app.bsky.draft` appears outside `:core:drafts`.
- Limits, exact: a draft's text is at most `1000` graphemes; at most `10` images; `1..4`
  images go in `embedImages`, `5..10` in `embedGallery`; a stored image is at most
  `1_000_000` bytes (`BLUESKY_BLOB_LIMIT_BYTES`); a source image is read up to the cap
  `DefaultSharedMediaStore` uses; the orphan sweep's minimum age is `24` hours; every
  `getDrafts` call sends `limit = 100`.
- No background work of any kind: no WorkManager, no alarms, no periodic job (D7).
- No analytics events in this epic.
- User-facing copy is exactly as written in this plan. Every new string ships in `values`,
  `values-b+es+419` and `values-pt-rBR` in the same commit.
- No `!!`. No event bus. No `Async<T>` wrappers in state.
- Commits: Conventional Commits, `Refs: <bd-id>` footer, no attribution lines, never
  `--no-verify`. Check `git log -1` after each commit.
- Per-task gate before `gh stack submit`: the touched modules' unit tests and lint, plus
  `:app:compileBenchDebugKotlin`. Full gate (assemble, all lint, compose-expert review of
  `git diff origin/main...HEAD`) only on the top branch.
- Device pass for every task with UI or wiring changes: the plugged-in foldable with the
  bench build, installed by serial. Never install on the `Pixel_10_Pro` or
  `Pixel_10_Pro_Fold` emulators (real sessions) and never touch the wireless Pixel 11 Pro.
- Screenshot baselines come from CI's `update-baselines` label, never from a local run.
- Within the stack, Tasks 2 and 3 save drafts without their images (the image store arrives
  in Task 4). Nothing reaches `main` until the whole stack merges, so this never ships.

## Review Focus

Each line is pinned by a named test in the task that owns the code.

1. **A draft deleted in another app while it is open here, then saved again.** The post must
   end up in a new draft, not vanish. Task 1, `save creates a new draft when the updated id
   is gone`.
2. **The update succeeded but the confirming list call failed.** The save reports failure
   and the images just written stay on disk, because the server's draft may now reference
   them. Task 4, `images written for an update survive a failed confirmation`.
3. **A picked image that can't be read at save time** (expired grant, over the cap, not an
   image). The whole save fails, nothing new is left on disk, the composer stays open.
   Task 4, `an unreadable image fails the save and leaves no files`.
4. **A hostile `localRef.path` from the server** (`../x.jpg`, an absolute path, a name from
   another account's folder, a right-looking name with a different device id). It is a
   missing image; no file is opened. Task 4, `DraftImageFilesTest` resolve cases.
5. **Save draft tapped twice, or Save draft then Post.** One request; the second tap is
   ignored while the first is in flight. Task 2, `a second SaveDraft while saving is ignored`.

---

### Task 1: `:core:drafts` (bd `nubecita-4ok.1`)

**Files:**
- Create: `core/drafts/build.gradle.kts`, `core/drafts/consumer-rules.pro`, `core/drafts/src/main/AndroidManifest.xml`
- Create: `core/drafts/src/main/kotlin/net/kikin/nubecita/core/drafts/SavedDraft.kt`, `SavedDraftFixtures.kt`, `DraftRepository.kt`
- Create: `core/drafts/src/main/kotlin/net/kikin/nubecita/core/drafts/internal/DraftRemote.kt`, `DraftWireMapper.kt`, `DefaultDraftRepository.kt`, `DraftDeviceIdentity.kt`
- Create: `core/drafts/src/main/kotlin/net/kikin/nubecita/core/drafts/di/DraftsModule.kt`
- Create: `core/drafts/src/production/kotlin/net/kikin/nubecita/core/drafts/internal/XrpcDraftRemote.kt`, `.../di/DraftRemoteModule.kt`
- Create: `core/drafts/src/bench/kotlin/net/kikin/nubecita/core/drafts/internal/BenchFakeDraftRemote.kt`, `.../di/DraftRemoteModule.kt`
- Modify: `settings.gradle.kts` (add `include(":core:drafts")` after `:core:database`), `app/build.gradle.kts` (add `implementation(project(":core:drafts"))`), `CLAUDE.md` (module map entry; flavored counts become 18 of 35 `:core:*`, 26 hits, 25 flavored modules; the "exactly half" remark goes)
- Test: `core/drafts/src/test/kotlin/net/kikin/nubecita/core/drafts/internal/DraftWireMapperTest.kt`, `DefaultDraftRepositoryTest.kt`, `DraftDeviceIdentityTest.kt`; `core/drafts/src/testProduction/kotlin/.../internal/XrpcDraftRemoteTest.kt`

Module build file: copy `core/bookmarks/build.gradle.kts` (library + hilt + flavors), namespace
`net.kikin.nubecita.core.drafts`, `api(project(":data:models"))`, `api(project(":core:posting"))`,
`implementation` of `:core:auth`, `:core:common`, `:core:image`, `libs.atproto.models`,
`libs.atproto.runtime`, `libs.kotlinx.collections.immutable`, `libs.timber`; the same test
dependencies as bookmarks. No `:core:preferences`.

**Interfaces:**
- Consumes: `PostAudience`, `ReplyAudience`, `ComposerAttachment` (`:core:posting`);
  `XrpcClientProvider`, `SessionStateProvider.viewerDidOrNull` (`:core:auth`);
  `GraphemeCounter`, `runCatchingCancellable`, `@IoDispatcher` (`:core:common`).
- Produces (public, package `net.kikin.nubecita.core.drafts`):

```kotlin
@Immutable
data class DraftContent(
    val text: String,
    val langs: ImmutableList<String>?,          // null: none chosen
    val audience: PostAudience,
    val quote: StrongRef?,
    val linkUri: String?,                       // link card or GIF, verbatim
    val attachments: ImmutableList<ComposerAttachment> = persistentListOf(),
)

enum class DraftBlocker { Thread, ContentWarning, ListReplyRule, Unreadable }

@Immutable
sealed interface DraftMedia {
    data object None : DraftMedia
    data class OnThisDevice(val imageCount: Int, val missingCount: Int) : DraftMedia
    data class OnOtherDevice(val imageCount: Int, val videoCount: Int, val deviceName: String?) : DraftMedia
}

@Immutable
data class SavedDraft(
    val id: String,
    val updatedAt: Instant,                     // kotlin.time.Instant, as PostUi.createdAt
    val previewText: String,                    // first post's text; "" for Unreadable
    val postCount: Int,
    val hasQuote: Boolean,
    val linkUri: String?,
    val media: DraftMedia,
    val blocker: DraftBlocker?,                 // null: can be opened here
    val content: DraftContent?,                 // non-null exactly when blocker == null
)

@Immutable
data class DraftsPage(val drafts: ImmutableList<SavedDraft>, val cursor: String?)

sealed class DraftError(cause: Throwable? = null) : Exception(cause) {
    data object LimitReached : DraftError()
    data object TooLong : DraftError()
    data class Failed(override val cause: Throwable?) : DraftError(cause)
}

interface DraftRepository {
    suspend fun getDrafts(cursor: String? = null): Result<DraftsPage>
    /** Creates when [draftId] is null, otherwise updates. Returns the id the content now lives under. */
    suspend fun save(content: DraftContent, draftId: String? = null, dropOtherDeviceMedia: Boolean = false): Result<String>
    suspend fun delete(draftId: String): Result<Unit>
    companion object { const val MAX_GRAPHEMES = 1000; const val PAGE_SIZE = 100 }
}
```

  Every `Result.failure` from the repository carries a `DraftError`.
- Internal:

```kotlin
internal data class DraftRemotePage(val drafts: List<DraftView>, val cursor: String?)
internal interface DraftRemote {                 // throws; the repository catches
    suspend fun list(cursor: String?, limit: Int): DraftRemotePage
    suspend fun create(draft: Draft): String
    suspend fun update(id: String, draft: Draft)
    suspend fun delete(id: String)
}
internal data class DeviceIdentity(val id: String, val name: String)
internal interface DraftDeviceIdentity { suspend fun get(): DeviceIdentity }
internal fun deviceNameOf(manufacturer: String, model: String): String
internal fun DraftView.toSavedDraft(ourDeviceId: String, resolveImage: (name: String) -> Uri?): SavedDraft
internal fun DraftContent.toWireDraft(base: Draft?, device: DeviceIdentity, imageRefs: List<DraftEmbedImage>, dropOtherDeviceMedia: Boolean): Draft
```

- [ ] **Step 1: Scaffold the module.** Create the build file, manifest, empty
  `consumer-rules.pro`, the `settings.gradle.kts` include and the `:app` dependency.
  Run `./gradlew :core:drafts:compileProductionDebugKotlin`. Expected: BUILD SUCCESSFUL.

- [ ] **Step 2: Write `DraftWireMapperTest` (reading).** One test per row; build wire
  fixtures with the SDK constructors. Our device id in every test is `"dev-ours"`.

| Test | Wire draft | Asserts |
|---|---|---|
| `maps a plain one-post draft` | text "hi", `langs = [en]`, no gates | `blocker == null`, `content.text == "hi"`, `content.langs == ["en"]`, `content.audience == PostAudience.DEFAULT`, `media == None` |
| `absent threadgate is everyone, empty is nobody` | `threadgateAllow` null, then `[]` | `ReplyAudience.Everyone`, then `ReplyAudience.Nobody` |
| `mention follower following rules map to a combination` | the three rules | `Combination(followers = true, following = true, mentioned = true)` |
| `a disable rule turns quotes off` | `postgateEmbeddingRules = [PostgateDisableRule()]` | `audience.allowQuotes == false` |
| `quote and link are read` | one `embedRecords`, one `embedExternals` | `content.quote == ref`, `content.linkUri == uri`, `hasQuote`, `linkUri` set on the row |
| `two posts is a thread` | `posts.size == 2` | `blocker == Thread`, `postCount == 2`, `content == null`, `previewText` is post 0's text |
| `self labels block opening` | `labels = SelfLabels(...)` | `blocker == ContentWarning` |
| `a list reply rule blocks opening` | `ThreadgateListRule` in `threadgateAllow` | `blocker == ListReplyRule` |
| `unknown union members are unreadable` | `Unknown` in threadgate, postgate, gallery items | `blocker == Unreadable` each |
| `no posts is unreadable` | `posts = []` | `blocker == Unreadable`, `previewText == ""` |
| `two quotes or two links are unreadable` | `embedRecords.size == 2` | `blocker == Unreadable` |
| `our images that resolve are attachments` | `deviceId = "dev-ours"`, 2 `embedImages`, resolver returns a Uri for the first only | `content.attachments.size == 1` with its alt, `media == OnThisDevice(imageCount = 1, missingCount = 1)` |
| `a gallery is read like images` | `embedGallery` with 6 items | `OnThisDevice(6, 0)` when all resolve |
| `media with another device id is not resolved` | `deviceId = "dev-other"`, `deviceName = "Google Pixel 8"`, 2 images, 1 video; resolver that fails the test if called | `media == OnOtherDevice(2, 1, "Google Pixel 8")`, `content.attachments.isEmpty()` |
| `media with no device id counts as another device` | `deviceId = null`, 1 image | `OnOtherDevice(1, 0, null)` |
| `another device id without media is none` | `deviceId = "dev-other"`, no media | `media == None` |

- [ ] **Step 3: Run it.** `./gradlew :core:drafts:testProductionDebugUnitTest --tests '*DraftWireMapperTest'`. Expected: FAIL, unresolved `toSavedDraft`.

- [ ] **Step 4: Implement `SavedDraft.kt` and `DraftView.toSavedDraft`.** Check blockers in
  this order: post count, labels, unknown or over-count shapes, list rule. Wrap the whole
  mapping in `runCatching`; any exception yields an `Unreadable` row with the draft's id and
  `updatedAt`. `localRef.path` is passed to `resolveImage` untouched; validation is the
  resolver's job (Task 4). Run Step 3's command. Expected: PASS.

- [ ] **Step 5: Add the writing tests to `DraftWireMapperTest`.**

| Test | Asserts on the result of `toWireDraft` |
|---|---|
| `create stamps our device` | `base = null` → `deviceId == device.id`, `deviceName == device.name`, one post |
| `everyone omits the threadgate, nobody sends an empty list` | `threadgateAllow == null`; then `== emptyList()` |
| `quotes off sends a disable rule, quotes on omits the postgate` | as named |
| `one to four refs go in embedImages` | 4 refs → `embedImages.size == 4`, `embedGallery == null` |
| `five to ten refs go in embedGallery` | 5 refs → `embedGallery.items.size == 5`, `embedImages == null` |
| `fields we do not own survive an update` | base post has `embedVideos` with captions and `deviceId = "dev-other"`; content has no attachments, `dropOtherDeviceMedia = false` → `embedVideos`, `embedImages`, `embedGallery`, `deviceId`, `deviceName` equal the base's |
| `dropping other-device media clears it` | same base, `dropOtherDeviceMedia = true` → all three media fields null; `deviceId` unchanged (no refs of ours) |
| `our refs replace our old refs and stamp our device` | base `deviceId = "dev-ours"` with 2 images; 1 new ref → exactly that ref, `deviceId == "dev-ours"` |
| `text langs audience quote link are replaced` | base differs in all five → result has the content's values |
| `a removed quote and link are cleared` | content `quote = null`, `linkUri = null` → `embedRecords == null`, `embedExternals == null` |

- [ ] **Step 6: Implement `toWireDraft`.** The media rule, in full: if the base has media and
  its `deviceId` is not ours and `dropOtherDeviceMedia` is false, copy the base's
  `embedImages`, `embedGallery`, `embedVideos`, `deviceId` and `deviceName`. Otherwise set
  `embedVideos = null`, put `imageRefs` in the field their count selects, and set `deviceId`
  / `deviceName` to ours when `imageRefs` is non-empty or `base == null`, else keep the
  base's. `labels` always comes from the base. Reply rules mirror
  `DefaultPostingRepository.threadgateAllowRules`. Run the test class. Expected: PASS.

- [ ] **Step 7: Write `DraftDeviceIdentityTest`.**

```kotlin
@Test fun `the id is a uuid and is stable across instances`(@TempDir dir: File) = runTest {
    val first = DefaultDraftDeviceIdentity(dir, "Google", "Pixel 9", dispatcher).get()
    val second = DefaultDraftDeviceIdentity(dir, "Google", "Pixel 9", dispatcher).get()
    assertEquals(first.id, second.id); UUID.fromString(first.id)
}
@Test fun `a corrupt id file is replaced`(@TempDir dir: File) = runTest {
    File(dir, "draft_device_id").writeText("not-a-uuid")
    UUID.fromString(DefaultDraftDeviceIdentity(dir, "Google", "Pixel 9", dispatcher).get().id)
}
@Test fun `device name is manufacturer and model`() {
    assertEquals("Google Pixel 9 Pro Fold", deviceNameOf("Google", "Pixel 9 Pro Fold"))
    assertEquals("Samsung SM-S918B", deviceNameOf("samsung", "SM-S918B"))
    assertEquals("OnePlus 8 Pro", deviceNameOf("OnePlus", "OnePlus 8 Pro"))
    assertEquals(100, deviceNameOf("x".repeat(80), "y".repeat(80)).length)
}
```

- [ ] **Step 8: Implement `DraftDeviceIdentity.kt`.** `DefaultDraftDeviceIdentity(dir: File,
  manufacturer: String, model: String, dispatcher)` reads `dir/draft_device_id`, validates it
  as a UUID, otherwise writes a new `UUID.randomUUID()` through a temp file and rename; a
  `Mutex` and an in-memory copy make concurrent callers agree. `DraftsModule` provides it as
  a `@Singleton` with `context.noBackupFilesDir`, `Build.MANUFACTURER`, `Build.MODEL`. Never
  read `Settings.Global.DEVICE_NAME`. Run the test. Expected: PASS.

- [ ] **Step 9: Write `DefaultDraftRepositoryTest`** against a hand-written `FakeDraftRemote`
  (a mutable list of `DraftView`, a call log, and a `failNext: Throwable?`).

| Test | Asserts |
|---|---|
| `getDrafts maps a page and asks for 100` | call log `list(null, 100)`; `cursor` passed through |
| `a first save creates and returns the new id` | one `create`, no `list`; the created draft carries our device id |
| `save over 1000 graphemes fails with TooLong and calls nothing` | `DraftError.TooLong`; empty call log |
| `DraftLimitReached becomes LimitReached` | `failNext = XrpcError("DraftLimitReached", "", 400)` → `DraftError.LimitReached` |
| `any other failure becomes Failed` | `IOException` → `DraftError.Failed` |
| `an update starts from the listed copy` | list a draft with captions on a video from `dev-other`, then `save(content, id)` → the `update` call's draft still has them |
| `an update confirms and returns the same id` | call log `update(id)` then `list(null, 100)`; result is `id` |
| `save creates a new draft when the updated id is gone` | remote drops the id before the confirming list → call log ends with `create`; result is the new id, not the old |
| `confirmation pages until it finds the id` | id on the second page → two `list` calls, no `create` |
| `an id that was never listed is looked up first` | fresh repository, `save(content, id)` → `list` runs before `update` |
| `an id that was never listed and is not found is created` | → `create`, no `update` |
| `delete calls the remote and forgets the draft` | a later `save(content, id)` lists before updating |
| `cancellation is rethrown` | `failNext = CancellationException()` → the call throws, no `Result` |

- [ ] **Step 10: Implement `DefaultDraftRepository`.** It keeps the last wire `Draft` seen for
  each id (from `list`, `create`, `update`) in a `ConcurrentHashMap`. `save` with an id:
  check the length; take the base from the map or by paging `list` to the end; if absent,
  create; otherwise `update`, then page `list` from the start until the id appears or the
  cursor is null; if it never appears, `create`. In this task `imageRefs` is always empty
  and `resolveImage` is `{ null }`; Task 4 replaces both. All work runs on the IO dispatcher
  inside `runCatchingCancellable`. Run the test class. Expected: PASS.

- [ ] **Step 11: `XrpcDraftRemote` and its test.** Production source set. Builds a
  `DraftService(xrpcClientProvider.authenticated())` per call, as `DefaultBookmarkRepository`
  does. `XrpcDraftRemoteTest` uses `MockEngine`: `list` requests
  `app.bsky.draft.getDrafts` with `limit=100` and the cursor; `create` posts to
  `app.bsky.draft.createDraft` and returns the response id; `update` posts a `draftWithId`
  to `app.bsky.draft.updateDraft`; `delete` posts the id to `app.bsky.draft.deleteDraft`; a
  400 body `{"error":"DraftLimitReached"}` throws `XrpcError` with that `errorName`.

- [ ] **Step 12: `BenchFakeDraftRemote`.** Bench source set, `@Singleton`, in memory. Seeded
  with four drafts, newest first: text "Thinking about the fold transition animation, and
  whether the hinge…" with a link to `https://developer.android.com/develop/ui/compose/layouts/adaptive`;
  text "Great write-up on scene strategies" with a quote of any bench fixture post; a
  four-post thread starting "Notes from the conference, part 1"; text "Trip photos" with two
  `embedImages`, `deviceId = "bench-other-device"`, `deviceName = "Google Pixel 8"`. `update`
  on a missing id does nothing, as the server does. Both `DraftRemoteModule`s share one FQN,
  as `BookmarksWriteModule` does.

- [ ] **Step 13: Gate.**
  Run: `./gradlew :core:drafts:testProductionDebugUnitTest :core:drafts:lintProductionDebug :app:compileBenchDebugKotlin :app:compileProductionDebugKotlin spotlessCheck checkSortDependencies`
  Expected: BUILD SUCCESSFUL.

- [ ] **Step 14: Real-account round trip.** Needs the owner's explicit go-ahead for a
  signed-in build; without it, leave this step unchecked and say so in the PR. With it:
  create a draft, list it, update it, delete it, and record in the PR the order `getDrafts`
  returns drafts in, the error body at the draft limit if reachable, and whether an update
  to a deleted id really answers 200. Delete any test draft afterwards.

- [ ] **Step 15: Commit** (`feat(drafts): add the drafts repository over app.bsky.draft`).

---

### Task 2: Composer saves, loads, updates and posts a draft (bd `nubecita-4ok.2`)

**Files:**
- Modify: `core/posting/src/main/kotlin/net/kikin/nubecita/core/posting/OutgoingPost.kt` (`PostDraft.draftId`)
- Modify: `core/posts/build.gradle.kts` (+`:core:drafts`), `core/posts/src/main/kotlin/net/kikin/nubecita/core/posts/internal/DefaultOutgoingPostStore.kt`
- Modify: `core/feed-mapping/src/main/kotlin/net/kikin/nubecita/core/feedmapping/GifEmbed.kt` (`isGifExternalUri`, `gifAspectRatioOrNull` become public)
- Modify: `feature/composer/impl/build.gradle.kts` (+`:core:drafts`, `:core:feed-mapping`)
- Modify: `feature/composer/impl/src/main/kotlin/net/kikin/nubecita/feature/composer/impl/state/ComposerState.kt`, `ComposerEvent.kt`, `ComposerEffect.kt`, `ComposerSubmitStatus.kt`
- Create: `.../impl/state/RestoredLink.kt`, `.../impl/internal/ComposerDraftContent.kt`
- Modify: `.../impl/ComposerViewModel.kt`, `.../impl/ComposerScreen.kt`, `.../impl/internal/ComposerCloseAction.kt`, `ComposerDialogAction.kt`, `ComposerDiscardDialog.kt`, `ComposerGifCard.kt`, `ComposerLinkCard.kt`
- Modify: `feature/composer/impl/src/main/res/values/strings.xml`, `values-b+es+419/strings.xml`, `values-pt-rBR/strings.xml`
- Test: `core/posts/src/test/.../internal/DefaultOutgoingPostStoreTest.kt`; `feature/composer/impl/src/test/.../ComposerViewModelDraftTest.kt` (new), `.../internal/ComposerDraftContentTest.kt` (new), `.../internal/ComposerCloseAttemptTest.kt`; `feature/composer/impl/src/screenshotTest/.../ComposerDiscardDialogScreenshotTest.kt`

**Interfaces:**
- Consumes: Task 1's `DraftRepository`, `DraftContent`, `SavedDraft`, `DraftMedia`, `DraftError`.
- Produces:

```kotlin
// :core:posting
data class PostDraft(/* existing fields */, val draftId: String? = null)

// composer state
internal data class RestoredLink(val uri: String, val isGif: Boolean)
// ComposerSubmitStatus gains: data object SavingDraft
// ComposerState gains:
val draftId: String? = null,
val loadedDraft: DraftContent? = null,        // as loaded or last saved
val restoredLink: RestoredLink? = null,
val draftMedia: DraftMedia = DraftMedia.None,
// ComposerEvent gains:
data object SaveDraft : ComposerEvent
data class DraftPicked(val draft: SavedDraft) : ComposerEvent
// ComposerEffect gains:
data object DraftSaved : ComposerEffect
data class ShowDraftError(val error: DraftError) : ComposerEffect

// internal/ComposerDraftContent.kt
internal fun ComposerState.toDraftContent(text: String): DraftContent
internal fun ComposerState.isUnchangedDraft(text: String): Boolean   // loadedDraft != null && toDraftContent(text) == loadedDraft
internal fun composerCloseAttempt(hasContent: Boolean, isBusy: Boolean, isUnchangedDraft: Boolean): ComposerCloseAction
// ComposerDialogAction gains: val emphasized: Boolean = false
// ComposerDiscardDialog gains: @StringRes title: Int = R.string.composer_discard_title, @StringRes message: Int? = null
```

Strings (English; translate both locales in the same commit):

| Name | Text |
|---|---|
| `composer_save_draft_title` | Save this post as a draft? |
| `composer_save_draft_video_note` | The video won\'t be saved with the draft. |
| `composer_save_draft_action` | Save draft |
| `composer_saving_draft` | Saving draft |
| `composer_draft_error_generic` | Couldn\'t save the draft. |
| `composer_draft_error_limit` | You\'ve reached Bluesky\'s limit for saved drafts. Delete one to save this. |
| `composer_draft_error_too_long` | This post is too long to save as a draft. |

- [ ] **Step 1: Outgoing post deletes its draft.** Add to `DefaultOutgoingPostStoreTest`:
  `a sent post deletes its draft` (submit a `PostDraft(draftId = "d1")`, let it succeed →
  `draftRepository.delete("d1")` called once, after `createPost` returned);
  `a failed post keeps its draft` (no `delete`); `discarding a failed post keeps its draft`;
  `a failed draft delete leaves the post sent` (`delete` returns failure → status is still
  `Sent`). Run `./gradlew :core:posts:testProductionDebugUnitTest --tests '*DefaultOutgoingPostStoreTest'`. Expected: FAIL.
  Then add `draftId` to `PostDraft`, inject `DraftRepository` into `DefaultOutgoingPostStore`
  and call `delete` in the `onSuccess` branch inside `scope.launch`, logging a failure with
  Timber. Run again. Expected: PASS. Run `git grep -n 'core:posts")' -- '*.gradle.kts'` and
  add `:core:drafts` beside every `androidTestImplementation` or `benchImplementation` hit,
  so those Hilt graphs can still build `DefaultOutgoingPostStore`.

- [ ] **Step 2: Write `ComposerDraftContentTest`.**

| Test | Asserts |
|---|---|
| `text languages and audience are copied` | fields equal the state's |
| `a loaded quote contributes its ref` | `QuoteLoadStatus.Loaded(post)` → `quote == post.ref` |
| `a quote still loading is left out of a new draft` | `Loading`, `loadedDraft == null` → `quote == null` |
| `a restored quote still loading keeps the draft's ref` | `loadedDraft.quote.uri == quotePostUri`, status `Loading` → `quote == loadedDraft.quote` |
| `link precedence` | `pickedGif` → `toExternalEmbedUri()`; else `restoredLink.uri`; else `Loaded.preview.uri`; else `Loading.url`; else null |
| `attachments are copied in order` | as named |
| `a freshly loaded draft is unchanged` | state built from a `DraftContent` → `isUnchangedDraft(text)` |
| `any edit makes it changed` | change text, langs, audience, remove the quote, remove the link, add an attachment → false each |
| `a composer that did not come from a draft is never unchanged` | `loadedDraft == null` → false |

  Run `./gradlew :feature:composer:impl:testProductionDebugUnitTest --tests '*ComposerDraftContentTest'`. Expected: FAIL. Implement `ComposerDraftContent.kt`. Expected: PASS.

- [ ] **Step 3: Extend `ComposerCloseAttemptTest`** to the new truth table: busy → `Swallow`
  whatever the rest; not busy and unchanged draft → `NavigateBack`; not busy, changed, has
  content → `ShowDiscardDialog`; otherwise `NavigateBack`. Update `composerCloseAttempt`
  (`isBusy` is `Submitting` or `SavingDraft`). Expected: PASS.

- [ ] **Step 4: Write `ComposerViewModelDraftTest`** (MockK `DraftRepository`; build the
  ViewModel the way `ComposerViewModelTest` does; drive text with
  `Snapshot.sendApplyNotifications()` and `runCurrent()`).

| Test | Asserts |
|---|---|
| `SaveDraft creates and emits DraftSaved` | `save(content, null, false)` called with the composer's content; status `SavingDraft` while suspended; effect `DraftSaved` |
| `SaveDraft from a loaded draft updates it` | after `DraftPicked`, `save(any(), "d1", false)` |
| `a second SaveDraft while saving is ignored` | two events, one `save` call |
| `Submit while saving is ignored` | no `outgoingPostStore.submit` |
| `SaveDraft is ignored in reply mode` | route with `replyToUri` → no `save` |
| `SaveDraft with nothing to save is ignored` | blank composer → no `save` |
| `text over 1000 graphemes shows TooLong without calling the repository` | effect `ShowDraftError(TooLong)`; no `save` |
| `a failed save keeps everything and reports the error` | `LimitReached` → effect `ShowDraftError(LimitReached)`, status back to `Idle`, text and state untouched |
| `DraftPicked loads the content` | text, langs, audience, attachments, `draftId`, `loadedDraft`, `draftMedia` set; quote fetch started for the draft's quote URI |
| `DraftPicked for a draft that can't be opened is ignored` | `blocker = Thread` → state unchanged |
| `DraftPicked clears what the composer held` | previous attachments, GIF, video and link card gone; the video upload job cancelled; owned copies deleted |
| `a restored link survives a failed preview` | metadata fetch returns null → `restoredLink` still set; `toDraftContent` still carries the URI |
| `a restored link survives a rewritten preview` | fetch returns a preview with another `uri` → saved `linkUri` is the original |
| `a restored gif is not fetched` | `linkUri = "https://static.klipy.com/x.gif?ww=4&hh=3"` → `restoredLink.isGif`, `externalLinkMetadataRepository.fetch` never called |
| `the text scanner does not replace a restored link` | text contains another URL → no fetch for it |
| `removing the card clears the restored link` | `RemoveExternalLink` (or `RemoveGif`) → `restoredLink == null`; saved `linkUri == null` |
| `Submit from a draft passes its id` | `PostDraft.draftId == "d1"` |
| `a restored link posts as saved` | no preview → `PostDraft.external == LinkPreview(uri, title = uri, description = "", imageUrl = null)`; a GIF → `LinkPreview(uri, GIF_EMBED_TITLE, "", imageUrl = uri)`; with a preview → the preview |
| `Post is off while the draft has media on another device` | `draftMedia = OnOtherDevice(2, 0, "Google Pixel 8")` → `Submit` does nothing |

  Run the class. Expected: FAIL.

- [ ] **Step 5: Implement in `ComposerViewModel`.** Inject `DraftRepository` as the last
  constructor parameter. `handleSaveDraft` runs in `viewModelScope`. `handleDraftPicked`
  replaces the text with `textFieldState.edit { replace(0, length, text) }` after resetting
  the rest, and does not add the draft's attachments to `ownedCopyUris`. `restoredLink` is
  cleared by the same paths that clear `externalLink` or `pickedGif` (card removed, images
  added, video picked, GIF picked), and `externalLinkScanner.alreadyHandled` also returns
  true while it is set. After a successful save, set `draftId` to the returned id and
  `loadedDraft` to what was saved, then send `DraftSaved`. Run the class. Expected: PASS.

- [ ] **Step 6: Screen.** In `ComposerScreen`: build the close dialog from
  `state.replyToUri`. New post or quote: title `composer_save_draft_title`, message
  `composer_save_draft_video_note` when `state.video != null`, actions Cancel, Discard
  (destructive), Save draft (`emphasized`, sends `SaveDraft`). Reply: unchanged. Collect
  `DraftSaved` → navigate back; `ShowDraftError` → snackbar with the mapped string. While
  `SavingDraft`: a `LinearProgressIndicator` under the top bar with content description
  `composer_saving_draft`; close, Post and the toolbar's attach actions disabled.
  `ComposerGifCard` gains an overload taking `gifUrl`, `aspectRatio`, `alt`; a restored GIF
  renders through it with `gifAspectRatioOrNull(uri) ?: 1f`. `ComposerLinkCard` renders a
  restored link with no preview as a card whose title is the URL.

- [ ] **Step 7: Screenshot fixtures.** In `ComposerDiscardDialogScreenshotTest` add
  `three actions` and `three actions with the video note`, each on compact and medium
  widths, light and dark. Run `./gradlew :feature:composer:impl:compileProductionDebugScreenshotTestKotlin`. Expected: BUILD SUCCESSFUL. Baselines come from the `update-baselines` label.

- [ ] **Step 8: Gate.**
  Run: `./gradlew :feature:composer:impl:testProductionDebugUnitTest :core:posts:testProductionDebugUnitTest :feature:composer:impl:lintProductionDebug :core:posts:lintProductionDebug :core:posting:lintProductionDebug :core:feed-mapping:lintDebug :app:compileBenchDebugKotlin`
  then the CI step that compiles the androidTest Hilt graphs (`hiltJavaCompile…AndroidTest`,
  named in `.github/workflows`). Expected: BUILD SUCCESSFUL.

- [ ] **Step 9: Device pass** (bench, foldable, both postures). Type a post, close, Save
  draft → the composer closes. Reply to a post, close → only Cancel and Discard. Attach a
  video, close → the note shows. Rotate with the dialog open → it stays. The list isn't
  built yet, so loading is covered by the unit tests until Task 3.

- [ ] **Step 10: Commit** (`feat(composer): save a post as a draft from the close dialog`).

---

### Task 3: Drafts list and top-bar button (bd `nubecita-4ok.3`)

**Files:**
- Create: `feature/composer/impl/src/main/kotlin/net/kikin/nubecita/feature/composer/impl/DraftsViewModel.kt`
- Create: `.../impl/state/DraftsState.kt` (state, event, effect, `DraftsLoadStatus`)
- Create: `.../impl/internal/DraftsPicker.kt` (sheet or in-card page host), `DraftsPickerContent.kt` (stateless), `DraftRowLabels.kt` (pure row text)
- Modify: `.../impl/ComposerScreen.kt` (top-bar button, picker host, replace dialog), `.../impl/state/ComposerEvent.kt` (`DraftDeleted`, `SaveDraftThenOpen`), `.../impl/ComposerViewModel.kt`
- Modify: the three `strings.xml`
- Test: `feature/composer/impl/src/test/.../DraftsViewModelTest.kt`, `.../internal/DraftRowLabelsTest.kt`, additions to `ComposerViewModelDraftTest.kt`; `src/screenshotTest/.../DraftsPickerContentScreenshotTest.kt`, changes to `ComposerScreenScreenshotTest.kt`

**Interfaces:**
- Consumes: `DraftRepository.getDrafts` / `delete`; `ComposerEvent.DraftPicked`, `SaveDraft`.
- Produces:

```kotlin
internal sealed interface DraftsLoadStatus {
    data object InitialLoading : DraftsLoadStatus
    data object Idle : DraftsLoadStatus
    data object Appending : DraftsLoadStatus
    data object InitialError : DraftsLoadStatus
}
internal data class DraftsState(
    val status: DraftsLoadStatus = DraftsLoadStatus.InitialLoading,
    val drafts: ImmutableList<SavedDraft> = persistentListOf(),
    val cursor: String? = null,
    val deletingIds: ImmutableSet<String> = persistentSetOf(),
    val pendingDelete: SavedDraft? = null,
) : UiState
internal sealed interface DraftsEvent : UiEvent {
    data object Opened; data object Retry; data object LoadMore
    data class DeleteRequested(val draft: SavedDraft); data object DeleteConfirmed; data object DeleteDismissed
}
internal sealed interface DraftsEffect : UiEffect {
    data object ShowDeleteError; data class Deleted(val draftId: String)
}
// ComposerEvent gains:
data class DraftDeleted(val draftId: String) : ComposerEvent
data class SaveDraftThenOpen(val draft: SavedDraft) : ComposerEvent

@Composable internal fun DraftsPicker(onPick: (SavedDraft) -> Unit, onDeleted: (String) -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier, viewModel: DraftsViewModel = hiltViewModel())
internal data class DraftRowLabel(val kind: Kind, val count: Int = 0, val device: String? = null) // Images, ImagesElsewhere, Quote, Link, Gif, Thread, ContentWarning, ListReplyRule, Unreadable
internal fun SavedDraft.rowLabels(): ImmutableList<DraftRowLabel>
```

Strings:

| Name | Text |
|---|---|
| `composer_drafts_action` | Drafts |
| `composer_drafts_empty` | No drafts yet. Close a post you\'ve started to save it here. |
| `composer_drafts_error` | Couldn\'t load your drafts. |
| `composer_drafts_retry` | Try again |
| `composer_drafts_no_text` | No text |
| `composer_drafts_delete_action` | Delete draft |
| `composer_drafts_delete_title` | Delete this draft? |
| `composer_drafts_delete_message` | This can\'t be undone. |
| `composer_drafts_delete_confirm` | Delete |
| `composer_drafts_delete_error` | Couldn\'t delete the draft. |
| `composer_drafts_replace_title` | Replace the post you\'ve started? |
| `composer_drafts_replace_discard` | Discard and open |
| `composer_drafts_replace_save` | Save and open |
| `composer_drafts_meta_images` (plurals) | %d image / %d images |
| `composer_drafts_meta_images_elsewhere` (plurals) | %1$d image on %2$s / %1$d images on %2$s |
| `composer_drafts_meta_other_device` | another device |
| `composer_drafts_meta_quote` | Quote |
| `composer_drafts_meta_link` | Link |
| `composer_drafts_meta_gif` | GIF |
| `composer_drafts_meta_thread` (plurals) | Thread · %d post / Thread · %d posts |
| `composer_drafts_blocked_content_warning` | Has a content warning |
| `composer_drafts_blocked_list_rule` | Replies limited to a list |
| `composer_drafts_blocked_unreadable` | Can\'t be opened here |
| `composer_drafts_blocked_hint` | Open it in the app that saved it. |

- [ ] **Step 1: Write `DraftRowLabelsTest`.** Text-only → empty list. 3 images here →
  `[Images(3)]` (the count is `imageCount`, missing ones are not counted). 2 images on
  "Google Pixel 8" → `[ImagesElsewhere(2, "Google Pixel 8")]`; no device name →
  `device == null`. Quote → `[Quote]`. A link that `isGifExternalUri` → `[Gif]`, otherwise
  `[Link]`. Thread of 4 → `[Thread(4)]` only. Content warning, list rule, unreadable → that
  one label only. Run; expected FAIL; implement `DraftRowLabels.kt`; expected PASS.

- [ ] **Step 2: Write `DraftsViewModelTest`.**

| Test | Asserts |
|---|---|
| `Opened loads the first page` | `InitialLoading` → `Idle`; drafts sorted by `updatedAt` descending |
| `Opened again reloads from the start` | second `Opened` → `getDrafts(null)` again; the list is replaced, not appended |
| `a failed first load is InitialError and Retry reloads` | as named |
| `LoadMore appends the next page` | `Appending` → `Idle`; `getDrafts(cursor)` |
| `LoadMore without a cursor or while loading does nothing` | no call |
| `a failed append returns to Idle and keeps the list` | list unchanged, cursor unchanged |
| `delete asks first` | `DeleteRequested` sets `pendingDelete`; no repository call |
| `DeleteDismissed clears the request` | as named |
| `DeleteConfirmed removes the row and reports it` | row in `deletingIds` during the call; then gone; effect `Deleted(id)` |
| `a failed delete keeps the row and reports an error` | effect `ShowDeleteError` |

  Run `./gradlew :feature:composer:impl:testProductionDebugUnitTest --tests '*DraftsViewModelTest'`. Expected: FAIL. Implement `DraftsViewModel` (`@HiltViewModel`, `MviViewModel<DraftsState, DraftsEvent, DraftsEffect>`). Expected: PASS.

- [ ] **Step 3: Composer side.** Add to `ComposerViewModelDraftTest`:
  `DraftDeleted for the loaded draft forgets it` (`draftId` and `loadedDraft` become null,
  the content stays); `DraftDeleted for another draft does nothing`;
  `SaveDraftThenOpen saves then loads the picked draft` (one `save`, then the state is the
  picked draft's, no `DraftSaved` effect); `SaveDraftThenOpen keeps the composer as it was
  when the save fails` (effect `ShowDraftError`, the picked draft not loaded). Implement.

- [ ] **Step 4: UI.** `DraftsPickerContent` is stateless: title, then a `LazyColumn` keyed by
  draft id, each row with up to two lines of `previewText` (or `composer_drafts_no_text`),
  one meta line (`rememberRelativeTimeText(updatedAt)` and the labels joined with " · "),
  the blocked hint as a further line when `blocker != null`, and a bin `IconButton`. A
  blocked row is not clickable; its bin still works. Loading, empty and error-with-retry
  states. `LoadMore` is triggered by watching the list's laid-out items
  (`snapshotFlow` over `LazyListState.layoutInfo`), not by a `LaunchedEffect`
  inside the last item, which a lazy list composes before it is scrolled to. `DraftsPicker` hosts it as a
  `ModalBottomSheet` below `WIDTH_DP_MEDIUM_LOWER_BOUND` and, above it, as `DraftsPage`, which
  `ComposerScreen` shows in place of `ComposerScreenContent` so no card is stacked on the
  composer's card. It sends `Opened` once per appearance. The delete confirmation is asked in
  the row (`composer_drafts_delete_title`, `composer_drafts_delete_message`), not in a dialog.
  In `ComposerScreen`: an `IconButton` before `ComposerCharacterCounter` with content
  description `composer_drafts_action`, shown only when `state.replyToUri == null`, disabled
  while busy. On pick: close the sheet; if the composer has content and is not an unchanged
  draft, show the replace dialog (Cancel / Discard and open → `DraftPicked` / Save and open
  → `SaveDraftThenOpen`); otherwise send `DraftPicked`. Remove the "reserved for drafts
  entry point" comment.

- [ ] **Step 5: Screenshot fixtures.** `DraftsPickerContentScreenshotTest`: loading, empty,
  error, and a populated list holding one row of every kind (text and link, quote, thread,
  images on another device, content warning) on compact and medium, light and dark, with a
  fixed clock at noon UTC. `ComposerScreenScreenshotTest`: every non-reply fixture gains the
  button, so those baselines change; reply fixtures must not.

- [ ] **Step 6: Gate.** `./gradlew :feature:composer:impl:testProductionDebugUnitTest :feature:composer:impl:lintProductionDebug :feature:composer:impl:compileProductionDebugScreenshotTestKotlin :app:compileBenchDebugKotlin`. Expected: BUILD SUCCESSFUL.

- [ ] **Step 7: Device pass** (bench, foldable folded and unfolded). The button is absent in
  a reply. The list shows the four seeded drafts; the thread row can't be opened and says
  why. Open the quote draft → text and quote load. Type into a fresh composer, pick a draft
  → the replace dialog; try all three actions. Edit an opened draft, close, Save draft,
  reopen the list → the row shows the new text and one row, not two. Open a draft, change
  nothing, close → no dialog. Delete a draft → confirmation, then the row goes. Post an
  opened draft → it leaves the list after the post is sent. Fold and unfold with the sheet
  open.

- [ ] **Step 8: Commit** (`feat(composer): list and reopen saved drafts`).

---

### Task 4: Draft image store (bd `nubecita-4ok.4`)

**Files:**
- Modify: `core/posting/src/main/kotlin/net/kikin/nubecita/core/posting/MediaCopy.kt` (object and members become public; add `const val MAX_IMAGE_BYTES`, moved from `DefaultSharedMediaStore`'s companion, which now reads it)
- Create: `core/drafts/src/main/kotlin/net/kikin/nubecita/core/drafts/internal/DraftImageFiles.kt` (java.io only), `DraftImageStore.kt` (interface and Android wrapper), `DraftMediaSessionClearable.kt`
- Modify: `.../core/drafts/internal/DefaultDraftRepository.kt`, `.../di/DraftsModule.kt`
- Test: `core/drafts/src/test/.../internal/DraftImageFilesTest.kt`, additions to `DefaultDraftRepositoryTest.kt`, `DraftMediaSessionClearableTest.kt`

**Interfaces:**
- Consumes: `ImageEncoder.encodeForUpload`, `MediaCopy.copyBounded` / `sniff` / `ImageType`, `SessionClearable`, `SessionStateProvider.viewerDidOrNull`.
- Produces (all internal to `:core:drafts`):

```kotlin
internal const val DRAFT_MEDIA_DIR = "draft_media"
internal const val ORPHAN_MIN_AGE_MILLIS = 24L * 60 * 60 * 1000
internal val DRAFT_IMAGE_NAME = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png|gif|webp)$")
internal fun accountFolderName(did: String): String          // first 32 hex chars of SHA-256(did)
internal fun orphanNames(files: List<Pair<String, Long>>, referenced: Set<String>, now: Long): List<String>

internal class DraftImageFiles(root: File, encoder: ImageEncoder, clock: () -> Long) {
    suspend fun write(did: String, declaredMime: String, open: () -> InputStream?): String?   // file name, or null
    fun resolve(did: String, name: String): File?
    fun nameOf(did: String, file: File): String?            // name when the file is one of ours for this account
    fun delete(did: String, names: Collection<String>)
    fun sweep(did: String, referenced: Set<String>)
    fun clearAccount(did: String)
}
internal interface DraftImageStore {
    suspend fun write(did: String, attachment: ComposerAttachment): String?
    fun resolve(did: String, name: String): Uri?
    fun nameOf(did: String, uri: Uri): String?
    suspend fun delete(did: String, names: Collection<String>)
    suspend fun sweep(did: String, referenced: Set<String>)
    suspend fun clearAccount(did: String)
}
```

- [ ] **Step 1: Write `DraftImageFilesTest`** (`@TempDir`, a pass-through fake `ImageEncoder`,
  a settable clock).

| Test | Asserts |
|---|---|
| `write stores an encoded image under the account folder` | name matches `DRAFT_IMAGE_NAME`; file is `root/draft_media/<accountFolderName(did)>/<name>`; no `tmp_` file remains |
| `the extension follows the encoded type` | encoder returns `image/webp` → `.webp` |
| `write returns null for a source over the cap` | no file left |
| `write returns null when the bytes are not an image` | no file left |
| `write returns null when the source can't be opened` | `open` returns null, and `open` throws |
| `resolve returns a file that exists` | as named |
| `resolve rejects names that are not ours` | `"../x.jpg"`, `"/etc/hosts"`, `"a/b.jpg"`, `"x.jpg"`, `""`, a valid name with a trailing newline → null, and no path outside the folder is touched |
| `resolve does not see another account's file` | written for `did:a`, resolved for `did:b` → null |
| `resolve returns null for a missing file` | valid name, no file |
| `nameOf recognises only this account's files` | a file elsewhere, or in another account's folder → null |
| `orphanNames keeps referenced files` | referenced and old → not listed |
| `orphanNames keeps young files` | unreferenced, 23 h 59 min old → not listed |
| `orphanNames lists old unreferenced files` | unreferenced, 24 h 1 min old → listed |
| `orphanNames ignores names that are not ours` | `tmp_x` and `notes.txt` → never listed |
| `clearAccount removes only that account's folder` | the other account's file still exists |

  Run `./gradlew :core:drafts:testProductionDebugUnitTest --tests '*DraftImageFilesTest'`. Expected: FAIL. Implement `DraftImageFiles` (copy bounded into a temp file, sniff, encode, write `<uuid>.<ext>` through a rename; `resolve` checks the regex first, then `File(folder, name)` with `parentFile.canonicalPath == folder.canonicalPath`). Expected: PASS.

- [ ] **Step 2: Android wrapper.** `DefaultDraftImageStore` runs `DraftImageFiles` on the IO
  dispatcher with `root = context.noBackupFilesDir` and
  `open = { context.contentResolver.openInputStream(uri) }`. It refuses a `content://` URI
  whose authority is the app's own package or starts with it, as `DefaultSharedMediaStore`
  does. `resolve` returns `Uri.fromFile`. Bound in `DraftsModule` (both flavors).

- [ ] **Step 3: Repository integration tests.** Add to `DefaultDraftRepositoryTest` with a
  fake `DraftImageStore` that records calls:

| Test | Asserts |
|---|---|
| `a create writes images before the server call` | `write` for each attachment, then `create`; the refs' `path` values are the returned names and each `alt` is carried |
| `an unreadable image fails the save and leaves no files` | second `write` returns null → `DraftError.Failed`; no `create`; `delete` called with the first name |
| `a failed create deletes the files it wrote` | `create` throws → `delete` with all new names |
| `an attachment already in the store is referenced, not copied` | `nameOf` returns a name → no `write` for it |
| `a failed update deletes only the files this save wrote` | `update` throws → `delete` with new names only |
| `images written for an update survive a failed confirmation` | `update` succeeds, the confirming `list` throws → `Result.failure`, and `delete` is never called |
| `a successful update deletes files the draft no longer references` | base had `a`, `b`; content keeps `a` → after confirmation `delete(["b"])` |
| `a fallback create keeps the files` | id gone at confirmation → `create` with the same refs; no `delete` |
| `delete removes the draft's images` | listed draft with `a`, `b` → remote `delete`, then store `delete(["a","b"])` |
| `delete of a draft with another device's images touches no files` | no store `delete` |
| `listing to the end sweeps with every referenced name` | two pages, second has no cursor → one `sweep(did, names from both pages)` |
| `a partial listing does not sweep` | first page with a cursor only → no `sweep` |
| `a listing that does not start at the beginning does not sweep` | `getDrafts("c2")` returning no cursor → no `sweep` |
| `a listing that spans an account change does not sweep` | DID differs between the two pages → no `sweep` |
| `other devices' refs are not counted as ours` | they are not in the referenced set |
| `no signed-in account fails the save` | `viewerDidOrNull == null` → `DraftError.Failed`; no calls |

  Run the class. Expected: FAIL. Implement: the repository reads the DID once per call,
  builds `imageRefs` from the store, passes `{ name -> store.resolve(did, name) }` to the
  mapper, and tracks one in-progress listing (the DID it started under, the cursor it
  expects next, the names seen). Expected: PASS.

- [ ] **Step 4: Sign-out.** `DraftMediaSessionClearableTest`: `clearSession` with a signed-in
  DID calls `clearAccount(did)`; with none it does nothing; a throwing store doesn't throw
  out of `clearSession`. Implement `DraftMediaSessionClearable` and bind it
  `@Binds @IntoSet` as `SessionClearable` in `DraftsModule`.

- [ ] **Step 5: Gate.** `./gradlew :core:drafts:testProductionDebugUnitTest :core:posting:testProductionDebugUnitTest :core:drafts:lintProductionDebug :core:posting:lintProductionDebug :app:compileBenchDebugKotlin`. Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Device pass** (bench, foldable). Pick three photos, close, Save draft; reopen
  from the list → three images with their alt text. Remove one, save, reopen → two. Check
  the folder with `adb -s <serial> shell run-as net.kikin.nubecita ls -R no_backup/draft_media`:
  two files after the second save. Post the draft → images upload and the folder empties
  once the post is sent. Save a draft with five images → it reopens with five. Share an
  image into the composer from another app, save as a draft, reopen → the image is there
  (the shared copy is gone, the draft copy is not). Sign out in Settings → the account's
  folder is gone. Delete a draft with images → its files go.

- [ ] **Step 7: Commit** (`feat(drafts): keep a draft's images on the device`).

---

### Task 5: Image notices in the composer (bd `nubecita-4ok.5`)

**Files:**
- Create: `feature/composer/impl/src/main/kotlin/net/kikin/nubecita/feature/composer/impl/internal/DraftMediaNotice.kt`
- Modify: `.../impl/state/ComposerEvent.kt` (`RemoveDraftMedia`), `ComposerState.kt` (`dropOtherDeviceMedia`), `.../impl/ComposerViewModel.kt`, `.../impl/ComposerScreen.kt`, the three `strings.xml`
- Test: additions to `ComposerViewModelDraftTest.kt`; `src/screenshotTest/.../DraftMediaNoticeScreenshotTest.kt`

**Interfaces:**
- Consumes: `ComposerState.draftMedia`, `DraftRepository.save(..., dropOtherDeviceMedia)`.
- Produces:

```kotlin
// ComposerState gains: val dropOtherDeviceMedia: Boolean = false
// ComposerEvent gains: data object RemoveDraftMedia : ComposerEvent
@Composable internal fun DraftMediaNotice(media: DraftMedia, onRemove: () -> Unit, modifier: Modifier = Modifier)
```

Strings:

| Name | Text |
|---|---|
| `composer_draft_media_elsewhere` (plurals) | %1$d image is on %2$s. / %1$d images are on %2$s. |
| `composer_draft_video_elsewhere` | A video is on %1$s. |
| `composer_draft_media_gone` (plurals) | %d image is no longer on this device. / %d images are no longer on this device. |
| `composer_draft_media_remove` (plurals) | Remove it / Remove them |

The device name falls back to `composer_drafts_meta_other_device`.

- [ ] **Step 1: Tests.** Add to `ComposerViewModelDraftTest`:

| Test | Asserts |
|---|---|
| `adding media is refused while the draft has media elsewhere` | `AddAttachments`, `PasteImages`, `VideoPicked`, `GifPicked` leave the state unchanged |
| `saving keeps the other device's media` | `save(any(), "d1", dropOtherDeviceMedia = false)` |
| `RemoveDraftMedia makes the draft this device's` | `draftMedia == None`, `dropOtherDeviceMedia == true`; `Submit` works again; `AddAttachments` works again |
| `saving after RemoveDraftMedia drops it` | `save(any(), "d1", dropOtherDeviceMedia = true)` |
| `RemoveDraftMedia counts as a change` | `isUnchangedDraft` is false afterwards, so closing asks |
| `missing images are dropped on the next save` | `draftMedia = OnThisDevice(1, 2)` → the saved content has the one attachment; after the save `draftMedia == OnThisDevice(1, 0)` |
| `loading another draft resets the flag` | `dropOtherDeviceMedia == false` after `DraftPicked` |

  Run; expected FAIL; implement; expected PASS. `isUnchangedDraft` also returns false when
  `dropOtherDeviceMedia` is set or `draftMedia` has `missingCount > 0`.

- [ ] **Step 2: UI.** `DraftMediaNotice` is a `surfaceContainerHigh` banner above the
  attachment row: `OnOtherDevice` shows the images line (and the video line when
  `videoCount > 0`) with a text button from `composer_draft_media_remove` (quantity is the
  total count); `OnThisDevice` with `missingCount > 0` shows the gone line and no button;
  anything else renders nothing. The toolbar's image, video and GIF actions are disabled
  while `draftMedia is OnOtherDevice`, and so is Post.

- [ ] **Step 3: Screenshot fixtures.** `DraftMediaNoticeScreenshotTest`: one image elsewhere,
  three images elsewhere, a video elsewhere, no device name, one image gone, three gone;
  light and dark; also in es-419 and pt-BR for the three-images case, to catch a wrapped
  button.

- [ ] **Step 4: Full gate (top of the stack).**
  Run: `./gradlew :app:assembleDebug` then, separately, lint for every touched module
  (`:core:drafts`, `:core:posting`, `:core:posts`, `:feature:composer:impl` with
  `lintProductionDebug`; `:core:feed-mapping:lintDebug`), then
  `./gradlew jacocoTestReportAggregated spotlessCheck checkSortDependencies`. Run the
  compose-expert review on `git diff origin/main...HEAD`. Expected: all green, no Critical
  findings left open.

- [ ] **Step 5: Device pass** (bench, foldable, then a phone-width window). Open "Trip
  photos" → the notice names Google Pixel 8; Post and the attach actions are off; edit the
  text, save, reopen → the notice is still there. Tap Remove them → the notice goes, Post
  and attach work; save, reopen → no images, no notice. For the gone case: save a draft
  with two images, delete one file with `run-as`, reopen → one image and "1 image is no
  longer on this device."; save, reopen → no notice. Run a minified bench build
  (`:app:assembleBenchRelease -PdebugSignedRelease=true`) through save, list, open and post
  once.

- [ ] **Step 6: Commit** (`feat(composer): show where a draft's images are`).

---

## After the stack

- `gh stack merge --squash --yes`, then count the `Release` runs.
- `bd close` the five children and `nubecita-4ok`; `bd dolt push`.
- Archive `openspec/changes/add-server-drafts`.
- Follow-ups to file: video in drafts; an AppFunction that saves a draft; a thread composer.
