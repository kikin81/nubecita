# Design

## Context

See proposal.md for motivation. Full design and approaches: `docs/superpowers/specs/2026-12-02-large-screen-badge-and-foldable-differentiator-design.md` § Epic 2; step plan: `docs/superpowers/plans/2026-12-02-foldable-differentiator.md`.

`MainShell` renders its inner `NavDisplay` with `AdaptiveDialogSceneStrategy` (overlay, first), then `ListDetailSceneStrategy` from `material3-adaptive-navigation3` 1.3.0. Every `ComposerRoute` carries `adaptiveDialog()` metadata. The list-detail directive copies `maxHorizontalPartitions` from `calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth`. Nav3 1.2.2 offers `entry<K>(metadata = (K) -> Map)`, so metadata can depend on the route.

## Goals / Non-Goals

**Goals:**
- Reuse the list-detail strategy's extra pane rather than a new strategy.
- One width-agnostic call at every reply/quote push site.

**Non-Goals:**
- A library bump, or a bespoke "beside its origin" scene strategy.

## Decisions

- **Extra pane via per-route metadata (approach A).** Reply/quote routes get `ListDetailSceneStrategy.extraPane()` plus a `replyPane()` marker; new posts keep `adaptiveDialog()`. Alternatives: a custom strategy (B) adds a third bespoke strategy, and strategy-level state bugs have bitten before (`xqp7`, `bq29`); a non-modal side sheet (C) still half-covers the thread.
- **One `ComposerRoute`, metadata from a function.** `composerMetadata(route)` avoids a second NavKey and keeps every push site unchanged. Alternative: a `ComposerReplyRoute` key — rejected, it touches every caller and the outer shell for no behavioural gain.
- **Origins that are not list-detail entries get the dialog.** `AdaptiveDialogSceneStrategy` claims a top `replyPane()` entry at ≥ 840dp when the entry beneath has no list-detail role (the vertical video feed). The media viewer and the fullscreen video player are on the outer shell, whose `NavDisplay` has no scene strategies, so their replies keep the outer-shell composer entry, full-screen at every width; giving the outer shell a dialog strategy is out of scope. Roles are detected by probing the public `listPane()/detailPane()/extraPane()` builders, since 1.3.0 keeps the key type internal.
- **Pane cap in the directive.** 2 below 1200dp, 3 from 1200dp, reusing `LARGE_WINDOW_WIDTH`.
- **Close-thread-first through the nav state.** `MainShellNavState.addAbove(anchor, key)` trims the active stack above the list entry, then pushes; list entries call `openReplyComposer(route, from = ownKey)`. Width-agnostic: on a phone the list is only tappable when it is on top, so the trim is a no-op. `openReplyComposer` skips the trim and pushes with a plain `add` when a `ComposerRoute` sits above the anchor (`[Feed, Thread, ComposerA, Profile]`, Reply on a Feed card), so a hidden draft is never dropped; the cost is that the list may not stay beside the new composer below 1200dp.
- **Retarget through nav-state results, not an event bus.** `openReplyComposer` writes the encoded route under `COMPOSER_RETARGET_RESULT` when a composer is on top; the composer entry observes, consumes once, and the VM decides (empty → `replaceTop`; content → prompt). Emptiness reuses `hasContentToLose`, which counts a GIF or a video as well as text and images. JSON string keeps it Bundle-safe across process death. A retarget replaces the composer in place and does not also close a thread beside it.
- **Composer surfaces use `composerInContainer`** from `large-screen-badge-readiness`, so the narrow pane gets in-pane pickers.
- **Highlight from the back stack.** The adjacent pane reads `(backStack.lastOrNull() as? ComposerRoute)?.replyToUri`; snapshot-backed, so no extra state.
- **Tabletop** follows the existing `VideoPlayerGrid` pattern: one `Grid` per screen, config chosen from the posture `Boolean`; the split comes from a pure `tabletopRows(gridTop, gridHeight, hingeTop, hingeBottom)`, computed from the part of the hinge inside the grid so the rows never exceed it, and `null` (50/50 fallback) when the hinge does not cross the grid's interior.

## Risks / Trade-offs

- [1.3.0 may render placeholder | composer for a list-origin reply (`[List, Composer]` with no detail entry)] → spike first; if it fails, `REPLY_PANE_FROM_LIST = false` and list-origin replies keep the dialog. Only thread-origin replies get the pane.
- [The directive is shared by every list-detail tab] → re-run `tab_state_retention`, `pane_boundary_state_retention`, `search_second_pane`; add a ≥ 1200dp screenshot fixture.
- [IME spans the whole window while the composer is one pane] → the composer's `bottomBar` owns the IME per CLAUDE.md; verify on foldable and tablet.
- [A hidden composer (user navigated in the adjacent pane) plus another Reply pushes a second composer] → accepted; Back returns to the first with its draft.
- [Highlight recomposes cards] → compare by uri with `remember` keyed on it; `FeedScrollBenchmark` must not regress.

## Migration Plan

One `gh stack` (epic `nubecita-s3am`), merged after `large-screen-badge-readiness`. Rollback: revert the squash commit. No data migration.
