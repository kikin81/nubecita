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
- Orbiters are separate windows: `adb shell input tap` can't reach them. The XR emulator can't play video, so video steps need a headset.
- `:wear:app` must not pull in `androidx.xr` or `com.google.ar`; `WearForbiddenDependencies.kt` fails the build.
- Journey: `xr_spatial_shell`. Plan and SDK limits: `docs/epics/android-xr-spatial-epic.md`.
