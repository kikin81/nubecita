---
paths:
  - "designsystem/src/*/kotlin/**/spatial/**"
  - "designsystem/src/*/kotlin/**/SpatialScaffold*.kt"
  - "app/src/*/java/**/shell/**"
  - "feature/videoplayer/impl/src/main/**"
  - "feature/mediaviewer/impl/src/main/**"
  - "feature/videos/impl/src/main/**"
---

# Android XR

- Read XR state with `rememberSpatialSessionEnvironment()`: `isXr` is true in Home Space and Full Space, `isSpatialUiEnabled` only in Full Space, where Orbiters exist. Don't query `LocalSpatialCapabilities` directly.
- Previews and screenshot tests fake XR with `LocalSpatialSessionEnvironment`. They can't render a `Subspace` or an `Orbiter`, so Full Space is never covered by a screenshot.
- In Full Space `SpatialWorkspaceSceneStrategy` puts the list in a panel of its own and everything else in the main panel. It takes routes without pane metadata too: declining one would resize the main panel, which changes what the other strategies claim, and loop.
- A panel other than the main one is a separate window, like an Orbiter: a dialog or sheet opened from it is drawn over the main panel, and its content goes in `WorkspaceSideWindow`, which gives it Back, Esc, the app-wide shortcuts and keyboard focus.
- Code can't move the system's key focus between panels. `WorkspaceKeyRouter` keeps the active panel and hands it the keys, whichever window they arrive in; F6 switches. So a window may never report focus: `LocalWindowInfo` in a panel counts the active one as focused, and only the active panel may put focus on its content, or two panels take it from each other forever and the app hangs.
- After touching keys or focus, check with a hardware keyboard on the XR emulator, starting once from a pointer click (touch mode) and once from a key press. They fail differently.
- The third panel (`CompanionPanel.kt` in `:app`, Settings → Third panel) is off by default and offered only where `companionPanelFits` allows three panels: the Aura, never the emulator. To see it there, raise `MAX_ROW_METERS` in a local build. It is not on the back stack, and it may not take the keys by itself (`KeyboardFocusAnchors.listsMayTakeFocus`).
- A `SpatialPanel` that leaves while the workspace stays composes its content once more, in a window nobody sees. Go through `SidePanel` in `SpatialWorkspace.kt`, which leaves that copy empty; a second copy of a navigation entry crashes.
- A lazy list in a side panel needs `listKeyboardAnchor` or `savedListFocus`, or F6 comes back to the top of the panel and not to the item.
- Use `ActivitySubspace`, never `Subspace`. `Subspace` takes `LocalLifecycleOwner` for the activity: a navigation entry's leaves the next full-screen route with no window to show in, and the activity's own is never let go of, which leaks the screen's ViewModels.
- The cinema (`SpatialCinema`, a video in Full Space) is a layout of its own, on the outer shell. Its side windows take keys only where `LocalKeyboardFocusAnchors` is provided, and its main panel sets that to null, or J, K and L stop being the player's.
- The vertical video feed has no layout for Full Space: `VideoFeedOrCinema` pops it and opens the player's cinema with a `VideoQueue`, which gives it Up next, Previous and Next. New entry points push `VideoFeed` as before. The queue works in the cinema only, and its keys (N, P, Next, Previous) are handled there, not in `mediaKeyShortcuts`, which the phone players share.
- The photo viewer (`SpatialLightbox`) has one panel, and the photo is all that is drawn in it: the root clears the window's background. So nothing there may count on a background: the controls are laid out on the photo (`onPhoto`), and a state without a photo brings its own card (`FloatingStatus`). The window format has to be translucent, or the panel turns black while a sheet is open.
- Depth comes from where whole panels and surfaces are. `SpatialElevation` moves its content to another window, which breaks swipes, zoom, keys and shared elements, and `SpatialFeatheringEffect` works on surfaces only.
- The neighbours beside a photo are `SurfaceEntity` pictures, not panels, so they can't take the keys. `setAlpha(0f)` may leave a still picture in view: switch it off with `setEnabled` too.
- A route whose content moves between layouts (`movableContentOf`, as `PostCommentsSheetScaffold` does when the panel grows past the compact width) attaches again from the inside out. A `keyboardFocusAnchor` on its root is then the newest one and takes the focus from the content, so only park focus there.
- `SurfaceEntity`: a `CustomMesh` is drawn scaled by the `Quad` before it, so set a 1×1 `Quad` first. It has no hit area, so a clear `Quad` across its opening takes the clicks. A surface that never got a frame shows the last picture of another, so give it an empty one.
- When a full-screen route opens, the feed's panel empties and its video unbinds. The feed may only pause or mute the shared player while `mode` is `FeedPreview`.
- Picture-in-picture does nothing in Full Space, so the cinema has no button for it.
- A screen's own controls float below the main panel with `WorkspaceToolbar`, which takes the navigation bar's place while it is there (the composer). Only where `LocalSpatialWorkspace` is set: an `Orbiter` inside a Compose `Dialog` crashes. The on-screen keyboard opens over that place, so pass `visible = false` and draw the controls in the panel while it is up.
- An Orbiter that leaves composes its content once more for a moment, like a side panel. Use `NubecitaOrbiter`, which leaves that copy empty; otherwise the old window registers for the keys on top of the new one.
- A screen that should have the keys as soon as it opens asks with `giveKeysToMainPanel()`. After a pointer press they stay with the list on purpose.
- While a full-screen route opens or closes, it and the shell are both in the main panel's window, each with its own workspace. `WorkspacePanelKeys` lets only the newest take lost focus back; with two the app hangs. A route drops its `workspacePanelKeys` and focus anchors in `SpatialRoutePhase.Closing`, or it takes the focus from the composer opening in its place and nothing can be typed.
- A card over a photo or video takes `NubecitaTheme(darkTheme = true)` and `surfaceContainerHigh`, not `inverseSurface`, which is near black: see-through glasses show black as nothing.
- Positive y in an `OrbiterPosition` offset is up. Use the `EdgeAlignment` positions, as `NubecitaOrbiter` does.
- Orbiters and side panels: `adb shell input tap` can't reach them. The XR emulator plays video only with its own decoder, so `EmulatorSafeMediaCodecSelector` leaves it alone.
- `:wear:app` must not pull in `androidx.xr` or `com.google.ar`; `WearForbiddenDependencies.kt` fails the build.
- Journey: `xr_spatial_shell`. Plan and SDK limits: `docs/epics/android-xr-spatial-epic.md`.
