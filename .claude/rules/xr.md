---
paths:
  - "designsystem/src/*/kotlin/**/spatial/**"
  - "designsystem/src/*/kotlin/**/SpatialScaffold*.kt"
  - "app/src/*/java/**/shell/**"
  - "feature/videoplayer/impl/src/main/**"
---

# Android XR

- Read XR state with `rememberSpatialSessionEnvironment()`: `isXr` is true in Home Space and Full Space, `isSpatialUiEnabled` only in Full Space, where Orbiters exist. Don't query `LocalSpatialCapabilities` directly.
- Previews and screenshot tests fake XR with `LocalSpatialSessionEnvironment`. They can't render a `Subspace` or an `Orbiter`, so Full Space is never covered by a screenshot.
- In Full Space `SpatialWorkspaceSceneStrategy` puts the list in a panel of its own and everything else in the main panel. It takes routes without pane metadata too: declining one would resize the main panel, which changes what the other strategies claim, and loop.
- A panel other than the main one is a separate window, like an Orbiter: a dialog or sheet opened from it is drawn over the main panel, and its content goes in `WorkspaceSideWindow`, which gives it Back, Esc, the app-wide shortcuts and keyboard focus.
- Code can't move the system's key focus between panels. `WorkspaceKeyRouter` keeps the active panel and hands it the keys, whichever window they arrive in; F6 switches. So a window may never report focus: `LocalWindowInfo` in a panel counts the active one as focused, and only the active panel may put focus on its content, or two panels take it from each other forever and the app hangs.
- After touching keys or focus, check with a hardware keyboard on the XR emulator, starting once from a pointer click (touch mode) and once from a key press. They fail differently.
- `Subspace` takes `LocalLifecycleOwner` for the activity. Inside a navigation entry, provide the activity's, or the next full-screen route has no window to show in.
- Positive y in an `OrbiterPosition` offset is up. Use the `EdgeAlignment` positions, as `NubecitaOrbiter` does.
- Orbiters and side panels: `adb shell input tap` can't reach them. The XR emulator can't play video, so video steps need a headset.
- `:wear:app` must not pull in `androidx.xr` or `com.google.ar`; `WearForbiddenDependencies.kt` fails the build.
- Journey: `xr_spatial_shell`. Plan and SDK limits: `docs/epics/android-xr-spatial-epic.md`.
