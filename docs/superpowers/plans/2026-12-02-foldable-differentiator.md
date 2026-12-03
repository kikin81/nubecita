# Foldable Differentiator (Epic 2, `nubecita-s3am`) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** On an unfolded foldable or tablet, a reply or quote opens as a pane beside the thread or list it came from ("reply beside the thread"), and video gets full tabletop support.

**Architecture:** Reply/quote composer entries get `ListDetailSceneStrategy.extraPane()` metadata, computed per route; new posts keep `adaptiveDialog()`. The list-detail directive allows 2 panes below 1200dp and 3 from 1200dp. `AdaptiveDialogSceneStrategy` also claims a reply composer that sits on top of a non-list-detail entry (the vertical video feed), and, if the spike shows 1.3.0 can't render list | composer, on top of a list entry. Retargeting an open composer goes through `MainShellNavState`'s existing snapshot-backed results, not an event bus. Tabletop video follows `docs/adaptive-layouts.md` § Foldable tabletop posture.

**Tech Stack:** Navigation 3 1.2.2 (`entry<K>(metadata = (K) -> Map)` overload), `material3-adaptive-navigation3` 1.3.0 (pinned, **no bump in this epic**), Compose Grid, androidx.window, JUnit Jupiter, MockK, Turbine.

**Spec:** `docs/superpowers/specs/2026-12-02-large-screen-badge-and-foldable-differentiator-design.md` (Epic 2 sections 2.1–2.3, Open risks)

**Depends on:** Epic 1 Task 2 (840dp cutoff and `composerInContainer`) and Task 8 (`shouldMoveFocusIntoNewPane`) merged to `main`.

## Global Constraints

- Pane count: **max 2 horizontal partitions below 1200dp, 3 at ≥ 1200dp** (`LARGE_WINDOW_WIDTH = 1200.dp` in `MainShell.kt`).
- New post (no reply/quote target): full screen below **840dp**, adaptive dialog from 840dp up. Vertical video feed replies follow the new-post rule. Replies from the media viewer and the fullscreen video player go through the outer navigator (`MediaViewerNavigationModule` is `@OuterShell`), whose `NavDisplay` has no scene strategies: they keep the outer-shell composer entry, full screen at every width, unchanged by this epic.
- Callers push with a single width-agnostic call; no width checks at call sites.
- Do not bump `material3-adaptive-navigation3`. If a bump would fix something, file a separate bd issue.
- The composer's `ComposerViewModel` and editor `TextFieldState` survive pane ↔ full screen ↔ dialog transitions; a half-written post is never lost on fold, unfold or rotate.
- In the pane, the composer's bottom toolbar owns the IME (`bottomBar` + `Modifier.navigationBarsPadding().imePadding()`), with no double padding.
- New strings ship with es-419 and pt-BR in the same commit. UI changes ship with previews + screenshot tests.
- Flavored-module task names per CLAUDE.md; check with `git grep -l nubecita.android.flavors -- <dir>`.
- Real bench AVDs only (`Nubecita_Bench_*`); one pass on a physical foldable when available.

## Review Focus

1. **Reply on another post while the composer is open but hidden** (the user tapped an author in the adjacent pane first). The top is no longer the composer, so a second composer is pushed; Back from it must return to the first composer with its draft. This holds when the reply comes from a list **below** the hidden composer too: `[Feed, Thread, ComposerA, Profile]` shows Feed | Profile, and Reply on a Feed card must not trim ComposerA away. Pinned in Task 4 (`openReplyComposer` with a composer below the top pushes without trimming, for an anchor above and below it).
2. **Fold to < 600dp with the composer in the extra pane.** The composer becomes the full-screen top entry, same ViewModel; unfold restores the pane. Pinned in Task 6 journey + Task 3 strategy test (compact declines).
3. **A reply from the vertical video feed at 700dp** must be full screen, not a pane and not a dialog. Pinned in Task 3 test. (The media viewer is on the outer shell and never reaches this strategy; its replies stay full screen at every width.)
4. **Retarget to the same post already open.** `replaceTop` with an equal route is a no-op; no dialog. Pinned in Task 5 VM test.
5. **Process death with a pending retarget result.** The result is a JSON string (Bundle-safe) and is consumed exactly once after restore. Pinned in Task 4 by the encode/decode round-trip test and Task 5's consume-once entry wiring.

---

## bd mapping

| Task | bd child | Branch |
|---|---|---|
| 1 Spike | `nubecita-s3am.1` | `chore/nubecita-s3am.1-spike-extra-pane` (throwaway; never merged) |
| 2 Pane cap | `nubecita-s3am.2` | `feat/nubecita-s3am.2-three-panes-from-1200dp` |
| 3 Composer scene | `nubecita-s3am.3` | `feat/nubecita-s3am.3-reply-composer-extra-pane` |
| 4 Open-from-list | `nubecita-s3am.4` | `feat/nubecita-s3am.4-reply-from-list-closes-thread` |
| 5 Retarget | `nubecita-s3am.5` | `feat/nubecita-s3am.5-retarget-open-composer` |
| 6 Pane polish + journey | `nubecita-s3am.6` | `feat/nubecita-s3am.6-composer-pane-insets-focus` |
| 7 Reply highlight | `nubecita-s3am.7` | `feat/nubecita-s3am.7-highlight-reply-target` |
| 8 Tabletop feed + comments | `nubecita-zgtt` | `feat/nubecita-zgtt-tabletop-video-feed` |
| 9 Fold-bounds split | `nubecita-275s` | `fix/nubecita-275s-tabletop-split-fold-bounds` |

Tasks 2–7 stack in order. Tasks 8–9 are independent of 2–7 and may sit at the bottom of the stack.

---

### Task 1: Spike the extra pane on 1.3.0 (throwaway)

**Files:**
- Modify on the spike branch only: `ComposerNavigationModule.kt` (tag every `ComposerRoute` with `ListDetailSceneStrategy.extraPane()`), `MainShell.kt` directive (`maxHorizontalPartitions = 3` at ≥ 1200dp)
- Create (kept, committed on Task 3's branch): `docs/adaptive-layouts.md` § "Extra pane spike (1.3.0)"

**Interfaces:**
- Produces: the boolean `REPLY_PANE_FROM_LIST` used in Task 3. `true` only if every list-origin row of the spec 2.1 table renders list | composer on 1.3.0.

- [ ] **Step 1:** Build bench debug, install by serial on `Nubecita_Bench_Fold_4x3` (unfolded) and `Nubecita_Bench_Tablet` (landscape ≥ 1200dp).
- [ ] **Step 2:** For each spec 2.1 row with an "Opened from" in {thread, list}, record what renders. Specifically check the known suspect: Feed list → Reply with no thread open (`[Feed, Composer]`). Does it show feed | composer or placeholder | composer? Repeat on Search (its placeholder is a real pane).
- [ ] **Step 3:** Check `ActiveTabScopedSceneStrategy`: switch tabs with the composer pane open and back; the draft is intact.
- [ ] **Step 4:** Write the results table into `docs/adaptive-layouts.md` § "Extra pane spike (1.3.0)" and set `REPLY_PANE_FROM_LIST` accordingly. Delete the spike branch.

---

### Task 2: Pane cap — 2 below 1200dp, 3 from 1200dp

**Files:**
- Modify: `app/src/main/java/net/kikin/nubecita/shell/MainShell.kt` (`calculateListDetailDirective`, ~line 757; KDoc)
- Modify: `app/src/test/java/net/kikin/nubecita/shell/MainSceneStrategyTest.kt`
- Modify: `app/src/screenshotTest/java/net/kikin/nubecita/shell/MainShellListDetailScreenshotTest.kt` (add a 1280dp fixture)

**Interfaces:**
- Produces: `calculateListDetailDirective(adaptiveInfo)` returns `maxHorizontalPartitions` = 1 compact, 2 for 600–1199dp, 3 for ≥ 1200dp.

- [ ] **Step 1: Failing tests** (follow the file's existing `WindowAdaptiveInfo` construction):

```kotlin
@Test fun `directive allows two panes on an unfolded foldable`() =
    assertEquals(2, calculateListDetailDirective(info(widthDp = 880f)).maxHorizontalPartitions)
@Test fun `directive allows two panes just below 1200dp`() =
    assertEquals(2, calculateListDetailDirective(info(widthDp = 1199f)).maxHorizontalPartitions)
@Test fun `directive allows three panes from 1200dp`() =
    assertEquals(3, calculateListDetailDirective(info(widthDp = 1200f)).maxHorizontalPartitions)
```

- [ ] **Step 2: Run, verify the 1200dp test fails**: `./gradlew :app:testProductionDebugUnitTest --tests '*MainSceneStrategyTest*'`.
- [ ] **Step 3: Implement**: `maxHorizontalPartitions = if (widthClass.isWidthAtLeastBreakpoint(1200)) 3 else baseDirective.maxHorizontalPartitions.coerceAtMost(2)`. Reuse `LARGE_WINDOW_WIDTH` (convert to Int dp) rather than a new literal.
- [ ] **Step 4: Tests pass**; add the 1280dp list | detail screenshot fixture; regenerate `:app` screenshots locally and keep only that new image (`:app` baselines are not CI-validated; see memory).
- [ ] **Step 5: Journeys**: `tab_state_retention`, `pane_boundary_state_retention`, `search_second_pane` on `Nubecita_Bench_Fold_4x3` and `Nubecita_Bench_Tablet`.
- [ ] **Step 6: Commit** `feat(shell): allow a third pane on windows 1200dp and wider`

---

### Task 3: Reply/quote composer as the extra pane

**Files:**
- Create: `core/common/src/main/kotlin/net/kikin/nubecita/core/common/navigation/ListDetailRoles.kt` (+ test)
- Create: `core/common/src/main/kotlin/net/kikin/nubecita/core/common/navigation/ReplyPaneMetadata.kt`
- Modify: `feature/composer/impl/.../di/ComposerNavigationModule.kt` (`@MainShell` entry only; `@OuterShell` keeps `adaptiveDialog()`)
- Create: `feature/composer/impl/.../di/ComposerMetadata.kt` (+ test)
- Modify: `app/src/main/java/net/kikin/nubecita/shell/adaptive/AdaptiveDialogSceneStrategy.kt` and its test

**Interfaces:**
- Produces in `:core:common`:
  - `enum class ListDetailRole { List, Detail, Extra }` and `fun NavEntry<*>.listDetailRole(): ListDetailRole?` — identifies roles by comparing the entry's metadata against the key and value class produced by the public builders `ListDetailSceneStrategy.listPane()/detailPane()/extraPane()` (their key type is internal in 1.3.0, so probe, don't hard-code).
  - `object ReplyPaneKey : NavMetadataKey<Boolean>` and `fun replyPane(): Map<String, Any>` (mirrors `adaptiveDialog()`).
- Produces in `:feature:composer:impl`: `internal fun composerMetadata(route: ComposerRoute): Map<String, Any>` = `ListDetailSceneStrategy.extraPane() + replyPane()` when `replyToUri != null || quotePostUri != null`, else `adaptiveDialog()`.
- Produces in `:app`: `AdaptiveDialogSceneStrategy(windowSizeClass, replyPaneFromList: Boolean)`, claiming a top `ReplyPaneKey` entry at ≥ 840dp when the entry beneath has `listDetailRole() == null`, or `== ListDetailRole.List && !replyPaneFromList`. `rememberAdaptiveDialogSceneStrategy()` passes `REPLY_PANE_FROM_LIST` from Task 1.

- [ ] **Step 1: Failing tests**
  - `ListDetailRolesTest`: entries built with `listPane()`, `detailPane()`, `extraPane()`, `adaptiveDialog()` → `List`, `Detail`, `Extra`, `null`.
  - `ComposerMetadataTest`: reply → contains `ReplyPaneKey`, role Extra, no `AdaptiveDialogKey`; quote → same; reply+quote → same; new post / mention / shared text → `AdaptiveDialogKey`, no role.
  - `AdaptiveDialogSceneStrategyTest`:

```kotlin
@Test fun `reply above a thread is left to the list-detail strategy`()      // [List, Detail, Reply] at 880 → null
@Test fun `reply above the video feed is a dialog from 840dp`()             // [VideoFeed(untagged), Reply] at 880 → OverlayScene
@Test fun `reply above the video feed is full screen below 840dp`()         // [VideoFeed(untagged), Reply] at 700 → null
@Test fun `reply above a list is a dialog only when the pane from list is off`() // flag false → OverlayScene; true → null
@Test fun `reply at compact width declines`()                               // any stack at 400 → null
```

- [ ] **Step 2: Run, verify fail**: `./gradlew :core:common:testDebugUnitTest :feature:composer:impl:testProductionDebugUnitTest :app:testProductionDebugUnitTest` with `--tests` for the three classes (confirm flavoring by grep first).
- [ ] **Step 3: Implement.** Switch the `@MainShell` entry to `entry<ComposerRoute>(metadata = { route -> composerMetadata(route) })`. Extend the strategy's claim condition; keep the existing `AdaptiveDialogKey` path unchanged so the dialog-run coalescing tests still pass.
- [ ] **Step 4: Tests + lint** of `:core:common`, `:feature:composer:impl`, `:app` → PASS; the existing `AdaptiveDialogSceneStrategyTest` cases unchanged.
- [ ] **Step 5: Device check** on `Nubecita_Bench_Fold_4x3`: reply from a thread → thread | composer; on the tablet ≥ 1200dp → feed | thread | composer; reply from the video feed at 880dp → dialog; reply from the media viewer's comments at 880dp → full screen, as before this change (outer navigator).
- [ ] **Step 6: Commit** `feat(composer): open replies and quotes as a pane beside the thread`

---

### Task 4: Reply from a list closes an open thread first

**Files:**
- Modify: `core/common/src/main/kotlin/net/kikin/nubecita/core/common/navigation/MainShellNavState.kt`, `core/common/src/test/.../MainShellNavStateTest.kt`
- Create: `core/post-interactions-ui/src/main/kotlin/net/kikin/nubecita/core/postinteractions/ui/OpenReplyComposer.kt` (+ test)
- Modify: the list entries' reply/quote callbacks: `FeedNavigationModule.kt:111,114`, and the list entries in `:feature:profile:impl`, `:feature:search:impl`, `:feature:notifications:impl` that route reply/quote (find with `git grep -n "replyToUri = \|quotePostUri = " -- 'feature/*/impl/src/main'`). Thread (`PostDetailNavigationModule.kt:96,99`) uses the same helper with its own key as anchor. `PostInteractions.kt:318` (quote from the repost menu) gains an optional `anchor`.

**Interfaces:**
- Produces: `fun MainShellNavState.addAbove(anchor: NavKey, key: NavKey)` — on the active tab, removes every entry above the **last** occurrence of `anchor`, then pushes `key`, in one rebuild. If `anchor` is not on the active stack, behaves as `add(key)`.
- Produces in `:feature:composer:api` (string-only, no new dependency): `const val COMPOSER_RETARGET_RESULT = "composer.retarget"`, `fun ComposerRoute.encode(): String` and `fun decodeComposerRoute(json: String): ComposerRoute?` (kotlinx JSON; `null` on malformed). Tests in `ComposerRouteTest`: reply, quote and reply+quote round-trip; `decodeComposerRoute("{bad")` → `null`.
- Produces: `fun MainShellNavState.openReplyComposer(route: ComposerRoute, from: NavKey)`. If the active top is a `ComposerRoute`, `setResult(COMPOSER_RETARGET_RESULT, route.encode())` and push nothing (Task 5 consumes it). Otherwise, if any `ComposerRoute` sits above the last `from` on the active stack (a hidden composer that may hold a draft), plain `add(route)`: nothing is trimmed and Back walks to that composer. Otherwise `addAbove(from, route)`. Add a `:core:post-interactions-ui` dependency to any caller module that lacks it.
- Trade-off of the no-trim branch: below 1200dp the list that holds the post may not stay visible beside the new composer. Keeping a draft wins over keeping the list in view (spec anti-goal: never lose a half-written post).
- My call: a retarget replaces the open composer in place (`replaceTop`), so it does not also close a thread opened beside it. The close-thread-first rule applies when no composer is on top.

- [ ] **Step 1: Failing tests** (`MainShellNavStateTest`):
  - `[Feed, PostDetail]` + `addAbove(Feed, C)` → `[Feed, C]`
  - `[Feed]` + `addAbove(Feed, C)` → `[Feed, C]`
  - `[Feed, PostDetail(a), Profile, PostDetail(b)]` + `addAbove(PostDetail(b), C)` → `[…, PostDetail(b), C]`
  - anchor absent → plain `add`
  - `[Feed, X]` + `addAbove(Feed, X)` → `[Feed, X]` (single-top no-op preserved)
- `OpenReplyComposerTest`:
  - top is a composer → no push, result set (Task 5 key)
  - `[Feed, Thread, ComposerA, Profile]` + `openReplyComposer(B, from = Feed)` → `[Feed, Thread, ComposerA, Profile, B]` (anchor below the hidden composer: nothing trimmed, Review Focus 1)
  - `[Feed, Thread, ComposerA, Profile]` + `openReplyComposer(B, from = Profile)` → `[Feed, Thread, ComposerA, Profile, B]` (anchor above it)
  - `[Feed, Thread]` + `openReplyComposer(B, from = Feed)` → `[Feed, B]` (no composer above the anchor: the thread closes first)
- [ ] **Step 2: Run, verify fail.** **Step 3: Implement** both; replace the list/thread call sites with `navState.openReplyComposer(ComposerRoute(replyToUri = uri), from = route)`, where `route` is the entry's own key.
- [ ] **Step 4: Tests + lint** of every touched module → PASS.
- [ ] **Step 5: Device check**: thread open in the detail pane, tap Reply on a feed card in the list pane → thread closes, feed | composer (or the dialog when `REPLY_PANE_FROM_LIST` is false). Phone: replies behave as today.
- [ ] **Step 6: Commit** `feat(composer): close an open thread when replying from a list`

---

### Task 5: Retarget an open composer

**Files:**
- Modify: `ComposerContract.kt` (event, effect, state field), `ComposerViewModel.kt`, `ComposerScreen.kt`, `ComposerNavigationModule.kt`
- Modify: `feature/composer/impl/src/main/res/values{,-es-419,-pt-rBR}/strings.xml`
- Test: `ComposerViewModelTest.kt`, a screenshot fixture of the retarget prompt

**Interfaces:**
- Consumes: Task 4's `COMPOSER_RETARGET_RESULT`, `encode()` / `decodeComposerRoute`; `openReplyComposer` writes the result.
- Produces in `:feature:composer:impl`:
  - `ComposerEvent.RetargetRequested(route: ComposerRoute)`, `ComposerEvent.RetargetConfirmed`, `ComposerEvent.RetargetDismissed`
  - `ComposerState.pendingRetarget: ComposerRoute? = null`
  - `ComposerEffect.Retarget(route: ComposerRoute)`
  - VM rule: equal to the current route → ignore. Empty draft → emit `Retarget` at once. Otherwise set `pendingRetarget`. Confirm → emit `Retarget`, clear. Dismiss → clear.
  - "Empty draft" reuses `ComposerState.hasContentToLose(text)` from `internal/ComposerDraftContent.kt` (text, images, a picked or restored GIF, or a video), plus no quote added in-composer. Do not test `attachments` alone: it holds images only, and GIFs and videos live in `pickedGif` / `restoredLink` / `video`.
  - Entry: `LaunchedEffect` + `snapshotFlow { navState.peekResult(COMPOSER_RETARGET_RESULT) }`, `consumeResult` it, decode, send `RetargetRequested`. On `Retarget(route)` call `navState.replaceTop(route)`.
  - UI: `pendingRetarget != null` shows `ComposerDiscardDialog` with title `composer_retarget_title` ("Reply to a different post?"), actions `composer_retarget_confirm` ("Discard and reply") and `composer_retarget_keep` ("Keep writing"), with es-419 and pt-BR copy in the same commit.

- [ ] **Step 1: Failing tests**
  - `ComposerViewModelTest` (`runTest(ext.dispatcher)`, drive `textFieldState` with `Snapshot.sendApplyNotifications()` + `runCurrent()`):
    - empty composer + `RetargetRequested(B)` → effect `Retarget(B)`, `pendingRetarget == null`
    - text typed + `RetargetRequested(B)` → no effect, `pendingRetarget == B`
    - then `RetargetConfirmed` → `Retarget(B)`, cleared
    - then `RetargetDismissed` → no effect, cleared, text intact
    - `RetargetRequested(currentRoute)` → nothing (Review Focus 4)
    - image attached, no text → treated as content → prompt
    - GIF picked, no text → prompt
    - video attached, no text → prompt
- [ ] **Step 2: Run, verify fail**: `./gradlew :feature:composer:impl:testProductionDebugUnitTest --tests '*ComposerViewModelTest*'`.
- [ ] **Step 3: Implement** as specified; strings in all three locales.
- [ ] **Step 4: Tests + `:feature:composer:impl:lintProductionDebug`** → PASS; screenshot fixture of the prompt inside a 420dp pane (`inContainer = true`).
- [ ] **Step 5: Device check**: composer open with text, tap Reply on another post in the thread pane → prompt; Keep → text intact; Discard → composer now replies to the new post.
- [ ] **Step 6: Commit** `feat(composer): retarget an open reply composer to another post`

---

### Task 6: Composer pane insets, focus, closing, and the `composer_beside_thread` journey

**Files:**
- Modify: `ComposerScreen.kt` (Scaffold `contentWindowInsets`, bottom bar), the composer's focus-on-open effect
- Create: `app/src/journeysTest/composer_beside_thread.journey.xml`
- Test: screenshot fixtures of the composer in a 420dp pane with the IME shown and hidden (`:feature:composer:impl`), and of `[Feed, PostDetail, Composer]` at 880dp and 1280dp (`:app`)

**Interfaces:**
- Consumes: `composerInContainer` (Epic 1 Task 2), `shouldMoveFocusIntoNewPane` (Epic 1 Task 8).

- [ ] **Step 1: Insets.** Composer `Scaffold(contentWindowInsets = WindowInsets.safeDrawing.exclude(WindowInsets.ime))`, toolbar in `bottomBar` with `Modifier.navigationBarsPadding().imePadding()`, body `.padding(inner).consumeWindowInsets(inner)` (CLAUDE.md § Keyboard / IME insets). Verify on `Nubecita_Bench_Fold_4x3` and the tablet that the send toolbar sits directly on the keyboard, with no gap and no double lift, and that the thread pane beside it does not move.
- [ ] **Step 2: Focus.** Opening the pane requests focus in the text field and shows the IME (touch and keyboard alike: an editor that opens without a caret is the bug). Keyboard users: focus leaves the thread pane and lands in the field (shares Task 8's rule).
- [ ] **Step 3: Closing.** Send and cancel call `navState.removeLast()` (unchanged). Verify the thread or list re-expands with scroll kept, and predictive back on the composer pane closes only the composer.
- [ ] **Step 4: Screenshot fixtures** listed above; keep only new or changed images.
- [ ] **Step 5: Journey `composer_beside_thread`** on `Nubecita_Bench_Fold_4x3`, actions in order: reply from a thread (thread | composer); type text; fold → full-screen composer with text and cursor; unfold → pane again; tap an author in the adjacent pane, Back → draft intact; tap Reply on another post with the composer empty (retargets) and with text (prompt); send → pane closes, thread scroll kept; open a thread, then reply from the feed list (thread closes first); rotate with a draft. Then once on `Nubecita_Bench_Tablet` ≥ 1200dp for feed | thread | composer.
- [ ] **Step 6: Run the journey** plus `tab_state_retention`, `pane_boundary_state_retention`, `search_second_pane`, `composer`. One pass on a physical foldable when available.
- [ ] **Step 7: Commit** `feat(composer): keep the reply pane clear of the keyboard and focused on open`

---

### Task 7: Highlight the post being replied to

**Files:**
- Modify: `:feature:postdetail:impl` thread list item composition (the place that renders each `PostUi`), and the Feed list item host
- Test: postdetail screenshot fixture with one highlighted post

**Interfaces:**
- Produces: `fun MainShellNavState.replyTargetUri(): String?` in `:core:post-interactions-ui` — `(backStack.lastOrNull() as? ComposerRoute)?.replyToUri`. Snapshot-backed, so the adjacent pane recomposes when the composer opens or closes.
- The matching post's card gets a `surfaceContainerHigh` background (raised affordance role, `docs/design-system/surface-roles.md`). No new string.

- [ ] **Step 1: Failing test**: `replyTargetUri()` returns the uri for a top reply composer, `null` for a new-post composer, and `null` when the composer is not on top.
- [ ] **Step 2: Implement**; pass `isReplyTarget: Boolean` into the card host, compared by uri, with `remember` keyed on the uri so unrelated cards don't recompose.
- [ ] **Step 3:** Screenshot fixture; `:feature:postdetail:impl:lintDebug` (check flavoring); `FeedScrollBenchmark` shows no regression, or record that it was not run.
- [ ] **Step 4: Commit** `feat(postdetail): highlight the post being replied to beside the composer`

---

### Task 8: Tabletop for the vertical video feed and comments on the flat half (`nubecita-zgtt`)

**Files:**
- Modify: `:feature:videos:impl` feed page layout; `:feature:videoplayer:impl` `ui/VideoPlayerGrid.kt` (comments area)
- Modify: `app/src/journeysTest/video_player_tabletop.journey.xml`
- Test: grid-config unit tests, tabletop screenshot fixtures for both

**Interfaces:**
- Consumes: the flag-guarded posture helper and the named-area `Grid` pattern in `VideoPlayerGrid.kt` (reference impl, `docs/adaptive-layouts.md` § Foldable tabletop posture).
- Produces: `VideoFeedGridConfiguration { Flat, Tabletop }` with a pure `videoFeedGridConfiguration(isTabletop: Boolean)`; `VideoPlayerGridConfiguration.Tabletop` gains a `comments` area on the bottom half.

- [ ] **Step 1: Failing tests**: Tabletop puts `video` in the top row and `controls`/`comments` in the bottom; Flat matches today's layout.
- [ ] **Step 2: Implement** with one `Grid` per screen and the config picked from the posture `Boolean` passed down from the stateful screen. Never an `if/else` between two layout composables (that recreates the `PlayerSurface`).
- [ ] **Step 3: Screenshot fixtures** for both postures; tests + lint of both modules.
- [ ] **Step 4: Extend `video_player_tabletop`** with the vertical feed and opening comments in tabletop. Run it plus the phone video journeys and `xr_spatial_shell` (memory: video-player changes re-run phone + tabletop + XR).
- [ ] **Step 5: Commit** `feat(videos): tabletop layout for the video feed with comments on the flat half`

---

### Task 9: Drive the tabletop split from the fold bounds (`nubecita-275s`)

**Files:**
- Modify: `:feature:videoplayer:impl` `ui/VideoPlayerGrid.kt` (and the Task 8 feed grid)
- Create: `TabletopRows.kt` + test in `:feature:videoplayer:impl`

**Interfaces:**
- Produces: `internal data class TabletopRows(val top: Dp, val gap: Dp)` and `internal fun tabletopRows(gridTop: Dp, gridHeight: Dp, hingeTop: Dp, hingeBottom: Dp): TabletopRows?`. Both rows come from the part of the hinge that lies inside the grid: with `gridBottom = gridTop + gridHeight`, `clippedTop = hingeTop.coerceIn(gridTop, gridBottom)` and `clippedBottom = hingeBottom.coerceIn(clippedTop, gridBottom)`, then `top = clippedTop - gridTop` and `gap = clippedBottom - clippedTop`, so `top + gap` never exceeds `gridHeight`. Returns `null` when the hinge leaves no room on one side (`top == 0.dp` or `top + gap == gridHeight`): the hinge is outside the grid or only clips its edge, and the caller uses the 50/50 fallback.

- [ ] **Step 1: Failing tests**: centred hinge with no gap → `top = height/2`, gap 0; off-centre hinge in a freeform window → `top = hingeTop - gridTop`; physical-gap hinge → gap = hinge height; grid 100–300dp with hinge 290–310dp (overlaps the bottom edge) → `null`, and the same hinge on a 100–320dp grid → `top = 190`, `gap = 20`; hinge overlapping the top edge → `null`; hinge wholly above the grid → `null`; hinge wholly below → `null`; for every non-null result `top + gap < gridHeight`.
- [ ] **Step 2: Implement**: read `windowPosture.hingeList` (material3-adaptive), convert window → grid coordinates with `onGloballyPositioned`, feed `tabletopRows` into the Grid's row sizes. Fallback when no hinge is reported, or `tabletopRows` returns `null`: today's 50/50.
- [ ] **Step 3:** Tests + lint; re-run `video_player_tabletop` on `Nubecita_Bench_Fold_4x3` and the Resizable emulator in freeform.
- [ ] **Step 4: Commit** `fix(videoplayer): size the tabletop split from the fold bounds`

---

### Exit

- [ ] Every 2.1 table row checked on device (or noted as the dialog fallback per Task 1).
- [ ] Top of stack: `./gradlew :app:assembleDebug`, touched modules' lint, `compose-expert` review on `git diff origin/main...HEAD`, bench smoke on `Nubecita_Bench_Phone` and `Nubecita_Bench_Fold`, `FeedScrollBenchmark` no regression.
- [ ] `gh stack merge --squash --yes`; close children + epic; then submit the badge form (after both epics reach production).
