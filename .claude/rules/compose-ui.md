---
paths:
  - "designsystem/src/{main,screenshotTest}/**/*.kt"
  - "feature/*/impl/src/main/**/{ui,pane,internal,steps}/**/*.kt"
  - "feature/*/impl/src/main/**/*{Screen,Content,Dialog,Sheet,Pane,Host,Overlay,Section}*.kt"
  - "app/src/main/**/shell/**/*.kt"
  - "app/src/main/**/{MainActivity,MinimumTopInset}.kt"
---

# Compose UI

## Surface tokens

Pick the token by depth role. Full contract, including accent pairing: `docs/design-system/surface-roles.md`.

| Role | Token | Examples |
|---|---|---|
| Screen canvas | `surface` | `Scaffold` and modal roots, full-screen routes, timeline posts |
| Item card / notice | `surfaceContainer` | settings cards, chat rows, blocked and not-found post cards |
| Recessed inset | `surfaceContainerLow` | anything nested in a post or card: quoted posts, link embeds, unavailable-record chips |
| Raised affordance | `surfaceContainerHigh` | message bubbles, day separators, `NubecitaListGroup` segments |
| Strong fill | `surfaceContainerHighest` | thumbnail placeholders, shimmer, counter track |
| Reserved, don't use | `surfaceDim`, `surfaceBright`, `surfaceContainerLowest` | |

- Every `Scaffold` sets `containerColor = MaterialTheme.colorScheme.surface`. Use `surface`, not `background`.
- Tonal elevation only on windowed surfaces (dialogs, sheets). In-layout depth comes from the token.

## Previews

- Full screens: `@PreviewNubecitaScreenPreviews` (phone, foldable, tablet × light, dark).
- Screens, dialogs and panes in fixtures: `NubecitaCanvasPreviewTheme { … }`.
- Components: `@PreviewWrapper(NubecitaComponentPreview::class)`.
- Bare `NubecitaTheme` only for a fixture without a Surface ancestor, with a comment saying why.

## Insets and the keyboard

`MainActivity` declares `windowSoftInputMode="adjustResize"` on the `<activity>` (the attribute is ignored on `<application>`), so the keyboard is a plain inset. A sub-route has no bottom bar under it outside tabletop posture and gets system insets directly.

- An input pinned to the bottom goes in the `Scaffold`'s `bottomBar`, with `Modifier.navigationBarsPadding().imePadding()`. The bar is the only layer that handles the IME.
- That `Scaffold` uses `contentWindowInsets = WindowInsets.safeDrawing.exclude(WindowInsets.ime)`. Not `systemBars`, which drops the display cutout.
- The body applies `.padding(innerPadding).consumeWindowInsets(innerPadding)`.
- `Scaffold` hands its content one `PaddingValues` object and changes the values in it, so `remember(innerPadding) { … }` keeps the first frame's insets forever. Add to it with `innerPadding + PaddingValues(…)`, which reads the values when they are used.
- Don't add per-element IME corrections such as `min(ime, navBar)` padding; they compensated for the IME being applied at the wrong layer.
- Outer-shell screens (Login, Onboarding) have no navigation suite and use `WindowInsets.safeDrawing` or `safeDrawingPadding()`.
- `applyMinimumTopInset()` already gives windows without a status bar a 12dp top inset. Use the standard top insets and never add your own floor.
- Reference: `ChatScreenContent` in `:feature:chats:impl`.

## Foldables

- Text, fields, buttons and dialogs stay off the hinge in tabletop and book posture: `NubecitaAlertDialog`; `Modifier.dialogOffHinge(…)` on the card in a `BasicAlertDialog` or a plain `Dialog`; `OffHingePopupPositionProvider` for popups; `insetsOffHinge()` in the `contentWindowInsets` of a form. The `adaptiveDialog()` and `adaptiveSheet()` cards, `NubecitaModalBottomSheet`, the list-detail panes and routes without a pane already do it. A sheet with a text field passes `sheetInsetsOffHinge(hasTextField = true)`.
- A screen with a real tabletop layout uses one `Grid` whose config changes, never `if (tabletop) A() else B()`, which recreates the `PlayerSurface`. Read posture with `isTabletopPosture()` in the stateful screen and pass a `Boolean` down. Calling `mediaQuery` directly throws unless its flag was set at startup, and `HiltTestApplication` doesn't set it.
- Reference: `ui/VideoPlayerGrid.kt` in `:feature:videoplayer:impl`. Details: `docs/adaptive-layouts.md`.

## Hardware keyboard and mouse

Requirements are in `openspec/specs/adaptive-input/spec.md`; helpers are in `:core:common` `input/` and `:designsystem` `input/`.

- Each window has its own key dispatch and needs its own `EscapeKeyGoesBack()`. `MainActivity`, `NubecitaModalBottomSheet` and the `adaptiveDialog()` / `adaptiveSheet()` scenes already call it.
- Multi-line fields take `Modifier.tabMovesFocus()`, or Tab types a tab character and traps focus.
- Player screens use `Modifier.mediaKeyShortcuts`, which consumes every dedicated media key event so none reaches another app.
