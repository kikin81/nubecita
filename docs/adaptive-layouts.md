# Adaptive layouts: phone full-screen / tablet dialog

> One screen, two presentations, **one route**. The canonical "this is
> full-screen on a phone but a modal on a tablet" pattern is a **Navigation 3
> scene strategy** + a metadata tag — not a per-feature launcher/overlay.

## The principle

Don't think in terms of a "phone layout" and a separate "tablet layout" wired by
hand. Following the Google I/O 2026 adaptive-layouts direction (and the
`/navigation-3` + `/adaptive` Claude CLI skills), a destination declares **how it
wants to be presented**, and a shared **`SceneStrategy`** decides the container
per window size. `MainShell`'s inner `NavDisplay` already does this for
list-detail (`ListDetailSceneStrategy`); the dialog case is the same mechanism.

There is **no** built-in Compose/M3 component that flips full-screen↔dialog on
width (verified against `material3.adaptive`, the canonical layouts, and
`BasicAlertDialog`). Google's own guidance is "branch on the window size class
and reuse the content," which is exactly what a scene strategy centralizes —
once, for every feature.

## The opt-in (all a feature does)

Tag the route's `entry` with `adaptiveDialog()` (module `:core:common`, package
`net.kikin.nubecita.core.common.navigation` —
`core/common/src/main/kotlin/.../navigation/AdaptiveDialogMetadata.kt`):

```kotlin
import net.kikin.nubecita.core.common.navigation.adaptiveDialog

entry<EditProfile>(metadata = adaptiveDialog()) { route ->
    // the ordinary, full-screen-capable screen — unchanged
    val vm = hiltViewModel<EditProfileViewModel, EditProfileViewModel.Factory>(
        creationCallback = { it.create(route) },
    )
    EditProfileScreen(viewModel = vm, onNavigateBack = { navState.removeLast() })
}
```

The push site stays a plain `navState.add(EditProfile(...))` at **every** width.
That's it — no launcher, no overlay state, no `CompositionLocal`, no Dialog host,
and the screen/ViewModel stay feature-`internal`.

## How it works

`AdaptiveDialogSceneStrategy` (module `:app` —
`app/src/main/java/net/kikin/nubecita/shell/adaptive/AdaptiveDialogSceneStrategy.kt`)
is a width-gated `OverlayScene` strategy:

- **Compact and Medium (`< 840dp`)** → `calculateScene` returns `null`, so the
  entry falls through to the default single-pane scene = **full-screen**. From
  600dp `MainShell` keeps the navigation rail beside sub-routes, so a 600–840dp
  window (a foldable's inner screen) has too little room left for a 640dp card
  over a scrim; the full-screen route uses that width better.
- **Expanded (`>= 840dp`)** → if the entry carries the `adaptiveDialog()`
  metadata, it renders inside a `Dialog` (`usePlatformDefaultWidth = false`,
  `decorFitsSystemWindows = false`) with a manual scrim + a centered **640dp**
  `Surface` card. Because it's an `OverlayScene`, the **previous destination
  stays composed underneath** (`overlaidEntries`) — so a screen behind the
  dialog keeps its state and observers alive (e.g. the profile re-fetches via its
  `ownProfileUpdates` signal while the editor is open).

It's wired into `MainShell` first in the strategy list (overlay strategies must
precede non-overlay ones):

```kotlin
val dialogStrategy = rememberAdaptiveDialogSceneStrategy<NavKey>()
NavDisplay(
    sceneStrategies = listOf(dialogStrategy, listDetailStrategy), // overlay FIRST
    // …
)
```

The strategy is a near-verbatim clone of navigation3's built-in
`DialogSceneStrategy` (which always dialogs) plus an Expanded width gate, with
the scrim/card chrome the built-in lacks.

## Do / don't

- **Do**: add `metadata = adaptiveDialog()` to the route's `entry`.
- **Don't**: hand-roll a per-feature `FooLauncherState` + `rememberFooLauncher` +
  `FooOverlay` + `FooOverlayState` + `LocalFooLauncher` + `MainShell` wiring. That
  was ~10 files per surface and is the exact thing this convention replaces.
- **Don't**: special-case the route in a generic `onNavigateTo`/`navState.add`;
  the strategy handles presentation, so the push stays generic.

## Where things live

| Piece | Module | File |
|---|---|---|
| `adaptiveDialog()` + `AdaptiveDialogKey` (pure metadata opt-in feature modules reference) | `:core:common` | `core/common/src/main/kotlin/net/kikin/nubecita/core/common/navigation/AdaptiveDialogMetadata.kt` |
| `AdaptiveDialogSceneStrategy` / `AdaptiveDialogScene` / `rememberAdaptiveDialogSceneStrategy` (the `OverlayScene` + width gate + Dialog chrome) | `:app` | `app/src/main/java/net/kikin/nubecita/shell/adaptive/AdaptiveDialogSceneStrategy.kt` |
| `MainShell` `sceneStrategies` wiring (registers the strategy on the inner `NavDisplay`) | `:app` | `app/src/main/java/net/kikin/nubecita/shell/MainShell.kt` |
| `LocalNavHostWidth` + `isNarrowerThanNavHost` (the width a full-screen route gets: the window minus the rail, and the rule against it) | `:core:common` | `core/common/src/main/kotlin/net/kikin/nubecita/core/common/navigation/LocalNavHostWidth.kt` |
| `NavHostWidthProvider` (measures the inner `NavDisplay`'s area and provides `LocalNavHostWidth`) | `:app` | `app/src/main/java/net/kikin/nubecita/shell/adaptive/NavHostWidthProvider.kt` |
| Reference opt-in (one metadata tag) | `:feature:profile:impl` | `.../feature/profile/impl/di/EditProfileNavigationModule.kt` |
| `adaptiveSheet()` + `AdaptiveSheetKey` (the opt-in for a card over the screen) | `:core:common` | `core/common/src/main/kotlin/net/kikin/nubecita/core/common/navigation/AdaptiveSheetMetadata.kt` |
| `AdaptiveSheetSceneStrategy` / `AdaptiveSheetScene` / `rememberAdaptiveSheetSceneStrategy` (sheet below 840dp, dialog card from 840dp, once-only dismissal) | `:app` | `app/src/main/java/net/kikin/nubecita/shell/adaptive/AdaptiveSheetSceneStrategy.kt` |
| `signInOverlay()` + `SignInOverlaySceneStrategy` (the outer `NavDisplay`'s overlay for `Login` over a guest's shell: full screen below 600dp, a card over a scrim from 600dp, drawn in-window by `SignInOverlayFrame` in `:designsystem`) | `:core:common` / `:app` | `core/common/.../navigation/SignInOverlayMetadata.kt`, `app/src/main/java/net/kikin/nubecita/shell/adaptive/SignInOverlaySceneStrategy.kt` |

## A card over the screen: sheet on a phone, dialog on a tablet (`adaptiveSheet()`)

`adaptiveDialog()` is for a full screen that becomes a dialog on a tablet. A
short card that belongs to the screen behind it (the live card opened from a live
avatar) is never full-screen. It is its own route, tagged `adaptiveSheet()`:

```kotlin
entry<LiveNow>(metadata = adaptiveSheet()) { route -> /* the card's body only */ }
```

`AdaptiveSheetSceneStrategy` draws the entry over the rest of the back stack: in
a modal bottom sheet while the window is narrower than 840dp, in a centered card
(at most 560dp wide) from 840dp. The line is the same one `adaptiveDialog()`
uses (`presentsAdaptiveOverlayAsDialog`). The push is a plain `navState.add(route)`
and closing the sheet or dialog pops the route.

The entry's content:

- draws the body only: no sheet, dialog, scrim or drag handle of its own;
- starts flush with the top of what it is given and adds no top padding: the
  sheet's drag handle sits above it, and the card adds 24dp of its own. Side and
  bottom padding are the entry's;
- wraps its height and has no vertical scroll of its own: the sheet and the card
  both scroll it when it is taller than the window, so a `LazyColumn` or a
  `verticalScroll` inside would be measured with no height limit;
- keeps state that must survive an unfold in `rememberSaveable` or a ViewModel.
  On a resize across 840dp the one scene swaps the window it draws in and the
  content is composed again there; plain `remember` state is lost;
- pops itself before it pushes anything else. A button that leads to another
  screen (the live card's "Open profile" and "Report") calls
  `navState.removeLast()` and then `navState.add(target)`, so Back from that
  screen returns to where the card was opened, not to the card.

Reference implementation: `LiveNowNavigationModule` (the tagged entry) and
`LiveNowScreen` (the pop-then-push) in `:feature:livenow:impl`. The
`live_status` journey walks it on a device.

What the strategy guarantees, and `AdaptiveSheetSceneDismissTest` /
`AdaptiveSheetSceneResizeTest` pin on a device:

- **Every way of closing pops the route once.** Back, predictive back, a scrim
  tap, a swipe down and Esc all end in one function that calls `onBack` the first
  time only. A Compose `Dialog` reports every Back it gets until it is recomposed
  away, and a hidden sheet reports a scrim tap again until it has left
  composition; without the guard the second report pops the screen underneath.
- **Navigating away from inside the card is not a dismissal.** A button that
  removes the route (or replaces it) just changes the back stack. The scene
  slides the sheet out and leaves, and nothing it is told meanwhile pops anything.
- **The screen underneath stays composed** the whole time, as under
  `adaptiveDialog()`.

Why the scene reads the width when it draws instead of being told at creation:
`NavDisplay` keeps the first scene object it received for a key and ignores later
ones with the same key, so a "sheet or dialog" flag fixed in the constructor
would never change on an unfold. The strategy takes the window size class as a
function for that reason, and `rememberAdaptiveSheetSceneStrategy` keeps one
strategy for the life of the shell.

## Dialogs and pickers inside a screen

The scene strategy sizes a **route**. A confirmation or a picker opened from
inside a screen is not a route, so it sizes itself. The rules:

- **Decide "full-screen or in a card" from the container, not the window.**
  A screen measures its own width with `onSizeChanged` (in pixels, converted
  with `LocalDensity` during composition) and reads `LocalNavHostWidth`; it is
  in a container when `isNarrowerThanNavHost(own, host)` (the composer's
  `composerInContainer`). Measure it with `onSizeChanged`, never
  `BoxWithConstraints`: the shell measures the host that way, so both widths
  then come from the same layout pass. `BoxWithConstraints` sees a new size a
  frame before `onSizeChanged` reports the host's, so while a window shrinks a
  full-screen route reads as narrower than its host and its overlays flip
  between sheet and popup. The window size class is the wrong test: from 600dp
  the rail stays beside sub-routes, so a full-screen route on a 704dp window is
  about 624dp wide, and the dialog card only appears from 840dp.
  `LocalNavHostWidth` is `Dp.Unspecified` outside `MainShell` (the outer shell,
  previews), which counts as full-screen.

- **At most one layer above a route.** A route shown as the adaptive dialog is
  already a floating card; a card on that card, with a third on top, reads as a
  pile. Only a full-screen surface should carry more than one.
- **A list that has actions of its own takes the card over** inside the dialog card:
  it replaces the route's content inside the same card, with a top bar and a
  way back, and adds no layer. Full-screen it is a `ModalBottomSheet` over the
  route. Compose Material 3 has no side sheet; don't hand-build one
  to sit beside a 640dp card.
- **Confirm a row's destructive action in the row.** The row turns into the
  question and its two answers. The words take the space the buttons leave and
  wrap, because the Spanish and Portuguese labels are wider.
- **A sheet whose height changes while open skips its half-open state**
  (`rememberModalBottomSheetState(skipPartiallyExpanded = true)`); otherwise it
  ignores the first back press after the change.
- **A confirmation dialog is as wide as its content**, never narrower than
  280dp or wider than 560dp (M3's dialog bounds), at every window width. Don't
  give its action row `fillMaxWidth`: a row that fills its width makes the card
  take the widest size it is allowed.
- **A simple picker** (one choice, no actions of its own) is a
  `ModalBottomSheet` over a full-screen route and a centered card capped at
  480dp inside the dialog card.
- **Inside the dialog card, a layer over it is a `Popup`, not a
  second `Dialog`** (a second `Dialog` paints a second scrim). A `Popup` hands
  its content the whole window and paints no scrim, so the card carries its own
  width bounds and its own shadow.
- **Screenshot fixtures render the card without passing a width.** A fixture
  that narrows the card itself can't see the card stretching.

Reference implementations in `:feature:composer:impl`: `internal/DraftsPicker.kt`
(a list that takes the card over, with in-row confirmation),
`internal/ComposerDiscardDialog.kt` (confirmation dialog) and
`internal/AudiencePicker.kt` (simple picker).

## List-detail pane scoping (`ListDetailSceneStrategy`)

The same inner `NavDisplay` also hosts the tablet/foldable **list-detail** panes
(Feed/Search/Chats lists with a detail pane). Two rules keep panes spatially
sane on Medium/Expanded; both are mechanical and need no per-feature code beyond
the metadata tag:

1. **Panes are scoped to the active tab's segment.** `MainShellNavState.backStack`
   concatenates the start tab's full stack with the active tab's stack (so
   system/predictive back can "exit through home"). Handing that whole
   concatenation to Material3's `ListDetailSceneStrategy` made a tab switch render
   the *previous* tab's detail next to the *new* tab's list (e.g. `Chats list |
   Feed's PostDetail`), because the strategy picks the last detail entry across
   **all** tabs. `ActiveTabScopedSceneStrategy` wraps the list-detail strategy and
   slices the entries to the active tab's segment — found by **key-matching** the
   active tab's root (`MainShellNavState.topLevelKey`) inside the entries actually
   passed, not an absolute index, so it's immune to the size skew between
   `backStack` and the synthetic `previousEntries` NavDisplay hands the strategy
   during predictive back — before delegating. The sliced-off entries stay in the
   back stack and keep serving back. (nubecita-xqp7 / nubecita-s1f3.)

2. **A sub-route opened from a detail pane stacks in the detail pane** — it must
   not re-anchor the list. The trap: a route that is *also* a top-level tab (e.g.
   `Profile`) carries `nubecitaListPane()` metadata, so pushing it from a detail pane
   re-anchored the list to it, evicting the list you were browsing. Fix: give such
   a route **instance-dependent** metadata via the `entry(metadata = { key -> … })`
   DSL form — `Profile(handle = null)` (the tab root) is
   `nubecitaListPane()`, while
   `Profile(handle = "…")` (an author sub-route) is `detailPane()` so it stacks in
   the detail pane and the list stays put. See `profilePaneMetadata`.

**In Android XR Full Space** the same tags drive two panels in space instead of two panes.
`SpatialWorkspaceSceneStrategy` comes before the list-detail strategy: it puts the active tab's list
entry in a panel of its own and the newest entry above it (or the list's placeholder) in the main
panel, and applies both rules above. A route with no pane tag (Settings, the composer) takes the
main panel as well. A feature needs nothing beyond `nubecitaListPane()` / `detailPane()`.

> **North star (not yet built):** the Nav3 three-pane "push" — the list pane
> slides out and detail + the new pane slide in side-by-side — is the eventual
> ideal for "open a profile from a post". v1 keeps the list in place and swaps the
> detail-pane content (the MVP above). Tracked with the list-detail epic.

Where the list-detail pieces live:

| Piece | Module | File |
|---|---|---|
| `ActiveTabScopedSceneStrategy` (active-tab slice wrapper) | `:app` | `app/src/main/java/net/kikin/nubecita/shell/adaptive/ActiveTabScopedSceneStrategy.kt` |
| `topLevelKey` (the active tab the wrapper key-matches on) | `:core:common` | `core/common/.../navigation/MainShellNavState.kt` |
| `profilePaneMetadata` (instance-dependent list/detail role) | `:feature:profile:impl` | `.../feature/profile/impl/di/ProfileNavigationModule.kt` |

## Readable width in a wide pane

A detail pane takes whatever the list leaves, which on a desktop window is more than
1,300dp. Text that wide is hard to follow, so posts stay in a centred column of
`MaterialTheme.sizing.readableWidth` (600dp, about 65 characters of body text).

- `PostCard`, `FocusPostCard` and the rows drawn beside them already do it. A list of them
  needs nothing.
- A new row that lines up with posts puts `Modifier.readableWidth(MaterialTheme.sizing.readableWidth)`
  after its click target and before its padding and thread line. What comes before the
  modifier (a background, a click target with its press, hover and focus fill) spans the pane.
- Don't cap the list: the empty sides must scroll too, for a mouse wheel over them.
- A form or a whole screen uses `Modifier.widthIn(max = MaterialTheme.sizing.readableWidth)`.

## Entry state retention

Every entry on the inner `NavDisplay` keeps its ViewModels and `rememberSaveable`
state for as long as it is on its tab's stack — across tab switches, fold /
unfold and rotation, and (for saved state) process death. Three rules make that
hold; breaking any of them brings back a bug the `nubecita-owmt` epic fixed:

1. **Decorate every tab's stack, not the displayed one.** Navigation 3 clears an
   entry's `ViewModelStore` and saved state once its key leaves the list being
   decorated. `MainShellNavState.backStack` only holds the start tab's stack plus
   the active tab's, so decorating it wiped a tab each time the user left it.
   `MainShell` therefore passes `NavDisplay(entries = …)` the result of
   `MainShellNavState.rememberDecoratedEntries`, which runs
   `rememberDecoratedNavEntries` once per tab (the Navigation 3
   multiple-back-stacks recipe shape).
2. **Never wrap the `NavDisplay` or its decorators in a `key(...)` on window
   size.** The ViewModel decorator clears all of its stores when it leaves
   composition, so re-keying on the pane count rebuilt every screen on each fold.
   `MainActivity` handles size changes via `configChanges`, so state simply
   carries across the one-pane ↔ two-pane crossing.
3. **Sub-routes get a scoped `contentKey`.** Navigation 3 treats entries with the
   same `contentKey` as one piece of content. `scopedEntries` (in
   `MainShellNavState.kt`) re-keys every sub-route by tab and by occurrence, so
   the same post open on two tabs, or twice on one, is two screens. Tab roots
   keep their registered key — `ActiveTabScopedSceneStrategy` matches on it.

The expected behaviour is written down as android-cli journeys:
`app/src/journeysTest/tab_state_retention.journey.xml` and
`pane_boundary_state_retention.journey.xml`. Run both on a foldable after
touching `MainShell`, `MainShellNavState` or a scene strategy.
`MainShellEntryStateRetentionTest` (`:app` androidTest) covers rules 1 and 3 by
reading entry state, not stack keys.

## Foldable tabletop posture (`Grid` + `mediaQuery`)

Scene strategies answer "which screens are on screen". Posture is a different
question: one screen, the same children, a different geometry. When a foldable
is half-opened with the hinge horizontal, the fullscreen video player puts the
video on the upright half and the controls on the flat half. It does that
without a second layout composable.

**The pattern** (`:feature:videoplayer:impl`, `ui/VideoPlayerGrid.kt`):

- One `Grid` with named areas. The children are tagged once with
  `Modifier.gridItem(areaId = ...)`; only the `GridConfigurationScope.() -> Unit`
  that maps area ids to cells changes. Flat maps both areas to one cell (the
  controller overlays the player by declaration order); tabletop maps them to
  two `0.5f` rows.
- `Grid` reads its config in the **measure** pass, so a fold is a relayout, not
  a recomposition. An `if (tabletop) A() else B()` branch would dispose and
  recreate the `PlayerSurface`; this never does. Verified on device: same
  SurfaceFlinger layer, no activity lifecycle events, position keeps advancing.
- Posture comes from `mediaQuery { windowPosture.isTabletop }`,
  read **in composition** by the stateful screen (`isTabletopPosture()`, in
  `:designsystem` `adaptive/TabletopPosture.kt`) and
  passed down as a `Boolean`. Never call `mediaQuery` inside the
  `Grid(config = { ... })` block, and keep it out of stateless `*Content`
  composables so previews and screenshot fixtures need no `LocalUiMediaScope`.

**Rules that are easy to get wrong:**

1. **The flag.** `LocalUiMediaScope` only exists when
   `ComposeUiFlags.isMediaQueryIntegrationEnabled` is set before the first
   composition (`NubecitaApplication.onCreate`). Reading it otherwise throws.
   Instrumented tests boot `HiltTestApplication`, which does not set it, so any
   `mediaQuery` call reachable from a journey must be guarded on the flag
   (`isTabletopPosture()` is; tabletop simply never activates there).
2. **The grid spans the whole window.** Its 50/50 split only lands on the fold
   if nothing pads it unevenly. Take the host `Scaffold`'s `innerPadding` as a
   `contentPadding` parameter and apply it per area (the edge on the fold gets
   none), rather than `Modifier.padding(innerPadding)` on the grid. Padding the
   grid moved the split 12dp off the fold on a Pixel Fold.
3. **Aspect-fit under loose constraints.** `fillMaxSize().aspectRatio(r)` only
   ever fits the width and overflows a cell that is wider than the content, and
   a half-height row always is. In tabletop the player uses `aspectRatio(r)`
   alone. Flat posture deliberately keeps the old chain so phones are untouched;
   its crop in wide windows is tracked as `nubecita-b8ke`.

4. **Controls get their own stacked config.** A half-height panel is too short
   for edge-pinned bands that share one cell, so `VideoPlayerChrome` is a nested
   grid: one cell when overlaid, three rows when `stacked`.
5. **Pin what would auto-hide.** Controls that fade out over content have
   nothing to uncover when they own half the screen.

**Known limit:** the split assumes the fold is the window's horizontal midline.
That holds for a fullscreen or side-by-side window, not for a freeform window
that the fold crosses off-center (`nubecita-275s`).

### Keeping other screens off the hinge

Screens that are not built for a half-folded device still must not put text,
fields, buttons or dialogs on the fold (Play `Foldables_Postures`): neither the
horizontal one of tabletop posture nor the vertical one of a device held like a
book. The tools in `:designsystem` `adaptive/OffHinge.kt` cover both. They read the
hinge from material3-adaptive (`currentWindowAdaptiveInfoV2().windowPosture`), not
`mediaQuery`, so they need no startup flag. Each takes the half above a horizontal
hinge or to the right of a vertical one, and the other half when that one is too
small:

- **`NubecitaAlertDialog`** (`component/`): use it instead of M3 `AlertDialog`
  everywhere on the phone app. Same parameters. On a half-folded device it moves
  the dialog window to the middle of its half, keeps it narrow enough to fit
  beside a vertical hinge, and moves it back if the device flattens while it is
  open. For a `BasicAlertDialog`, put
  `Modifier.dialogOffHinge(dialogHingeGeometry())` on the card inside it, with
  `dialogHingeGeometry()` read outside the dialog (reference:
  `ComposerDiscardDialog`).
- **`OffHingePopupPositionProvider(separatingHingeBounds())`** for a `Popup`
  that would otherwise use `alignment = Alignment.Center`. A popup that fills
  the window and centres a card in it pads with `insetsOffHinge()` instead
  (`ComposerPickerPopup`), and the card's content has to scroll: half an unfolded
  Pixel Fold is about 400dp tall.
- **`insetsOffHinge()`** for a full screen with a form or other short body: add it
  to the `Scaffold`'s `contentWindowInsets` with `union`, as Login does.
- **`NubecitaModalBottomSheet`** keeps to the flat half in tabletop and to the right
  page of a book by itself, so its content has to scroll. A sheet with a text field
  passes `hingeInsets = sheetInsetsOffHinge(hasTextField = true)`: the keyboard lies
  on the flat half and would hide it, so it may cross the fold in tabletop.
- **A plain `Dialog`** puts `Modifier.dialogOffHinge(dialogHingeGeometry())` on its
  surface, with `contentScrolls = true` when the content is a list (the emoji picker,
  the translation languages), which also keeps it low enough for half a window. A
  picker that needs a whole page fills one side instead (`CustomRangeDialog`).

The `adaptiveDialog()` and `adaptiveSheet()` cards do this themselves from
840dp: their scenes pad the dialog window with `insetsOffHinge()`, so in tabletop
the card is the upright half (the right page of a book), and it takes the whole height again when the device
is flattened. The insets are consumed, so a keyboard that lies on the flat half
doesn't shrink the card a second time. Read `insetsOffHinge()` outside the
`Dialog`: the dialog's own window knows nothing about the hinge. Below 840dp these
routes are ordinary full screens. The sign-in card over a guest's
browsing (`SignInOverlayFrame`) does the same from 600dp.

### Book posture: the panes meet at the fold

With a separating vertical hinge the list and detail panes split at the fold, not at
the user's divider (`panesSplitAtHinge` in `MainShell.kt`). `ThreePaneScaffold` obeys
its `PaneExpansionState` before the directive's `excludedBounds`, so the shell hands
it a second state that has no position, and no drag handle. The user's divider
position stays in the first state and returns when the device is flattened. This
works for a scene that is already on screen because the scene strategy is rebuilt with
the new state. A fold less than 300dp from an edge of the window (freeform, split
screen) is ignored.

A route without a pane role (Bookmarks, Feeds, a new chat, the paywall) takes the left
page, next to the rail: `rememberOnePageNavEntryDecorator` pads it. A new route gets
this for free; give it list-detail metadata if it should use both pages.

Journey: `app/src/journeysTest/foldable_postures.journey.xml`, for both postures.

### The tabletop video journey

Journey: `app/src/journeysTest/video_player_tabletop.journey.xml`, driven on a
foldable emulator by `scripts/tabletop-video-journey.sh` (posture via
`adb emu posture 2|3`), which asserts the bounds against the fold, the playback
position and the surface identity.

## Versioning note

`Grid` is stable as of **Compose 1.13**; `mediaQuery` is still experimental there
(`ExperimentalMediaQueryApi`, plus the `ComposeUiFlags` opt-in above). 1.13 also replaced
`UiMediaScope.Posture` with `UiMediaScope.WindowPosture`, a list of folds with `isTabletop` /
`isFlat`. On a Compose BOM bump, re-check `VideoPlayerGrid.kt` against the in-artifact
`Grid.kt` / `MediaQuery.kt`, drop the opt-in and the flag once they are no longer needed,
and re-run the tabletop journey.


Built against **`androidx.navigation3` `1.2.1`** and
**`androidx.compose.material3.adaptive` `1.3.0`** (`nav3Core` /
`nav3AdaptiveMaterial3` in `gradle/libs.versions.toml`). When bumping either,
re-check the custom scenes against the in-artifact
`androidx/navigation3/scene/DialogScene.kt` and `SceneStrategySamples.kt`
(authoritative source for the exact signatures) rather than the docs, and re-run
the two journeys above.

## References

- Claude CLI skills: `/navigation-3` (nav3 scenes recipes — **Dialog**,
  **BottomSheet** `OverlayScene`, list-detail) and `/adaptive` (M3 adaptive,
  Navigation 3 Scenes).
- [nav3-recipes](https://github.com/android/nav3-recipes) — `dialog/`,
  `bottomsheet/BottomSheetSceneStrategy.kt` (the `OverlayScene` template),
  `scenes/listdetail/` (width-gated strategy).
- [Navigation 3 — custom layouts with Scenes](https://developer.android.com/guide/navigation/navigation-3/scenes)

## Migration

Done. The composer was the last surface on the hand-rolled
launcher/overlay/`CompositionLocal` pattern; it moved to `adaptiveDialog()` in
**`nubecita-11st`**. New adaptive surfaces mirror the scene-strategy approach.
