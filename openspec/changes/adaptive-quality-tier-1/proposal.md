# Proposal: Earn Play's large-screen badge at Tier 1 (Adaptive differentiated)

Tracking: epic `nubecita-96l4` (children `nubecita-96l4.1` Tier 2 sign-off, `.2` Foldables, `.3` Desktop, `.4` audit and badge request).

## Why

Google Play badges apps that meet the [adaptive app quality guidelines](https://developer.android.com/docs/quality-guidelines/adaptive-app-quality): Tier 2 (Adaptive optimized) qualifies for the large-screen badge, and Tier 1 (Adaptive differentiated) marks apps made for large screens. Nubecita already runs on foldables, tablets, desktop windows and Android XR, and the December 2026 audit (`nubecita-3aa1`, `docs/adaptive-testing.md`) brought every Tier 3 and Tier 2 test to a pass. A recheck on 2026-12-21 found two more Tier 2 gaps, now fixed in #1435 (sign-in focus) and #1436 (right-click menu at the pointer).

Tier 1 is a different kind of bar. It is not one checklist: an app chooses the *experiences* that fit it (Desktop, Foldables, Stylus, Camera and Audio, Cars, TV, XR, Games, Widgets) and meets that experience's guidelines, on top of all of Tier 2 and Tier 3. Until now every check meant re-reading Google's pages. This change keeps the requirements, their status in Nubecita and the plan in the repo.

## What Changes

- **A local requirements index** (design.md, "Requirements index"): every guideline and test ID for Tiers 3, 2 and the chosen Tier 1 experiences, with its source URL, a one-line summary, Nubecita's status and the bd issue that owns it. `scripts/fetch-adaptive-quality-guidelines.sh` pulls the full pages through the Android CLI (`android docs fetch`) into the gitignored `docs/references/adaptive-app-quality/` when the original wording is needed.
- **Tier 2 sign-off** (`nubecita-96l4.1`): visible focus on the last three controls without it, a refreshed `desktop_keyboard_mouse` journey, a full Tier 2/3 regression, and the badge request.
- **Tier 1 Foldables experience** (`nubecita-96l4.2`): tabletop placement for Login and dialogs, book posture, a full picture-in-picture pass (PiP is free; verify every posture, orientation and window size), multiple windows, and links and attachments in an adjacent window.
- **Tier 1 Desktop experience** (`nubecita-96l4.3`): scrollbars, hover parity, desktop menus, panel reconfiguration, fullscreen from a window, keyboard shortcut parity, text selection, pointer icons, drag and drop, and an applicability review of the guidelines that may not apply to a social client.
- **Tier 1 audit and badge request** (`nubecita-96l4.4`).

## Capabilities

### New Capabilities
- `adaptive-quality`: the quality bar Nubecita holds itself to on large screens, foldables and desktop windows, stated as testable requirements mapped to Play's guideline IDs.

## Non-Goals

- The Stylus, Camera and Audio, Cars, TV and Games experiences: Nubecita has no drawing surface, camera, car or TV app. Stylus *basics* (Tier 3) stay covered.
- Widgets and XR as Tier 1 experiences in this change. Both ship already and both have their own checklists; they are candidates for a follow-up once Desktop and Foldables pass (design.md, "Other experiences").
- Re-auditing Tier 3 from scratch: its tests passed in `nubecita-3aa1` and are re-run as part of the Tier 2 regression.

## Impact

- `:app` (MainActivity launch mode and manifest, `MainShell` pane directive, PiP bridge, window launching), `:designsystem` (focus rings, menus, tooltips, scrollbars, pointer icons, selection, drag and drop), `:feature:login:impl`, `:feature:videoplayer:impl`, `:feature:composer:impl`, `:feature:chats:impl`, `:core:billing` (if PiP's Pro gate changes).
- Journeys in `app/src/journeysTest/` grow new steps; `docs/adaptive-testing.md` records every result.
- Play listing screenshots for 1:1 and 4:3 unfolded, folded and tablet.
