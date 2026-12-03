# Design

## Context

See proposal.md for motivation. The full design, including the approaches considered, lives in `docs/superpowers/specs/2026-12-02-large-screen-badge-and-foldable-differentiator-design.md`; the step-by-step plan is `docs/superpowers/plans/2026-12-02-badge-readiness.md`.

Today `AdaptiveDialogSceneStrategy` turns `adaptiveDialog()` routes into a 640dp full-height card from 600dp, which leaves 32dp of scrim on a 704dp foldable (`nubecita-2awr`). Five composer surfaces read the window size class at the same 600dp line. Keyboard and mouse input has never been checked against Play's test IDs, and no emulator in the team's set can show a desktop window or a 1:1 / 4:3 foldable.

## Goals / Non-Goals

**Goals:**
- Every Tier 3 and Tier 2 test ID has a recorded pass or n/a with evidence.
- Fixes land only for rows that fail; nothing speculative.
- Keyboard and mouse handling is inert on touch, so phone scrolling cost and behaviour are unchanged.

**Non-Goals:**
- Any change to list-detail pane behaviour (that is `foldable-reply-beside-thread`).

## Decisions

- **Audit before fixes.** Several expected gaps may already pass (Esc delivered as Back, the DM IME action, telephoto wheel zoom, M3 hover). Fix children are filed by the audit, one per failed row. Alternative: fix every hypothesised gap up front — rejected, it ships code for problems that may not exist.
- **840dp dialog cutoff.** Raise the gate to the Expanded lower bound rather than keep a narrower, shorter card at Medium. The user chose this on `nubecita-2awr`. Medium windows get the same full-screen route a phone gets, which is what the composer's pickers were already designed for.
- **Composer surfaces follow the container, not the window class.** A pure `composerInContainer(containerWidth, hostWidth)` decides sheet/alert vs in-card presentation, where `hostWidth` is the width `MainShell`'s inner `NavDisplay` gives a full-screen route, published as `LocalNavHostWidth`. Comparing with the window is wrong: the navigation rail stays visible on sub-routes from 600dp, so a full-screen composer on a 704dp window is about 624dp wide and would be misread as a container. Alternative: a flag provided by the dialog scene — rejected, the library's list-detail scene cannot provide one for the extra pane. This is also correct for the narrow extra pane the next change adds; a size-class check would wrongly pick full-window sheets for a 420dp pane on an 880dp window.
- **Keyboard logic as pure functions.** `chatComposerKeyAction` (which takes the field's IME-composition state, so confirming a composition never sends), `isExitKeyUp`, `scrollZoomFactor`, `shouldMoveFocusIntoNewPane` are JVM-tested; Compose wiring is a thin `onPreviewKeyEvent` / `pointerInput` adapter.
- **Focus moves only in keyboard input mode.** Keeps the `nubecita-uapw` fix (Search pill expanding on fold) intact.
- **Bench-only AVDs.** The two real-session AVDs never receive bench builds.

## Risks / Trade-offs

- [Desktop (Preview) AVD is Canary-only and may not run the bench build] → fall back to the Resizable emulator in desktop mode for resize rows, and record it in the audit.
- [Play may not accept a foldable screenshot type through the API] → document a manual Play Console upload.
- [Right-click handler on every post card costs recomposition] → attach it only when the host provides overflow actions, keyed on `Unit`; confirm with `FeedScrollBenchmark` if the audit touches `:designsystem`.
- [Raising the cutoff changes Edit Profile and Settings sub-routes on Medium windows too] → intended; re-run `tab_state_retention` and `pane_boundary_state_retention`.

## Migration Plan

Ships as one `gh stack` (epic `nubecita-3aa1`) with a single release. Rollback is reverting the stack's squash commit; no data migration.
