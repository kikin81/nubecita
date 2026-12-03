# Large Screen Badge readiness + foldable differentiator

Date: 2026-12-02 · Status: approved 2026-12-02 · bd epics nubecita-3aa1, nubecita-s3am

## Why

Google Play announced adaptive quality tiers on 2026-11-18
([blog](https://developer.android.com/blog/posts/google-play-adaptive-quality-standards),
[guidelines](https://developer.android.com/develop/adaptive-apps/quality-guidelines/adaptive-app-quality)):

- **Tier 3, Adaptive ready.** Required for foldables from **April 2027**. An app that misses it cannot publish updates. Foldable store screenshots become required at the same time.
- **Tier 2, Adaptive optimized.** The minimum for the **Google Play Large Screen Badge**, which comes with editorial spotlighting and merchandising. You apply with a form, and review takes 4–6 weeks.
- **Tier 1, Adaptive differentiated.** Per-device experiences. For foldables that means postures (tabletop, book), PiP, and multi-instance, each working both folded and unfolded.
- **August 2027.** Apps must target API 37, and the opt-outs for orientation and resizability go away.

Nubecita's layouts are already strong: list-detail panes, the adaptive dialog strategy, per-tab state retention proven by journeys, and tabletop in the video player. Its input story has never been tested against Play's checklist.

We want two things:
1. Pass Tier 2 so we can apply for the badge.
2. Ship one foldable feature that makes the app read as *differentiated*, not merely compliant.

## Goals

1. Meet every Tier 3 and Tier 2 guideline. Each one has a recorded check on an emulator or a device.
2. Add journeys that keep these checks repeatable. Today we have no desktop or keyboard journeys.
3. Have foldable store screenshots ready: 1:1 unfolded, 4:3 unfolded, and folded portrait.
4. **Reply beside the thread.** On an unfolded foldable or a tablet, the composer opens as a pane next to the thread or feed, not as a dialog over it.
5. Finish tabletop for video: the vertical video feed, and comments on the flat half.
6. Submit the badge form once both epics have shipped.

## Non-goals

- The Tier 1 desktop list: printing, file handlers, custom cursors, multi-instance, drag and drop, user-configurable layouts. Drag between panes was considered and deferred.
- Tier 1 pages for camera, stylus, TV, cars and games. They don't apply to Nubecita.
- XR. It already has its own epic. This one must not regress it (`xr_spatial_shell` journey).
- Getting a physical Googlebook.

## Anti-goals (failure even if it "works")

- A keyboard fix that changes touch behaviour or recomposition cost on the phone. 120 Hz scrolling is a hard requirement.
- A new hand-rolled layout path. Everything goes through Nav3 scene strategies (`docs/adaptive-layouts.md`).
- Losing a half-written post when the device folds, unfolds or rotates while the composer is open.
- Committing store screenshots to `main` before the feature they show is in production. Any push touching `fastlane/metadata/**/images/**` publishes to the global listing (`screenshots-upload.yaml`).

## Constraints

- **The Desktop emulator profile** ("Desktop › Desktop (Preview)") needs **Android Studio Canary**. Neither a Desktop AVD nor the 1:1 / 4:3 foldable AVDs exist locally yet.
- **Use bench-only AVDs.** The two real-session AVDs (`Pixel_10_Pro`, `Pixel_10_Pro_Fold`) never get bench builds. New AVDs for this work are bench-only, named `Nubecita_Bench_*`.
- **Gradle builds and installs must not interfere with other devices.** Build once, then `adb -s <serial> install -r` (see the prepare-release preflight). Wear emulators may be attached at the same time.
- **Nav3 adaptive is pinned at `material3-adaptive-navigation3` 1.3.0.** Nubecita uses `ListDetailSceneStrategy` with `listPane()` / `detailPane()` metadata, not `NavigableListDetailPaneScaffold`. Back and state retention come from Nav3 entries and the shell's decorators, not from a scaffold navigator.
- **New strings ship with es-419 and pt-BR translations in the same commit.**
- **Every UI change ships with previews and screenshot tests.** The keyboard and mouse behaviour also needs JVM or instrumented tests where the logic allows it.

## Approaches considered

### Reply beside the thread

| | Approach | Trade-off |
|---|---|---|
| **A (picked)** | The composer becomes the list-detail strategy's **extra pane** when opened as a reply or quote. | Mostly configuration on a strategy we already use. Unfolded: thread \| composer, or feed \| composer when replying from the feed. Expanded tablet: feed \| thread \| composer. Compact: full screen, as today. It can only pair with what is in the panes. |
| B | A custom "beside its origin" scene strategy. | Full control, but it would be a third bespoke strategy. Strategy-level state bugs have bitten before (`xqp7`, `bq29`). |
| C | Keep the dialog but make it a non-modal side sheet. | Cheapest, but the thread stays half covered. It isn't "read while you write". |

The user picked **A**.

### Landing

There will be **two epics, each its own `gh stack`**, not one stack of about 12 PRs held open for weeks:
1. **Badge readiness.** Tier 3 and Tier 2 compliance, journeys and screenshots. It carries the April 2027 deadline, so it lands first.
2. **Foldable differentiator.** Reply beside the thread, and tabletop video. It builds on the hardened baseline.

The badge form goes in after both are in production. The user picked this split.

## Epic 1: Badge readiness

### 1.1 Test bed (first child)

- Install Android Studio Canary.
- Create bench-only AVDs:
  - `Nubecita_Bench_Desktop` (Desktop (Preview))
  - `Nubecita_Bench_Fold_1x1` (Foldable, 1:1 inner display)
  - `Nubecita_Bench_Fold_4x3` (Foldable, 4:3 inner display)
  - `Nubecita_Bench_Tablet` (Medium Tablet), unless the existing tablet image serves
- Record the setup in `docs/adaptive-testing.md`: AVD names, system images, how to attach a host keyboard and mouse, and how to resize a desktop window.

### 1.2 Audit (second child, decides the rest)

Run every Tier 3 and Tier 2 test ID on the AVDs above. The list comes from the tier pages, using Play's test IDs (`T-Config_State`, `T-Keyboard_Exit`, …). Record pass / fail / n/a, with evidence, in a table in `docs/adaptive-testing.md`.

Several items may already pass, and grep can't tell:
- Esc is usually delivered as Back.
- The DM composer already sends on its IME action.
- telephoto 0.19 may handle pinch and scroll zoom.
- M3 components draw hover states.

Only the failures get fix children. The expected gaps below are hypotheses until the audit confirms them.

| Guideline | Expected gap | Likely fix area |
|---|---|---|
| Keyboard_Send | Hardware Enter may insert a newline in the multi-line DM field | `:feature:chats:impl` `ChatComposerRow`: Enter sends, Shift+Enter inserts a newline |
| Keyboard_Exit | Esc may not clear search, close the media viewer, or exit fullscreen video | Search, media viewer, video player |
| Context_Menus | Right-click does nothing | Post card: secondary click opens the existing overflow menu. Also the DM message row |
| Content_Zoom | Ctrl+scroll in the media viewer | `:feature:mediaviewer:impl` |
| Hover_States | Custom clickable elements without indication (inline actions, chips, avatars) | `:designsystem` components |
| Keyboard_Navigation | Focus doesn't enter a newly opened pane (`nubecita-5j0u`). Tab order through post cards is untested | Shell / list-detail |
| Drawable_Focus | Custom drawables with no focus ring | `:designsystem` |
| Touch_Targets | Small icon buttons below 48dp | `:designsystem` |
| UI_Secondary_Elements | The dialog card nearly fills mid-width windows (`nubecita-2awr`) | Decided, see 1.2a |
| Config_Changes / Config_Combinations | Desktop minimize, maximize and freeform resize are untested. Resize then rotate, and rotate then fold, are untested | Verify only, unless the audit shows a failure |
| Multi-Resume | Video keeps playing when the window loses focus in multi-window | Verify only |

### 1.2a Dialog cutoff to 840dp (`nubecita-2awr`, decided, lands early)

- Raise `AdaptiveDialogSceneStrategy`'s gate from 600dp to the Expanded lower bound, **840dp**. Medium windows (600–840dp) then open `adaptiveDialog()` routes full-screen: new posts and Edit Profile.
- Move the composer's own 600dp checks to the same rule in the same change:
  - `ComposerDiscardDialog`
  - `draftsOpenAsPage`
  - the Audience, Language and Klipy pickers

  Where a check is really about the space the composer has (it will also live in a narrow extra pane in epic 2), base it on the **pane or container width**, not the window size class. Compare that width with the width the shell gives a full-screen route, not with the window: the navigation rail stays visible on sub-routes from 600dp, so a full-screen composer in a 704dp window is about 624dp wide.
- Update `docs/adaptive-layouts.md` and the adaptive section of CLAUDE.md.
- Re-run `tab_state_retention` and `pane_boundary_state_retention`.
- This doesn't depend on the audit. It can land right after 1.1.

### 1.3 Journeys (`app/src/journeysTest/`)

- `desktop_keyboard_mouse`: Tab and arrow navigation, Enter sends a DM, Esc in each surface, right-click overflow, Ctrl+scroll zoom, hover on post actions, and freeform resize keeping scroll and text.
- `config_combinations`: resize then rotate then fold then unfold, with a draft open, a scroll position and playing video, on the 1:1 and 4:3 foldables.
- Run the existing `tab_state_retention`, `pane_boundary_state_retention` and `search_second_pane` journeys on the new foldable AVDs, without editing them.

### 1.4 Foldable screenshots

- Capture these on the bench flavor and frame them like the existing marketing set:
  - 1:1 unfolded
  - 4:3 unfolded
  - 10:16 folded portrait
- Check whether `supply` / the Play API accepts a foldable image type. Today's metadata has only `phoneScreenshots`, `tenInchScreenshots` and `wearScreenshots`. If not, upload by hand in Play Console and document that.
- Keep the images uncommitted, or on an unmerged branch, until they go out with the production promote (prepare-release step 3).

### 1.5 Exit criterion

- Every Tier 3 and Tier 2 row in the audit table is pass or n/a.
- The new journeys pass.
- The screenshots are ready.

## Epic 2: Foldable differentiator

### 2.1 Reply beside the thread

**Behaviour**

An unfolded foldable is **Expanded** in this codebase (roughly 840–900dp; see the `MainShell.kt` directive KDoc). The pane split is decided by width, not by size class:

| Window width | Opened from | Shows |
|---|---|---|
| < 600dp (folded phone) | anywhere | Full-screen composer (today) |
| 600dp – < 1200dp (Medium, unfolded foldable, small tablet) | a thread (PostDetail in the detail pane) | thread \| composer (**at most two panes**) |
| 600dp – < 1200dp | the feed, a profile, search or notifications (a list entry) | that list \| composer. If a thread is open in the detail pane, it is **closed first** so the list holding the post you're replying to stays visible |
| ≥ 1200dp (large tablet, landscape) | a thread | feed \| thread \| composer |
| ≥ 1200dp | a list entry | same rule as above: close an open thread first, then list \| composer |
| < 840dp | the new-post FAB, Ctrl+N, or with no reply/quote target | Full-screen composer (decision on `nubecita-2awr`, see 1.2a) |
| ≥ 840dp | the new-post FAB, Ctrl+N, or with no reply/quote target | Adaptive dialog card |
| any | the vertical video feed | As for a new post: full screen below 840dp, dialog from 840dp up. It isn't a list entry. *My call.* |
| Outer shell (fullscreen video player, media viewer) | anywhere | Unchanged (outer-shell composer entry): full screen at every width. The outer `NavDisplay` has no adaptive-dialog strategy, and adding one is out of scope. |

**Pane count.** The list-detail directive today copies `maxHorizontalPartitions` from `calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth`. Cap it at **2 below 1200dp and allow 3 from 1200dp up**. That directive is shared by every list-detail tab, so re-run `tab_state_retention`, `pane_boundary_state_retention` and `search_second_pane` after the change, and add a screenshot fixture at ≥ 1200dp.

**Using the pane beside an open composer** (decided):
- *Tapping a post, author, or link in the adjacent pane* navigates normally. The new screen goes on top of the stack and the composer is hidden but stays on the stack with its draft. Back returns to it, text and cursor intact.
- *Tapping Reply or Quote on another post* while the composer is open:
  - if the open composer is **empty** (no text, images, GIF or video), retarget it to the new post silently;
  - if it **has content**, show the existing discard prompt (`ComposerDiscardDialog`): discard and retarget, or keep the current draft.
- *Replying from a list while a thread is open* closes the thread first (table above). Exception: if a composer is hidden in the part of the stack that would be closed (the user opened a profile from the thread while writing), nothing is closed and the new composer opens on top, so that draft is not lost.

**Shape**

- Reply and quote composer entries carry `ListDetailSceneStrategy.extraPane()` metadata. A new post keeps `adaptiveDialog()`.
- The overlay strategy runs first today, so the reply and quote entry must **not** also be claimed by `AdaptiveDialogSceneStrategy`.
- **Builder's call, with one constraint:** decide how a route chooses its scene, for example a separate `ComposerReplyRoute` key versus metadata computed per route. Callers keep a single `navState.add(...)` at every width (the adaptive-layout convention).
- **Draft continuity.** The `ComposerViewModel` and the editor's `TextFieldState` must survive:
  - pane → full screen on fold
  - full screen → pane on unfold
  - pane → dialog, if the window shrinks to a width where the extra pane doesn't fit

  Entry-scoped ViewModels already survive scene changes. Prove it with a journey: type, fold, unfold, and the text and cursor are intact.
- **Insets.** In the extra pane the IME spans the whole window, but the composer occupies only the right pane. The composer's bottom toolbar (send, attachments, counter) must clear the keyboard. Apply `imePadding` within the pane per the "Keyboard / IME insets inside MainShell" rules in CLAUDE.md (the `bottomBar` owns the IME). Verify no double padding with the shell's insets, on the unfolded foldable and on a tablet.
- **Closing.** Send or cancel pops the composer. The thread or list re-expands, and its scroll position is kept. Predictive back on the composer pane closes only the composer.
- **Focus.** Opening the pane moves keyboard focus into the text field. This shares a fix with `nubecita-5j0u`.
- **Reply target.** Highlight the post being replied to in the adjacent pane, if it's visible. *My call, not decided by the user: include it if it's cheap, otherwise leave it as a follow-up.*

### 2.2 Tabletop for video (fold in the existing issues)

- `nubecita-zgtt`: tabletop for the vertical video feed, with comments on the flat half in the fullscreen player.
- `nubecita-275s`: drive the tabletop split from the fold bounds instead of a 50/50 split.
- Follow `docs/adaptive-layouts.md` § Foldable tabletop posture: a single `Grid`, a config picked from the flag-guarded posture helper, and the posture passed down as a `Boolean`.

### 2.3 Journeys

- `composer_beside_thread`, on an unfolded foldable:
  - reply from a thread, and from the feed with a thread open (the thread closes first)
  - fold and unfold with text typed
  - tap an author in the adjacent pane, then Back: the draft is intact
  - Reply on another post with an empty composer (it retargets) and with text typed (the discard prompt appears)
  - send, and confirm the pane closes and the thread's scroll is kept
  - repeat once on a ≥ 1200dp tablet for the three-pane row
- Extend `video_player_tabletop` with the feed and the comments.
- Per memory, video-player changes re-run the phone and tabletop journeys, XR included.

## Verification

- **Unit tests** for any pure decision logic:
  - which scene a composer entry gets
  - key handling, e.g. an Enter/Shift+Enter mapper
- **Screenshot tests** for new pane layouts (reply pane, tabletop feed) at the foldable and tablet sizes. Triage baselines per CLAUDE.md.
- **Journeys** above on the bench AVDs. For epic 2, one pass on a physical foldable when available. The user's earlier preference is a real device over an emulator.
- **Bench smoke** before merging each stack. Benchmarks: `FeedScrollBenchmark` must not regress, as a guard on the 120 Hz requirement.
- **`compose-expert` review** on the cumulative stack diff, per CLAUDE.md.

## Left to the builder

- How the composer route picks its scene (see 2.1).
- The exact AVD system images.
- The order of fix children after the audit.
- Whether right-click on a DM message row is worth it, or only on post cards.

## Open risks

- **The Desktop (Preview) AVD is Canary-only and may be unstable.** If it can't run the bench build, fall back to the Resizable emulator in desktop mode for audit rows that need resizing, and note it.
- **Extra-pane behaviour in `material3-adaptive-navigation3` 1.3.0 is unexercised here.** It may have quirks with `ActiveTabScopedSceneStrategy`. Spike it first in epic 2 and check each row of the 2.1 table.
  - **Known suspect:** a reply from a list pushes `[List, Composer(extra)]` with no detail entry. Every list entry sets a `detailPlaceholder`, and Search's is a real pane. The library may then show *placeholder | composer* instead of *list | composer*.
  - **Decided fallback:** if the list-origin rows fail on 1.3.0, those replies keep the new-post behaviour (full screen below 840dp, dialog from 840dp). Only replies from a thread get the pane. **Do not bump the adaptive library in this epic**: it touches every list-detail tab and the state-retention journeys. If a bump would fix it, file that as its own issue.
- **Play may not accept foldable screenshots through the API yet** (see 1.4).
