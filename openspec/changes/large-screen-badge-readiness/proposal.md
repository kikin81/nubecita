# Proposal

## Why

People using Nubecita on a foldable, tablet or desktop window with a keyboard and mouse hit gaps a phone user never sees: Enter may not send a DM, Esc may not leave a screen, right-click does nothing, and dialogs nearly fill mid-width windows. Google Play now grades these (Adaptive quality tiers, announced 2026-11-18): Tier 3 becomes mandatory for foldables in April 2027, and Tier 2 is the bar for the Large Screen Badge. Design: `docs/superpowers/specs/2026-12-02-large-screen-badge-and-foldable-differentiator-design.md`.

## What Changes

- Adaptive dialogs (new post, Edit Profile, Settings sub-routes, Appearance) open as a centered dialog only from **840dp**; windows from 600dp to under 840dp get the full-screen route. **BREAKING** for the documented Medium-width dialog behaviour.
- The composer's own surfaces (discard prompt, drafts list, audience / language / GIF pickers) choose their presentation by whether the composer is a full-screen route or sits in a dialog card or pane, not by window size class.
- Hardware keyboard and mouse: Enter sends a DM and Shift+Enter adds a line; Esc exits search, the media viewer and fullscreen video one level at a time; right-click on a post opens its overflow menu; Ctrl+mouse wheel zooms images; focus moves into a newly shown pane in keyboard mode; custom controls show hover and focus states and meet 48dp targets. Each lands only where the audit finds a failure.
- A test bed of bench-only emulators (desktop, 1:1 and 4:3 foldables, tablet), a recorded audit of every Tier 3 and Tier 2 test ID, two new journeys (`desktop_keyboard_mouse`, `config_combinations`) and foldable store screenshots.

## Non-goals

- Tier 1 desktop features (printing, file handlers, custom cursors, multi-instance, drag and drop).
- Camera, stylus, TV, car and game pages of the guidelines; XR (own epic; must not regress `xr_spatial_shell`).
- Reply-beside-the-thread and tabletop video (change `foldable-reply-beside-thread`).
- A physical Googlebook.

## Capabilities

### New Capabilities
- `adaptive-input`: how the app responds to a hardware keyboard and mouse — send, exit, context menu, zoom, focus movement, hover/focus indication and touch target size.

### Modified Capabilities
- `feature-composer`: the adaptive-container and discard-confirmation requirements move from window size class (600dp) to the 840dp dialog cutoff and to "is the composer a full-screen route"; the language-picker, entry-registration and drafts requirements follow.
- `app-theme-selection`: the Appearance screen is a dialog only from 840dp.

## Impact

- `:app` (`AdaptiveDialogSceneStrategy`, `MainActivity` key dispatch, `MainShell` detail-pane focus), `:feature:composer:impl`, `:feature:chats:impl`, `:feature:mediaviewer:impl`, `:feature:search:impl`, `:feature:videoplayer:impl`, `:designsystem` (`PostCard`, components flagged by the audit), `:core:common` (input helper).
- Docs: `docs/adaptive-testing.md` (new), `docs/adaptive-layouts.md`, `CLAUDE.md` adaptive section.
- No new dependencies. No deviation from the MVI / Compose / Hilt / Room / Coil baseline.
- bd epic `nubecita-3aa1` (one `gh stack`).
