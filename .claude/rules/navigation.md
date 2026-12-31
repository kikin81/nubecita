---
paths:
  - "app/src/main/**/{shell,navigation,window}/**"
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

## Several windows

- `MainActivity` is the main window. It is `singleTask` and gets every incoming intent: sign-in redirect, notifications, shares, links. `WindowActivity` is an extra window, opened with `LocalAppWindowOpener.current`, which is null where a new window isn't offered.
- The manifest's `PROPERTY_SUPPORTS_MULTI_INSTANCE_SYSTEM_UI` lets Recents restore two windows of the app side by side. It asks the left activity, so it is on the application; on one activity the pair fails when the other is on the left. It also brings the desktop's "New Window" button, which starts `MainActivity` with `FLAG_ACTIVITY_MULTIPLE_TASK`: `onNewIntent` opens a `WindowActivity` and puts its own window back where it was.
- Anything that belongs to one window is `@ActivityRetainedScoped` and reached through `WindowEntryPoint`: the outer `Navigator`, the link router, the visible screen. A `@Singleton` for it would move both windows at once.
- What a window opens on is in its intent's data, not its extras: after an app update the system reopens the windows without extras. A route needs a name in `WindowRoute.screens`, which never changes afterwards.
- The windows share one video player, and the last `PlayerSurface` to attach gets the picture: when it leaves, nobody gets the picture back. `WindowPlayback` decides which window may play, so a feed held back under a full-screen video must stay held back until that closes.
- A link that leaves the app is launched with `intent.openBesideApp(context)` (`:core:common`), which opens it on the other side when the app shares the screen. The sign-in browser is the exception: it has to come back to its own window. In XR Full Space the system says multi-window too, but there a task of its own closes the app's panels.
- `MediaViewerRoute` is the one window route of the outer shell: `MainShell` hands it to the outer `Navigator`. Another outer route needs the same.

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
