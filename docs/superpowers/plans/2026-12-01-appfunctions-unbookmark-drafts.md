# AppFunctions: unbookmarkPost, saveDraft, listDrafts — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add three Android AppFunctions: `unbookmarkPost`, `saveDraft`, `listDrafts`.

**Architecture:** Extend the existing `app/src/main/java/net/kikin/nubecita/appfunctions/` package. Behaviour and validation in `NubecitaAppFunctions` (JVM-testable, throws `AppFunctionFailure`); agent-facing KDoc and type mapping in `BaseNubecitaAppFunctionService`; return types in `AppFunctionModels.kt`.

**Tech Stack:** Kotlin, androidx.appfunctions 1.0 (KSP), Hilt, JUnit 5 + MockK.

**Spec:** `docs/superpowers/specs/2026-12-01-appfunctions-unbookmark-drafts-design.md`

## Global Constraints

- Function ids are `net.kikin.nubecita.appfunctions.BaseNubecitaAppFunctionService#<name>`; every id is listed in `AppFunctionAvailabilityGate.FUNCTION_IDS` and asserted in `AppFunctionIdsTest`.
- Every function starts with `requireSignedIn()`.
- Return-type properties carry inline KDoc (`@AppFunctionSerializable(isDescribedByKDoc = true)`).
- `app_metadata.xml`: `appfn:instructions` and `appfn:description` stay word-for-word identical.
- New/changed strings ship with `values-b+es+419` and `values-pt-rBR` translations in the same commit.
- `:app` is flavored: unit tests run as `./gradlew :app:testProductionDebugUnitTest --tests 'net.kikin.nubecita.appfunctions.*'`.

## Review Focus

- A handle-based `bsky.app` link to a deleted post passed to `unbookmarkPost`: the thread read 4xx's → `PostNotFound`. Expected and accepted (a DID URI still works); test pins it.
- `saveDraft` with text of only whitespace → `InvalidArgument`, no repository call.
- `saveDraft` when the account is at the draft limit → `Failed` whose message names the limit, not a generic error.
- `saveDraft` over 1,000 graphemes → repository's `DraftError.TooLong` → `InvalidArgument`.
- `listDrafts` with a draft the composer can't open (`content == null`, e.g. a thread) → still listed with `previewText` and its `postCount`.

---

### Task 1: `unbookmarkPost` (stack PR 1)

**Files:**
- Modify: `app/src/main/java/net/kikin/nubecita/appfunctions/NubecitaAppFunctions.kt`
- Modify: `app/src/main/java/net/kikin/nubecita/appfunctions/BaseNubecitaAppFunctionService.kt`
- Modify: `app/src/main/java/net/kikin/nubecita/appfunctions/AppFunctionAvailabilityGate.kt` (`FUNCTION_IDS`)
- Modify: `app/src/main/res/xml/app_metadata.xml` + `app_functions_display_description` in `values`, `values-b+es+419`, `values-pt-rBR`
- Test: `NubecitaAppFunctionsTest.kt`, `AppFunctionIdsTest.kt`

**Interfaces:**
- Produces: `suspend fun NubecitaAppFunctions.unbookmarkPost(post: String): String` (returns canonical DID-based AT URI); service `suspend fun unbookmarkPost(postUri: String): String`.

- [ ] **Step 1: Failing tests** in `NubecitaAppFunctionsTest`:
  - `unbookmarkPostWithADidUriRemovesTheBookmarkWithoutLoadingThePost` — `coEvery { bookmarkRepository.unbookmark(any()) } returns Result.success(Unit)`; result `== didUri`; `coVerify { bookmarkRepository.unbookmark(match { it.uri == AtUri(didUri) }) }`; `coVerify(exactly = 0)` on `postRepository.getPost` and `postThreadRepository.getPostThread`.
  - `unbookmarkPostResolvesAHandleBasedLinkFirst` — thread read of `handleUri` returns `Focus(post)`; result `== didUri`; unbookmark called with `didUri`.
  - `unbookmarkPostReportsAHandleBasedLinkThatDoesNotExist` — thread read fails with `XrpcError(status = 400)` → `assertThrows<AppFunctionFailure.PostNotFound>`.
  - `unbookmarkPostRejectsSomethingThatIsNotAPost` — `"hello"` → `InvalidArgument`.
  - `unbookmarkPostReportsARepositoryFailure` — `Result.failure(IOException())` → `AppFunctionFailure.Failed`.
  - `unbookmarkPostRequiresSignIn` — `sessionState.value = SessionState.SignedOut` → `SignedOut`.
  - In `AppFunctionIdsTest`: assert `"$service#unbookmarkPost" == NubecitaAppFunctionService.FUNCTION_ID_UNBOOKMARK_POST`, add it to the gate set.
- [ ] **Step 2: Run** `./gradlew :app:testProductionDebugUnitTest --tests 'net.kikin.nubecita.appfunctions.*'` → FAIL (unresolved `unbookmarkPost` / constant).
- [ ] **Step 3: Implement.** In `NubecitaAppFunctions`: `requireSignedIn()`, `canonicalPostUri(requirePostUri(post, "postUri"))`, then `bookmarkRepository.unbookmark(StrongRef(uri = AtUri(uri), cid = Cid(UNUSED_CID)))` — the repository sends only the URI; give the placeholder a named constant with a one-line comment. Failure → `Failed("Couldn't remove the bookmark from Bluesky.")`. In the service: `@AppFunctionDeclaration(isDescribedByKDoc = true) suspend fun unbookmarkPost(postUri: String): String = reported { functions.unbookmarkPost(postUri) }`, KDoc summary "Removes a Bluesky post from the signed-in user's bookmarks.", `@param` as `bookmarkPost`'s, `@return The AT URI of the post that was removed from bookmarks.` Add `"$SERVICE#unbookmarkPost"` to `FUNCTION_IDS`.
- [ ] **Step 4: Metadata.** Both `instructions`/`description`: "…saves posts to the user's bookmarks, removes them, and lists bookmarked posts…". Display string: en "…save posts to your bookmarks, remove them, and list your bookmarks."; es "…guarda publicaciones en tus guardados, las quita y muestra tus guardados."; pt "…salva posts nos seus salvos, remove-os e lista os seus salvos."
- [ ] **Step 5: Run** the tests again plus `AppMetadataXmlTest` → PASS. Then `./gradlew :app:lintProductionDebug spotlessCheck` → clean.
- [ ] **Step 6: Commit** `feat(appfunctions): add unbookmarkPost` with `Refs: <child-1 id>`.

### Task 2: `saveDraft` + `listDrafts` (stack PR 2)

**Files:**
- Modify: `NubecitaAppFunctions.kt` (inject `DraftRepository`), `BaseNubecitaAppFunctionService.kt`, `AppFunctionModels.kt`, `AppFunctionAvailabilityGate.kt`, `app_metadata.xml`, the three `strings.xml`
- Test: `NubecitaAppFunctionsTest.kt` (add `draftRepository` mock to the constructor), `AppFunctionIdsTest.kt`

**Interfaces:**
- Consumes: `DraftRepository.save(content, draftId = null)`, `getDrafts(cursor)`; `DraftsPage`, `SavedDraft`, `DraftError` from `:core:drafts`.
- Produces: `NubecitaAppFunctions.saveDraft(text: String, quotePost: String?): String` (draft id); `NubecitaAppFunctions.listDrafts(cursor: String?): DraftsPage`. Serializable types in `AppFunctionModels.kt`:
  - `SavedBlueskyDraft(draftId: String)`
  - `BlueskyDraft(draftId: String, text: String, updatedAt: java.time.Instant, postCount: Int)`
  - `BlueskyDraftsPage(drafts: List<BlueskyDraft>, nextCursor: String?)`
  Service: `saveDraft(text: String, quotePostUri: String? = null): SavedBlueskyDraft`, `listDrafts(cursor: String? = null): BlueskyDraftsPage`.

- [ ] **Step 1: Failing tests:**
  - `saveDraftCreatesANewDraft` — `coEvery { draftRepository.save(any(), any(), any()) } returns Result.success("draft1")`; result `"draft1"`; verify `save(DraftContent(text = "hi", langs = null, audience = PostAudience.DEFAULT, quote = null, linkUri = null), draftId = null, dropOtherDeviceMedia = false)`.
  - `saveDraftQuotesAResolvedPost` — `postRepository.getPost(didUri)` returns `post`; saved content's `quote == strongRef`.
  - `saveDraftReportsAQuoteTargetThatDoesNotExist` — `getPost` fails with `PostNotFoundException(didUri)` → `PostNotFound`; `save` never called.
  - `saveDraftRejectsBlankText` — `"   "` → `InvalidArgument`; `save` never called.
  - `saveDraftReportsTextThatIsTooLong` — repository returns `Result.failure(DraftError.TooLong)` → `InvalidArgument`.
  - `saveDraftReportsTheDraftLimit` — `DraftError.LimitReached` → `Failed` with `message` containing `"as many drafts as Bluesky allows"`.
  - `saveDraftReportsOtherFailures` — `DraftError.Failed(IOException())` → `Failed`.
  - `listDraftsReturnsThePage` — repository returns `DraftsPage(persistentListOf(openable, thread), cursor = "c2")` built with `savedDraftFixture(...)` (thread one: `blocker = DraftBlocker.Thread`, `content = null`, `postCount = 3`); result is that same page (`assertSame`); passes `cursor` through.
  - `listDraftsReportsAFailure` → `Failed`.
  - `saveDraftRequiresSignIn`, `listDraftsRequiresSignIn`.
  - `AppFunctionIdsTest`: `saveDraft`, `listDrafts` constants and gate set.
- [ ] **Step 2: Run** the test command → FAIL.
- [ ] **Step 3: Implement** the two functions per the spec's error mapping; quote resolution through the existing private `resolvePost(requirePostUri(it, "quotePostUri"))` (handles DID and handle forms). Service functions with KDoc:
  - `saveDraft`: "Saves a Bluesky post as a new draft on the signed-in user's account. Nothing is posted; the user can open the draft later in Nubecita or another Bluesky app." `@param text` "The text of the post, up to 1,000 characters." `@param quotePostUri` "A post to quote: its bsky.app link or its AT URI. If omitted, the draft quotes nothing." `@return The saved draft.`
  - `listDrafts`: "Lists the drafts saved on the signed-in user's Bluesky account." `@param cursor` as `listBookmarkedPosts`. `@return One page of drafts.`
  - Mapping `SavedDraft → BlueskyDraft`: `text = previewText`, `updatedAt = Instant.ofEpochSecond(...)` as `toBlueskyPost` does.
  Add both ids to `FUNCTION_IDS`.
- [ ] **Step 4: Metadata.** `instructions`/`description` add: "It also saves posts as drafts on the user's account and lists those drafts; a saved draft is not posted." Display string en: "…list your bookmarks, and save posts as drafts." es: "…muestra tus guardados y guarda publicaciones como borradores." pt: "…lista os seus salvos e salva posts como rascunhos."
- [ ] **Step 5: Run** tests → PASS; `./gradlew :app:lintProductionDebug spotlessCheck` → clean; `./gradlew :app:assembleDebug` → BUILD SUCCESSFUL.
- [ ] **Step 6: Commit** `feat(appfunctions): add saveDraft and listDrafts` with `Refs: <child-2 id>`.

### Task 3: Device pass (bench) and OpenSpec bookkeeping

- [ ] Install bench debug on a bench AVD (never the signed-in `Pixel_10_Pro*` AVDs). `cmd app_function list-app-functions --package net.kikin.nubecita` lists six functions.
- [ ] `execute-app-function` for `unbookmarkPost` (DID URI → returns it), `saveDraft` (`{"text":"hello"}` → draft id; `{"text":" "}` → 1001), `listDrafts` (returns the seeded drafts, including the thread, and then the draft `saveDraft` just created). Sign out in Settings → all six `is-enabled` false.
- [ ] Append the real-account checks (non-empty `listDrafts`, a real unbookmark) to `add-app-functions` task 4.3.
