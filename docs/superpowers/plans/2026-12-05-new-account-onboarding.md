# New-Account Onboarding Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A Bluesky account that follows nobody sees a four-step welcome (Welcome → Interests → Follow people → Pick feeds) once, and lands on Discover instead of an empty Following feed until it follows someone.

**Architecture:** A `@Singleton` gate in `:feature:onboarding:impl` watches `CurrentAccount.followsCount` and a per-DID DataStore done-set, and signals `MainShell`, which pushes `NewAccountWelcome` (an `adaptiveDialog()` route) onto the inner back stack. Suggestions come from a new `:core:suggestions` module that calls the unspecced endpoints through `XrpcClient.query` with a per-request topics header (new in atproto-kotlin). The feed host forces Discover while the account still follows nobody (or only `@nubecita.app`).

**Tech Stack:** Kotlin 2.3, Compose M3 Expressive, Navigation 3, Hilt, DataStore Preferences, atproto-kotlin `XrpcClient`, JUnit 5 + MockK + Turbine, AGP screenshot test suites.

**Spec:** `docs/superpowers/specs/2026-12-05-new-account-onboarding-design.md`

## Global Constraints

- Nubecita account: handle `nubecita.app`, DID `did:plc:mjtpxzk2orgb7zq6oikec5hi`. Following it is offered, never pre-selected, and never counts as "following someone" for the Discover fallback.
- Interest tags, exactly these 24 values in this order: `animals, art, books, comedy, comics, culture, dev, education, finance, food, gaming, journalism, movies, music, nature, news, pets, photography, politics, science, sports, tech, tv, writers`. Display names differ only for `dev` ("Software Dev"), `gaming` ("Video Games"), `tv` ("TV"). Strings in `values/`, `values-es/` (es-419 copy) and `values-pt-rBR/`, same commit.
- `followsCount` absent from a successful `getProfile` = **not loaded** (`null`), never 0.
- Onboarding is marked done for a DID **at push time**, and when the loaded count is > 0. Never cleared on sign-out.
- Topics header: `x-atproto-bsky-topics: <tags joined by ",">`, sent only when the selection is non-empty; plus `Accept-Language: <ReaderLanguages.languages joined by ",">`.
- Limits: 8 suggested accounts (all pre-selected), 6 suggested feeds (none pre-selected).
- Preference writes are read-modify-write: `getPreferences` → replace/add one union entry → `putPreferences` the whole list. Every other entry survives byte-for-byte.
- Analytics events: `onboarding_welcome_shown`; `onboarding_welcome_completed` (`interests_count`, `followed_count`, `pinned_count`, `followed_nubecita`); `onboarding_welcome_skipped` (`step`, one of `welcome|interests|follow|feeds`).
- ViewModels never hold nav state; the gate exposes a signal, `MainShell` calls `navState.add(...)`.
- Every `Scaffold` sets `containerColor = MaterialTheme.colorScheme.surface`.
- Flavored modules (use `lintProductionDebug` / `testProductionDebugUnitTest`): `:core:profile`, `:core:preferences`, `:core:feeds`, `:feature:feed:impl`, `:feature:search:impl`. `:feature:onboarding:impl` is plain. A new `:core:suggestions` is plain unless it ships `src/bench/`. Any interface change: grep every implementor, including `src/bench/` and test fakes, and compile the bench variant.
- No `!!`. Commits: Conventional, `Refs: <bd-id>` footer, no attribution lines.

## Review Focus

1. **AppView hasn't indexed a just-created account** → first `getProfile` fails or omits `followsCount`; the welcome must still appear within ~10 s, not next launch. (Task 1 test: `retries until followsCount arrives`.)
2. **Account switch mid-session** (A follows nobody → sign out → B) → the gate must evaluate B fresh and never push for A's DID after A left. (Task 5 test: `does not push for a DID that is no longer current`.)
3. **Pinning one feed on an account with no saved feeds** → Following and Discover must remain in the chip row. (Task 4 test: `seed then pin keeps Following and Discover`.)
4. **All follows in step 3 fail (offline)** → user still advances to step 4, snackbar shown, completed event reports `followed_count = 0`. (Task 6 test: `follow failures still advance`.)
5. **Device previously used by an account that selected a custom feed** → new account opens on Discover, not the inherited selection; once the count rises, the persisted selection returns. (Task 7 tests.)

---

## Stack layout

Task 0 lands first as its own PR in **atproto-kotlin** and needs a release. Tasks 1–7 are bd epic `nubecita-5yt0` (children `nubecita-5yt0.1` … `.7`, in task order), one `gh stack`, one PR per task, in this order (each PR targets the one below). Task 3 needs the atproto release from Task 0 (bump the `atproto` pin in `gradle/libs.versions.toml` in Task 3's PR).

---

### Task 0 (atproto-kotlin): per-request headers on `XrpcClient`

**Files:**
- Modify: `runtime/src/commonMain/kotlin/io/github/kikin81/atproto/runtime/XrpcClient.kt` (`query`, both public `procedure` overloads, `executeProcedure`)
- Test: `runtime/src/jvmTest/kotlin/io/github/kikin81/atproto/runtime/XrpcClientHeadersTest.kt` (Ktor `MockEngine`)

**Interfaces:**
- Produces: `headers: Map<String, String> = emptyMap()` as the **last** parameter of `query` and every `procedure` overload (source-compatible for named and positional callers). Applied after auth and proxy headers on the first request **and** the 401 retry. A header named `Authorization`, `DPoP` or `atproto-proxy` throws `IllegalArgumentException` (auth/proxy stay owned by their parameters).

- [ ] **Step 1: Write failing tests** — `query sends custom headers`, `query resends custom headers on the 401 retry` (MockEngine returns 401 with `WWW-Authenticate: DPoP error="use_dpop_nonce"` + `DPoP-Nonce`, then 200; a fake `AuthProvider.onUnauthorized` returns true; assert both recorded requests carry `x-atproto-bsky-topics: art,tech`), `procedure sends custom headers`, `reserved header names are rejected`.
- [ ] **Step 2:** `./gradlew :runtime:jvmTest --tests '*XrpcClientHeadersTest*'` → FAIL (no such parameter).
- [ ] **Step 3:** Implement: a private `HttpRequestBuilder.applyHeaders(headers)` called next to `applyProxy` in all four request builders; validate reserved names once at function entry.
- [ ] **Step 4:** Same command → PASS; then `./gradlew check`.
- [ ] **Step 5:** Commit `feat(runtime): allow per-request headers on XrpcClient calls`, open PR, release (minor) after merge.

---

### Task 1: `followsCount` on the current account (`:core:profile`) (`nubecita-5yt0.1`)

**Files:**
- Modify: `core/profile/src/main/kotlin/net/kikin/nubecita/core/profile/ActorProfile.kt`, `ActorProfileRepository.kt`, `CurrentAccountRepository.kt`
- Create: `core/profile/src/main/kotlin/net/kikin/nubecita/core/profile/NubecitaAccount.kt`
- Modify: every `ActorProfileRepository` / `CurrentAccountRepository` implementor and fake (`git grep -n "ActorProfileRepository\b\|CurrentAccountRepository\b" -- '*.kt'`, including `src/bench/`)
- Test: `core/profile/src/test/.../DefaultCurrentAccountRepositoryTest.kt`

**Interfaces:**
- Produces:
  - `ActorProfile(…, followsCount: Long? = null, viewerFollowingUri: String? = null)` — mapped from `ProfileViewDetailed.followsCount` and `viewer.following`.
  - `CurrentAccount(…, followsCount: Long? = null)`.
  - `CurrentAccountRepository.refresh(): Unit` (suspend) — re-fetches the profile for the current DID and updates `account`; failure keeps the last value.
  - `object NubecitaAccount { const val DID = "did:plc:mjtpxzk2orgb7zq6oikec5hi"; const val HANDLE = "nubecita.app" }`.
  - Retry: up to 3 attempts, delays `1_000L` then `3_000L` then `6_000L` ms (≈10 s), on failure **or** on a success with `followsCount == null`. A success with null count after all attempts still updates display fields, count stays null. Constants internal in `DefaultCurrentAccountRepository`.

- [ ] **Step 1: Failing tests** (StandardTestDispatcher via `MainDispatcherExtension`, `runTest(ext.dispatcher)`, virtual time):
  - `seed has null followsCount`
  - `retries until followsCount arrives` — fetch fails, fails, then returns `followsCount = 0`; after `advanceTimeBy(10_001)` `account.value.followsCount == 0L` and `coVerify(exactly = 3)`.
  - `success without followsCount is treated as not loaded and retried` — returns null count 3×; final `followsCount == null`, 3 calls.
  - `stops after three attempts`
  - `refresh updates followsCount` — 0 then `refresh()` returns 5 → 5.
  - `sign-out mid-retry cancels the retry` (session flips to SignedOut during the backoff; no further calls, account null).
- [ ] **Step 2:** `./gradlew :core:profile:testProductionDebugUnitTest` → FAIL.
- [ ] **Step 3:** Implement. Keep `collectLatest` so a DID change cancels the retry loop.
- [ ] **Step 4:** Tests PASS; `./gradlew :core:profile:lintProductionDebug :app:compileBenchDebugKotlin`.
- [ ] **Step 5:** Commit `feat(profile): expose followsCount on the current account`.

---

### Task 2: per-DID onboarding done-set (`:core:preferences`) (`nubecita-5yt0.2`)

**Files:**
- Create: `core/preferences/src/main/kotlin/net/kikin/nubecita/core/preferences/NewAccountOnboardingStore.kt` (interface + `internal class DefaultNewAccountOnboardingStore`, mirroring `DefaultWatchFeedsPreference`: IOException on read → empty set)
- Modify: the Hilt module that binds `WatchFeedsPreference` (bind the new store beside it)
- Test: `core/preferences/src/test/.../DefaultNewAccountOnboardingStoreTest.kt` (real DataStore in a JUnit temp dir)

**Interfaces:**
- Produces: `interface NewAccountOnboardingStore { fun isDone(did: String): Flow<Boolean>; suspend fun markDone(did: String) }`. Key `stringSetPreferencesKey("new_account_onboarding_done_dids")`.

- [ ] **Step 1: Failing tests:** `unknown DID is not done`, `markDone marks only that DID`, `markDone is idempotent`, `read IOException reads as not done`.
- [ ] **Step 2:** `./gradlew :core:preferences:testProductionDebugUnitTest` → FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** PASS; lint the module.
- [ ] **Step 5:** Commit `feat(preferences): remember which accounts finished new-account onboarding`.

---

### Task 3: `:core:suggestions` (onboarding users, suggested feeds, interests save) (`nubecita-5yt0.3`)

**Files:**
- Create module `core/suggestions` (`nubecita.android.library` + `nubecita.android.hilt`; `consumer-rules.pro` present; add to `settings.gradle.kts`; namespace `net.kikin.nubecita.core.suggestions`)
- Create: `SuggestionsRepository.kt`, `DefaultSuggestionsRepository.kt`, `InterestTags.kt`, `InterestsRepository.kt`, `di/SuggestionsModule.kt`
- Modify: `gradle/libs.versions.toml` (atproto → Task 0 release)
- Modify: `feature/search/impl/.../data/DefaultExploreRepository.kt` — feeds section calls `SuggestionsRepository.suggestedFeeds(limit = FEEDS_LIMIT)` instead of its private `getSuggestedFeeds` request; the response envelope moves to `:core:suggestions`.
- Test: `core/suggestions/src/test/.../DefaultSuggestionsRepositoryTest.kt`, `InterestsRepositoryTest.kt`; existing `DefaultExploreRepositoryTest` keeps passing unchanged.

**Interfaces:**
- Consumes: `XrpcClient.query(…, headers = …)` (Task 0); `ReaderLanguages.languages`; `ModerationPreferencesRepository` + `ContentModerator` for labels.
- Produces:
  - `object InterestTags { val ALL: ImmutableList<String> }` (the 24 values, Global Constraints order).
  - `data class SuggestedAccount(did, handle, displayName: String?, avatarUrl: String?, description: String?)`, `data class SuggestedFeed(uri, displayName, description: String?, avatarUrl: String?, creatorHandle: String)`.
  - `interface SuggestionsRepository { suspend fun onboardingAccounts(topics: List<String>, limit: Int): Result<ImmutableList<SuggestedAccount>>; suspend fun suggestedFeeds(limit: Int): Result<ImmutableList<SuggestedFeed>> }`.
    - `onboardingAccounts` → `app.bsky.unspecced.getSuggestedOnboardingUsers` with `limit` only (no `category`), header `x-atproto-bsky-topics` iff `topics` non-empty, `Accept-Language` always when languages non-empty. Drops the viewer's own DID, `NubecitaAccount.DID`, accounts the viewer already follows, and accounts whose labels `ContentModerator` would Warn or Filter under the user's `ModerationPrefs`.
    - `suggestedFeeds` → `app.bsky.unspecced.getSuggestedFeeds`, `limit` only.
  - `interface InterestsRepository { suspend fun saveInterests(tags: List<String>): Result<Unit> }` — merges `app.bsky.actor.defs#interestsPref { tags }` into the full preference list (replace existing entry or append), reusing the `asPutPreference()` conversion pattern from `:core:moderation`'s `PreferencesUnionMapping`. Empty `tags` → no write, success.

- [ ] **Step 1: Failing tests** (MockEngine-backed `XrpcClient`):
  - `onboarding request carries topics header when tags selected` (`art,tech`) and `omits topics header when no tags`.
  - `onboarding request never sends category`.
  - `filters self, nubecita, already-followed and warn-labelled accounts`.
  - `suggestedFeeds maps generator views`.
  - `saveInterests replaces existing interestsPref and keeps others verbatim` (input has savedFeedsPrefV2 + contentLabelPref + old interestsPref; output has the first two unchanged and one interestsPref with new tags).
  - `saveInterests appends when absent`; `saveInterests with no tags does not write`.
  - `InterestTags has the 24 tags in order`.
- [ ] **Step 2:** `./gradlew :core:suggestions:testDebugUnitTest` → FAIL.
- [ ] **Step 3:** Implement; migrate Explore's feeds call.
- [ ] **Step 4:** PASS; `./gradlew :core:suggestions:lintDebug :feature:search:impl:testProductionDebugUnitTest :feature:search:impl:lintProductionDebug checkSortDependencies`.
- [ ] **Step 5:** Commit `feat(suggestions): add shared suggestions module with topic-aware onboarding users`.

---

### Task 4: seed default feeds (`:core:feeds`) (`nubecita-5yt0.4`)

**Files:**
- Modify: `core/feeds/src/main/kotlin/net/kikin/nubecita/core/feeds/PinnedFeedsRepository.kt` (interface + `DefaultPinnedFeedsRepository`, under the existing `writeMutex` and `mutationGeneration`)
- Modify: every `PinnedFeedsRepository` implementor/fake (incl. `src/bench/`)
- Test: `core/feeds/src/test/.../DefaultPinnedFeedsRepositoryTest.kt`

**Interfaces:**
- Produces: `suspend fun seedDefaultFeedsIfEmpty(): Result<Unit>` — if the server's `savedFeedsPrefV2` has no items (or is absent), writes `[timeline "following" pinned, feed DISCOVER_FEED_URI pinned]` with fresh TIDs, merged into the full preference list; otherwise no-op. Refreshes the local cache afterwards like `pinFeed` does.

- [ ] **Step 1: Failing tests:** `seeds following and discover when saved feeds empty`, `seeds when savedFeedsPrefV2 absent`, `no-op when saved feeds exist`, `other preferences untouched`, `seed then pin keeps Following and Discover` (seed, then `pinFeed(x)` → pinned = following, discover, x).
- [ ] **Step 2:** `./gradlew :core:feeds:testProductionDebugUnitTest` → FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** PASS; lint `:core:feeds`; compile bench.
- [ ] **Step 5:** Commit `feat(feeds): seed Following and Discover for accounts with no saved feeds`.

---

### Task 5: the gate and the `NewAccountWelcome` route (`nubecita-5yt0.5`)

**Files:**
- Create: `feature/onboarding/api/.../NewAccountWelcome.kt` (`@Serializable data object NewAccountWelcome : NavKey`)
- Create: `feature/onboarding/impl/.../welcome/NewAccountOnboardingGate.kt`
- Modify: `feature/onboarding/impl/.../di/OnboardingNavigationModule.kt` — add a `@MainShell @IntoSet` installer: `entry<NewAccountWelcome>(metadata = adaptiveDialog()) { NewAccountWelcomeScreen(onClose = { navState.removeLast() }) }` (screen from Task 6; in this PR a minimal stub screen with a Close button so the route is testable).
- Modify: `app/src/main/java/net/kikin/nubecita/shell/MainShell.kt` — one `LaunchedEffect(Unit)` collecting the gate's signal, skipping when `NewAccountWelcome` is already on the current back stack, then `navState.add(NewAccountWelcome)`. The gate is obtained via a Hilt `@EntryPoint` (or injected into an existing shell-scoped ViewModel) — not a CompositionLocal.
- Test: `feature/onboarding/impl/src/test/.../NewAccountOnboardingGateTest.kt`

**Interfaces:**
- Consumes: `CurrentAccountRepository.account` (Task 1), `NewAccountOnboardingStore` (Task 2), `PinnedFeedsRepository.seedDefaultFeedsIfEmpty()` (Task 4), `AnalyticsClient`.
- Produces: `@Singleton class NewAccountOnboardingGate { val pushRequests: Flow<NewAccountWelcome> }` — a `Channel`-backed flow (receive-once). Rules: `followsCount == null` → wait; `> 0` → `markDone(did)`; `== 0 && !isDone(did) && did !in firedThisProcess` → `markDone(did)`, add to `firedThisProcess`, launch `seedDefaultFeedsIfEmpty()` (failure logged, non-fatal), log `onboarding_welcome_shown`, emit. Evaluation keyed on `did` with `collectLatest` so a DID change cancels pending work.

- [ ] **Step 1: Failing tests:** `pushes once for a new account with zero follows`, `waits while followsCount is null`, `marks done without pushing when followsCount above zero`, `does not push when already done`, `does not push twice in one process` (count re-emits 0 after a refresh), `does not push for a DID that is no longer current` (account switches during `isDone` read), `seeds default feeds when pushing`, `seed failure still pushes`.
- [ ] **Step 2:** `./gradlew :feature:onboarding:impl:testDebugUnitTest` → FAIL.
- [ ] **Step 3:** Implement gate, route, MainShell effect.
- [ ] **Step 4:** PASS; `./gradlew :feature:onboarding:impl:lintDebug :app:assembleDebug`; device check on `Nubecita_Bench_*`/a fresh account: route appears once over the feed, Back closes it, relaunch does not show it.
- [ ] **Step 5:** Commit `feat(onboarding): show a welcome route to accounts that follow nobody`.

---

### Task 6: the four-step flow (UI + ViewModel + strings + analytics) (`nubecita-5yt0.6`)

**Files:**
- Create in `feature/onboarding/impl/.../welcome/`: `NewAccountWelcomeContract.kt`, `NewAccountWelcomeViewModel.kt`, `NewAccountWelcomeScreen.kt` (stateful + stateless `NewAccountWelcomeContent`), `steps/WelcomeStep.kt`, `steps/InterestsStep.kt`, `steps/FollowStep.kt`, `steps/FeedsStep.kt`
- Modify: `core/analytics/.../AnalyticsEvent.kt` — `OnboardingWelcomeShown`, `OnboardingWelcomeCompleted(interestsCount, followedCount, pinnedCount, followedNubecita)`, `OnboardingWelcomeSkipped(step: OnboardingStep)` with `enum class OnboardingStep(wire)`; `AnalyticsValidator` tests cover the names.
- Modify: `feature/onboarding/impl/src/main/res/values{,-es,-pt-rBR}/strings.xml`
- Test: `NewAccountWelcomeViewModelTest.kt`; screenshot previews in `src/screenshotTest/` for each step × light/dark (`NubecitaCanvasPreviewTheme`), plus Expanded dialog width.

**Interfaces:**
- Consumes: Task 1 (`CurrentAccountRepository.account`, `.refresh()`, `NubecitaAccount`), Task 3 (`SuggestionsRepository`, `InterestsRepository`, `InterestTags`), `FollowRepository.follow(subjectDid): Result<String>`, `PinnedFeedsRepository.pinFeed/unpinFeed`, `AnalyticsClient`.
- Produces:
  - `sealed interface WelcomeStep { Welcome; Interests; Follow; Feeds }` as `NewAccountWelcomeState.step`.
  - State fields: `handle`, `displayName`, `nubecitaFollowed: Boolean`, `nubecitaFollowInFlight`, `selectedTags: ImmutableSet<String>`, `accounts: ImmutableList<SuggestedAccount>`, `selectedAccountDids: ImmutableSet<String>`, `accountsLoading`, `followInFlight`, `feeds: ImmutableList<SuggestedFeed>`, `pinnedFeedUris: ImmutableSet<String>`, `feedsLoading`.
  - Effects: `Close`, `ShowFollowPartialFailure(failed: Int)`, `ShowError`.
  - Events: `ToggleNubecitaFollow`, `ToggleTag(tag)`, `ToggleAccount(did)`, `ToggleFeed(uri)`, `Next`, `FollowSelected`, `Skip`, `Done`.
  - Behaviour: Interests `Next` → `saveInterests(selected)` (failure ignored) then load accounts with those topics; `FollowSelected` → follows in parallel, partial failure → effect + still advance; after any successful follow call `CurrentAccountRepository.refresh()`; feed toggle pins/unpins immediately (revert toggle + `ShowError` on failure); `Skip` on any step → `skipped(step)` + `Close`; `Done` → `completed(...)` + `Close`.

- [ ] **Step 1: Failing VM tests:** `welcome shows display name or handle`, `nubecita follow toggles and is not preselected`, `interests next saves selection and loads accounts with topics`, `interests next with no selection loads uncategorised and does not save`, `interest save failure still advances`, `accounts all preselected`, `follow selected follows only selected and advances`, `follow failures still advance` (all fail → `ShowFollowPartialFailure(n)`, step = Feeds, completed later reports `followed_count = 0`), `refresh called after a successful follow`, `feed toggle pins and reverts on failure`, `skip logs step and closes`, `done logs completed counts and closes`.
- [ ] **Step 2:** `./gradlew :feature:onboarding:impl:testDebugUnitTest` → FAIL.
- [ ] **Step 3:** Implement VM, then UI: `FlowRow` of `FilterChip`s (24 tags, localized), account rows with checkbox, feed rows with toggle, bottom primary button + Skip text button; Scaffold `containerColor = surface`, standard insets for an adaptive-dialog sub-route.
- [ ] **Step 4:** Tests PASS; `./gradlew :feature:onboarding:impl:updateScreenshots` (keep only new images), lint, `:app:assembleDebug`; run the compose-expert skill on the stack's cumulative diff; device pass on phone + Expanded width (dialog) with a fresh account; check es/pt labels fit (long-label rule).
- [ ] **Step 5:** Commit `feat(onboarding): build the welcome, interests, follow and feeds steps`.

---

### Task 7: Discover fallback in the feed host (`:feature:feed:impl`) (`nubecita-5yt0.7`)

**Files:**
- Modify: `feature/feed/impl/src/main/kotlin/net/kikin/nubecita/feature/feed/impl/FeedHostViewModel.kt`
- Test: `feature/feed/impl/src/test/.../FeedHostViewModelTest.kt`

**Interfaces:**
- Consumes: `CurrentAccountRepository.account` (Task 1), `ActorProfileRepository.fetchProfile(NubecitaAccount.DID)` → `viewerFollowingUri`.
- Produces: internal `fallbackActive: Boolean` = `followsCount == 0L || (followsCount == 1L && followsOnlyNubecita)`, where `followsOnlyNubecita` is one `fetchProfile(NubecitaAccount.DID)` read (only when the count is exactly 1; failure → treat as not only-Nubecita, i.e. no fallback). While active, the initial selection ignores `lastSelectedFeedUri` and picks `DISCOVER_FEED_URI` if pinned, else the first pinned feed. A user tap during the session wins. When `fallbackActive` turns false and the user has not tapped, re-apply the persisted/default selection. Selections made while the fallback is active are not persisted unless the user tapped.

- [ ] **Step 1: Failing tests:** `zero follows opens Discover ignoring persisted selection`, `follows only nubecita opens Discover`, `one non-nubecita follow uses persisted selection`, `null followsCount uses persisted selection`, `discover not pinned falls back to first pinned feed`, `count rising restores persisted selection`, `user tap during fallback is kept and persisted`.
- [ ] **Step 2:** `./gradlew :feature:feed:impl:testProductionDebugUnitTest` → FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** PASS; lint; then the **top-of-stack full gate**: `./gradlew :app:assembleDebug`, every touched module's lint, `jacocoTestReportAggregated`, compose-expert review of `git diff origin/main...HEAD`, device pass (fresh account end-to-end: sign up → welcome → follow 0 → lands on Discover; follow someone → Following on next open).
- [ ] **Step 5:** Commit `feat(feed): open Discover for accounts that follow nobody yet`.
