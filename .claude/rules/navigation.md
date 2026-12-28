---
paths:
  - "app/src/main/**/{shell,navigation}/**"
  - "app/src/main/**/Navigation.kt"
  - "core/common/src/main/**/navigation/**"
  - "feature/*/api/src/**"
  - "feature/*/impl/src/main/**/di/**"
  - "feature/*/impl/src/main/**/*Screen.kt"
---

# Navigation

`docs/adaptive-layouts.md` is the full contract, with the reasons and reference implementations. Read it before changing a scene strategy, `MainShell` or `MainShellNavState`. These are the rules that get broken.

## Two shells

- The **outer** `NavDisplay` (`app/…/Navigation.kt`) hosts Splash, Login, Onboarding, the main shell, and full-screen routes shown over it (media viewer, video player).
- The **inner** one, in `MainShell`, hosts the five tabs (`TopLevelDestinations`: Feed, Search, Chats, Notifications, You) and their sub-routes.
- Every `@Provides @IntoSet EntryProviderInstaller` carries exactly one of `@OuterShell` or `@MainShell`; an unqualified one is silently dropped by both. A route reachable from both (`PaywallRoute`) has one provider per shell.
- A route on the outer stack can't reach `LocalMainShellNavState`; push with `LocalAppNavigator`.

## Guests

- A `NavKey` is private unless it implements `GuestAccessible`. Read it through `isGuestAccessible`, never an `is` check. A new route also needs a row in `GuestAccessibilityTest`.
- An account action a guest taps goes through `LocalSignInLauncher.current.request(action, trigger)`, which opens Login over the current screen and finishes the action afterwards.
- Treat someone as a guest only once the session state is resolved (`SignedOut`), never while it is `Loading`.
- Requirements: `openspec/specs/guest-browsing/spec.md`.

## Adaptive presentation

The push site is always a plain `navState.add(route)`. Metadata on the `entry` picks the container; no per-feature launcher, overlay state or `Dialog` host.

- `adaptiveDialog()`: a full screen below 840dp, a centered 640dp card from 840dp.
- `adaptiveSheet()`: a short card over the screen it came from: a bottom sheet below 840dp, a centered card from 840dp. Never full-screen. The entry draws only the body, wraps its height, does not scroll itself, and keeps state in `rememberSaveable` or a ViewModel. To go elsewhere it pops itself first (`removeLast()`, then `add`).
- A list entry is tagged with `nubecitaListPane(detailPlaceholder = …)`, not the library's `listPane`, whose placeholder can't be read back: the Full Space workspace needs it. A test fixture may use either.
- In `MainShell`'s `sceneStrategies`, overlay strategies come before the Full Space workspace, which comes before the list-detail one.
- A route that is both a tab and a sub-route (`Profile`) needs instance-dependent pane metadata (`profilePaneMetadata`), or opening it from a detail pane replaces the list.
- A picker or dialog opened inside a screen chooses sheet or in-card popup with `isNarrowerThanNavHost(own, LocalNavHostWidth.current)`, measuring `own` with `onSizeChanged`, kept in pixels and converted with `LocalDensity` during composition so a density change is picked up. Not the window size class (the rail makes a full-screen route narrower than the window) and not `BoxWithConstraints` (it runs a frame ahead and the overlay flips during a resize).

`navigationSuiteLayoutType` (`shell/ShellNavigationLayout.kt`) decides between bar, rail and no navigation; its KDoc lists every case.

## Entry state

A screen keeps its ViewModels and saved state for as long as it is on its tab's stack, across tab switches, folds and rotation.

- Feed `NavDisplay(entries = …)` from `MainShellNavState.rememberDecoratedEntries`, not from the flattened `backStack`: entries of off-screen tabs would be cleared.
- Never wrap the inner `NavDisplay` or its decorators in a `key(…)` on window size. It clears every ViewModel store.
- Sub-routes get their `contentKey` from `scopedEntries`; tab roots keep their registered key.
- A `nubecitaListPane(detailPlaceholder = …)` slot is composed outside the list entry. `hiltViewModel()` there lives as long as the logged-in shell, but `rememberSaveable` is lost whenever a detail covers the slot, so keep its state in the ViewModel (reference: `:feature:search:impl` `pane/SearchPane.kt`).

## Tab re-tap

`LocalTabReTapSignal` fires when the active tab is tapped again. Collect it in the screen composable with `collectLatest`, never in a ViewModel: scroll state belongs to Compose.

After touching the shell, nav state or a scene strategy, run the journeys listed in `.claude/rules/journeys.md`.
