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
- A panel other than the main one is a separate window, like an Orbiter: it needs its own keyboard focus and Back handling (`SpatialWorkspace` has both), and a dialog or sheet opened from it is drawn over the main panel.
- `Subspace` takes `LocalLifecycleOwner` for the activity. Inside a navigation entry, provide the activity's, or the next full-screen route has no window to show in.
- Positive y in an `OrbiterPosition` offset is up. Use the `EdgeAlignment` positions, as `NubecitaOrbiter` does.
- Orbiters and side panels: `adb shell input tap` can't reach them. The XR emulator can't play video, so video steps need a headset.
- `:wear:app` must not pull in `androidx.xr` or `com.google.ar`; `WearForbiddenDependencies.kt` fails the build.
- Journey: `xr_spatial_shell`. Plan and SDK limits: `docs/epics/android-xr-spatial-epic.md`.
