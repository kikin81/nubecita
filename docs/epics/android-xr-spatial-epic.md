# Epic: Android XR Spatial Experience

Status: **draft for review** (2026-12-04). No production code yet. Once the plan is approved, the bd epic and children get created and an openspec change (`xr-spatial-workspace`) records the design.

Targets: Android XR headsets (Galaxy XR, `Nubecita_Bench_XR` emulator) and optical see-through glasses (XREAL Aura: 1920×1200 per eye, 6DoF, hand tracking, trackpad puck, Bluetooth keyboard).

---

## 1. What already ships (audit)

### SDK pinned

| Artifact | Version | Where |
|---|---|---|
| `androidx.xr.compose:compose` | `1.0.0-rc01` (`androidxXr`, `gradle/libs.versions.toml:21`) | `implementation` in `:designsystem`, `androidTestImplementation` in `:app` |
| `androidx.xr.scenecore:scenecore`, `androidx.xr.runtime:runtime`, `androidx.xr.arcore:*` | `1.0.0-rc01`, transitive only | `arcore-play-services` excluded in `app/build.gradle.kts:643` |
| `androidx.xr.compose.material3` | **not on the classpath** | The `android-xr-readiness` proposal planned it, but it never landed |
| Media3 | `1.11.1` | `:core:video`, `:feature:videoplayer` |

The local Gradle cache also has `1.0.0` stable for every `androidx.xr` group, so a bump is available. PR 1 does it.

Wear is fenced off: `build-logic/.../WearForbiddenDependencies.kt` bans `androidx.xr` and `com.google.ar` from `:wear:app`.

### Code

| Piece | File | What it does |
|---|---|---|
| `SpatialSessionEnvironment` | `designsystem/.../spatial/SpatialSessionEnvironment.kt` | `isXr` (the `android.software.xr.api.spatial` feature or spatial UI) and `isSpatialUiEnabled` (= Full Space, from `LocalSpatialCapabilities`). `LocalSpatialSessionEnvironment` overrides both for previews and screenshots |
| `SpatialScaffold` | `designsystem/.../adaptive/SpatialScaffold.kt` | Off XR: `NavigationSuiteScaffold`. On XR in Home Space: the nav capsule sits inside the panel. On XR in Full Space: the capsule is a `CenterStart` `Orbiter` outside the panel, with the RTL gap worked out by hand. Content goes through `movableContentOf`, so a Home ⇄ Full switch keeps the inner `NavDisplay` |
| `BottomControlsOrbiter`, `TheaterMode`, `rememberTheaterMode` | `designsystem/.../spatial/SpatialMedia.kt` | Video chrome in a `BottomCenter` Orbiter. Theater = `requestFullSpace()` plus passthrough opacity 0, restored on exit. The state machine is unit-tested (`TheaterModeTest`) |
| `LocalSpatialMinimumTargetSize` = 56dp | `designsystem/.../spatial/SpatialTargetSize.kt` | `MainShell` provides it on XR. `PostStat` grows its hit box (`PostActionRowTargetBoundsTest`) |
| Shell wiring | `app/.../shell/MainShell.kt:375,636`, `ShellNavigationLayout.kt` | `isXr` forces rail-style items. `MainShellChrome` → `SpatialScaffold` |
| Video player | `feature/videoplayer/impl/.../VideoPlayerScreen.kt:122-123` | `spatialControls = isSpatialUiEnabled && !isInPip`. Theater button |
| Keyboard | `designsystem/.../input/KeyboardShortcuts.kt`, `app/.../shell/KeyboardShortcutGroups.kt`, `PostCard.kt` | `j`/`k`/`r`/`l` on `PostCard`, `/` for Search, Ctrl+N, Ctrl+1–5, Space/arrows/M in the player. `KeyboardFocusAnchors` + `paneKeyboardAnchor` give keys a focus path per pane |
| Manifest | `app/src/main/AndroidManifest.xml` | `xr.api.spatial` `required="false"`. `PROPERTY_XR_ACTIVITY_START_MODE = HOME_SPACE`. Asserted by `AndroidManifestXrFeatureTest` |

### Test and verification setup

- **Screenshots:** `SpatialScaffoldScreenshotTest` (Home Space capsule), `MainShellSpatialTest`, and the `xr-targets` `PostCard` previews. All fake XR through `LocalSpatialSessionEnvironment`, because layoutlib cannot render a `Subspace` or an `Orbiter`. Full Space is never captured by a screenshot test.
- **Journey:** `app/src/journeysTest/xr_spatial_shell.journey.xml`. It enters Full Space with `am start --xrActivityStartMode 1` and checks with `dumpsys … xrDesktopMode`. Orbiters are separate windows, so `adb input tap` cannot reach them. **The XR emulator cannot play video**, so every video step needs hardware.
- **Play store set:** `MarketingScreenshotJourney` with `xrFullSpace=true` produces 7 screens at 2320×1450 (8:5), cropped in `fastlane/Fastfile:105` (`docs/adaptive-testing.md` §XR).

### Open work this epic absorbs or replaces

- `nubecita-h6kf` (epic, still open): the readiness work is shipped. Its leftovers are openspec tasks **3.2** (supporting pane for video comments), **3.3** (`SpatialWindowResizeStateTest`), **4.4** (foldable pass) and **5.4** (video journeys on XR hardware). Close h6kf and archive `openspec/changes/android-xr-readiness` before this epic starts, so two XR epics are never open at once.
- `nubecita-0639` (curved Theater screen): **it needs re-scoping, see §4.2.** `SpatialCurvedRow` curves the *row*, not a panel, so the screen itself stays flat.
- `nubecita-c7ew` (XR bug: tapping a text-only post opens the media viewer in Full Space multi-pane): it hits exactly the pane routing that PR 3 reworks. **It blocks PR 3.**

### Places where the brief doesn't match the repo

- There is **no `:core:ui`** module. Spatial primitives live in `:designsystem/spatial` (and `:designsystem/adaptive`). Nav and scene code lives in `:app/shell`, and per-feature XR behaviour lives in `:feature:*:impl`. This epic keeps that split.
- There is **no detekt**. The gate is Spotless, ktlint 1.4.1 + Compose rules, Android Lint and `checkSortDependencies`.
- There is **no Robolectric**. JVM tests are JUnit 5 with MockK and Turbine. A `Subspace` cannot run on the JVM in any case, so XR logic is designed as pure functions that unit tests can reach (see §5).

---

## 2. What the pinned SDK can and cannot do

Read from the `1.0.0-rc01` class files (`javap`), not from the docs.

| Need | API present in rc01 | Notes |
|---|---|---|
| Curved multi-panel row | `SpatialCurvedRow(modifier, verticalAlignment, depthAlignment, horizontalArrangement, curveRadius, content)` and `SpatialCurvedRowDefaults.curveRadius` = **825.dp** | Panels stay flat; they are laid out along the arc. `SpatialRow` is the flat version |
| Extra panels | `SpatialPanel(modifier, shape, interactionPolicy, content)` and `SpatialMainPanel(modifier, shape, interactionPolicy)` | `SpatialMainPanel` places the activity's own window inside a `Subspace` layout, so the existing shell can be one slot of the row |
| Root | `Subspace { }`, `PlanarEmbeddedSubspace`, `FollowingSubspace` (`@ExperimentalFollowingSubspaceApi`) | |
| Move / resize | `SubspaceModifier.movable(enabled, MovePolicy)`, `.resizable(enabled, minSize: DpVolumeSize, maxSize, maintainAspectRatio, ResizePolicy)`, `.aspectRatio`, `.offset(x,y,z)`, `.rotate`, `clampToMaxSafePanelSize()` | Custom move and resize policies are available. Panel positions are **not** persisted by the SDK |
| Depth inside a panel | `SpatialElevation(level) { }` with `SpatialElevationLevel.Level0…5` | Full Space only. This lifts a 2D composable off the panel |
| Orbiters / dialogs / popups | `Orbiter(position = OrbiterPosition.*, shape)`, `SpatialDialog`, `SpatialPopup` | An Orbiter attaches to the nearest enclosing panel |
| Video surface / stereo | `SpatialExternalSurface(stereoMode, …)`, `…Hemisphere`, `…Sphere`. `StereoMode.Mono / SideBySide / TopBottom / MultiviewLeftPrimary / MultiviewRightPrimary`. `SpatialFeatheringEffect` | Gives a `Surface` for ExoPlayer, or for a Canvas you lock |
| Spatial audio for ExoPlayer | `rememberPointSourceExoplayerAudioOutput(PointSourceParams)` → a Media3 `AudioOutputProvider`, attached to a panel's entity with `SubspaceModifier.spatializedAudioOutput(output)`. Scenecore also has `SpatialAudioTrack(Builder)`, `PositionalAudioComponent` and `SpatialMediaPlayer` | **This contradicts openspec task 5.2** ("nothing to configure in Media3"). That conclusion predates this compose hook. Spike S4 re-checks it |
| 3D models | `SpatialGltfModel` (`@ExperimentalSpatialGltfModelApi`) | Out of scope: a heavy asset pipeline |
| **`Volume`** | **Not in rc01** | No volumetric container. "Depth" has to mean panels, z offsets and `SpatialElevation` |
| Panel semantics | `SubspaceModifier.semanticsSubspace { contentDescription; testTag }` | Names a panel for accessibility and for tests |

---

## 3. Design constraints

1. **Phones, foldables and tablets don't change.** Every spatial path is gated on `isSpatialUiEnabled` (Full Space) and falls through to today's code. Home Space keeps today's single adaptive panel, including its list-detail panes.
2. **One `NavDisplay` and one back stack.** Panels are a *placement* of Nav3 entries, decided by a `SceneStrategy`, never a second navigation graph. Entry state retention (CLAUDE.md § Entry state retention) has to survive a panel moving between windows.
3. **Same strategy pattern as `AdaptiveDialogSceneStrategy`:** the new strategy declines (`calculateScene` → `null`) whenever its condition fails, and it goes **before** the dialog and list-detail strategies.
4. **Full Space only on user intent.** Start mode stays Home Space. Workspace mode starts from the system title-bar control, the Theater button, or a new "Spread out" action (PR 3). Leaving Full Space by any route collapses cleanly.
5. **Play XR quality:** 8:5 screenshots of at least 1920×1200, 56dp minimum targets (already enforced by a token), no Orbiter covering content, panels inside `clampToMaxSafePanelSize`, and Home Space ⇄ Full Space without losing state.
6. **Optical see-through specifics (XREAL Aura):** on an additive display black renders as *transparent*, and Theater Mode's passthrough fade cannot black out the real world. The narrower field of view (to verify on device) may not fit three ~600dp panels at 825dp radius. So the default workspace is **two panels**, and the third panel is opt-in.
7. **Battery first:** extra panels are extra surfaces. The companion panel is opt-in, and hidden panels are removed from composition, never just made invisible.

---

## 4. Proposed design

### 4.1 Curved workspace: `SpatialWorkspaceSceneStrategy` (goal 1)

```
Full Space, workspace on:
  Subspace {
    SpatialCurvedRow(curveRadius = SpatialCurvedRowDefaults.curveRadius /* 825dp */) {
      SpatialPanel   [A]  list pane of the active tab      resizable, z = 0
      SpatialMainPanel [B] the shell: detail / sub-routes   system-resized, z = 0, nav Orbiter
      SpatialPanel   [C]  companion (opt-in)               resizable, z = -Δ (slightly back)
    }
  }
Home Space / not XR: the strategy declines, so today's ListDetailSceneStrategy runs.
```

- **Panel A** holds the entry tagged `listPane` (Feed timeline, Search results, Notifications, Chats list). **Panel B** is the main window. It renders the `detailPane` entry or, when nothing is selected, the **existing `detailPlaceholder`** (Search's Explore pane, etc.), so no new placeholder UI is needed. Sub-routes without pane metadata (Profile, Settings, Composer) render in B.
- **Panel C (companion)** is Notifications or a pinned feed, chosen in Settings. It is a lightweight screen with no back stack of its own. A tap pushes onto `MainShellNavState`, so the target opens in B.
- **Z hierarchy:** A and B at z = 0, C pushed back slightly. Transient content (theater, lightbox) sits *forward* of the row (§4.2, §4.3). The axis convention and the Δ values are tuned on device (spike S6).
- **Move and resize:** `.resizable(minSize = 360×480dp, maxSize = clampToMaxSafePanelSize)` on A and C. B's size is handled by the system. `.movable()` stays **off** in v1, because the curved row *is* the layout and the SDK does not persist positions. A follow-up could reconsider it with a custom `MovePolicy` and persisted offsets.
- **Nav Orbiter:** `SpatialScaffold`'s capsule stays attached to B. On a wide row its `CenterStart` position falls between A and B, so PR 3 moves it to `TopCenter` or `BottomCenter` of B. That gets a screenshot plus a device check.
- **State:** entries are still decorated by `MainShellNavState.rememberDecoratedEntries`, and the strategy only chooses *where* `entry.Content()` composes. `SaveableStateHolder` and `ViewModelStore` are CompositionLocal-scoped, so they should hold across subcompositions in a `SpatialPanel`. **Spike S1 proves it** before PR 3 is written.

**Keyboard focus across panels.** Every `SpatialPanel` is its own window, so Compose focus does not move between panels. Hardware keys go to whichever panel has window focus: the system gives it on pinch, gaze or a trackpad click.

- `j`/`k`/`r`/`l` already live on `PostCard`, so they work in whichever panel holds focus.
- Global shortcuts (`/`, Ctrl+N, Ctrl+1–5) are installed **per panel root** through one shared `onPreviewKeyEvent` handler (`WorkspaceKeyRouter`). They then work from any panel, not only the main window.
- New: **Ctrl+[ / Ctrl+]** (or F6 / Shift+F6, to be decided) cycles window focus between A, B and C, then calls that panel's `KeyboardFocusAnchors.restore()`. Each panel gets its own `KeyboardFocusAnchors`. The shortcut is listed in `KeyboardShortcutGroups`.
- Whether a panel can *take* window focus programmatically is unknown. **Spike S2** decides between true focus cycling and a fallback where cycling is pointer-only and only the shortcuts are global.

### 4.2 Theater panel and spatial audio (goal 2)

- When the video route (`VideoPlayerRoute` and the vertical video feed) opens in workspace mode, the strategy puts it in a **`SpatialPanel` in front of the row** (positive z toward the user, centred on B). It is `resizable(maintainAspectRatio = true)` and sized with `.aspectRatio(state.aspectRatio)`. `BottomControlsOrbiter` moves with it, because Orbiters attach to the nearest panel.
- **Comments stay readable:** B keeps showing the post thread or comments instead of the bottom sheet. That closes openspec task 3.2 in a better way than `SupportingPaneSceneStrategy`.
- Surface: `PlayerSurface` (SurfaceView) inside a `SpatialPanel`, **or** `SpatialExternalSurface(StereoMode.Mono)` with ExoPlayer bound to its `Surface`. The second avoids a surface nested inside a panel and adds edge feathering. **Spike S3** chooses. The single-player coordinator in `:core:video` then needs a surface-binding seam.
- **`nubecita-0639` re-scoped:** "curved" through `SpatialCurvedRow` is impossible for a single screen. The choice is between a flat forward theater panel (this design) and `SpatialExternalSurfaceHemisphere`, which is an immersive half-dome, not a cinema screen. The proposal: close 0639 into PR 7 as "theater panel" and drop the curvature.
- **Spatial audio (PR 8, gated):** `rememberPointSourceExoplayerAudioOutput(PointSourceParams(panelEntity))` + `SubspaceModifier.spatializedAudioOutput(...)` on the theater panel. The risk is that `:core:video` shares **one** ExoPlayer. If the `AudioOutputProvider` is fixed at build time, switching between panel-anchored and normal audio means rebuilding the player. **Spike S4** settles that and whether `USAGE_MEDIA` is accepted. If either answer is bad, PR 8 is dropped and the system's default (audio comes from the app's panel) stays.

### 4.3 Spatial lightbox and depth (goal 3)

- **No stereo.** rc01 can display side-by-side or top-bottom content through `SpatialExternalSurface`, but `app.bsky.embed.images` carries no stereo metadata. Guessing from aspect ratio would split ordinary panoramas in half. Rejected until Bluesky has a stereo or spatial media lexicon.
- **No `Volume` and no glTF.** `Volume` does not exist in rc01, and glTF is a heavy asset pipeline that is out of scope.
- **What to ship:** the media viewer (`feature/mediaviewer/impl/MediaViewerScreen.kt`) opens in a forward `SpatialPanel` like the theater panel, with `SpatialFeatheringEffect` on its edges. The selected carousel image is lifted with `SpatialElevation(Level2)`, and its neighbours stay at `Level0`. That gives parallax-like depth with no 3D assets. `PostDetailsOverlay` (alt text, engagement) moves into a bottom Orbiter. Zoom (`ScrollZoom.kt`) and keys (`MediaViewerKeys.kt`) don't change.

### 4.4 Context-aware Orbiters and assistant semantics (goal 4)

- **`NubecitaOrbiter`** in `:designsystem/spatial` is one helper with an RTL-aware `EdgeAlignment.Outside` gap. It replaces the hand-written math in `SpatialScaffold` and `BottomControlsOrbiter`.
- **Composer** (`feature/composer/impl/ComposerScreen.kt`): in workspace mode it renders in B instead of `AdaptiveDialogSceneStrategy`'s `Dialog`. Orbiters don't attach to a plain Dialog window, which spike S5 confirms. Its toolbar (grapheme counter, language and audience pills, media/GIF pickers) moves to a bottom `NubecitaOrbiter`. In Home Space and on phones, nothing changes.
- **Media viewer and dialogs:** as in §4.3. Confirmation dialogs (`ComposerDiscardDialog`) stay plain Compose `Dialog`s, which XR already raises as spatial dialogs. Audit only: none of them clip on the row.
- **Semantics for Gemini on XR (and TalkBack everywhere):**
  - `PostCard` exposes like, repost, reply, quote and share as **`customActions`**. There are none anywhere in the repo today. This needs a `PostCardSemanticsTest` (JVM compose-ui-test or instrumented).
  - The thread's focus post and screen titles get `heading()`. Today only search, feeds and profile-edit use it.
  - Each panel root gets `Modifier.semantics { paneTitle = … }` (2D), and each panel gets `SubspaceModifier.semanticsSubspace { contentDescription = … }`, so "the panel on the left" maps to "Home timeline".
  - Alt text already reaches `contentDescription` (`PostCardImageEmbed.kt:156,260`, `PostCardVideoEmbed.kt:326`). The audit covers the media viewer, quoted posts and the lightbox.
  - Verify with `uiautomator dump --windows` per panel on the XR emulator, plus Accessibility Scanner on a phone. "Gemini summarizes the visible thread" is a manual journey step on hardware, not something we can assert in a test.

---

## 5. Testing strategy

- **Decisions are pure functions.** `workspaceLayout(paneRoles, isSpatialUiEnabled, companion, isTheaterRoute) → WorkspacePlacement` and `orbiterOffset(edge, layoutDirection)` are JUnit 5 tests in `:app` and `:designsystem`. The strategy's `calculateScene` returning null outside Full Space gets the same unit test shape as the dialog strategy.
- **Screenshots** (layoutlib renders no `Subspace`): they cover panel *contents* and the Home Space fallback through `LocalSpatialSessionEnvironment`, and they prove phone, foldable and tablet baselines are byte-identical. Baselines come through the `update-baselines` bot, never from a local regeneration.
- **XR emulator journey:** `xr_spatial_shell.journey.xml` gains a "Workspace" section (row layout, panel resize, focus cycling, companion toggle, Home ⇄ Full round trip keeping scroll). Video, theater, audio and lightbox steps run on hardware (Galaxy XR / XREAL Aura), because the emulator cannot play video.
- **Regression:** `tab_state_retention`, `pane_boundary_state_retention` and `config_combinations` on a foldable for every PR that touches the shell. Video PRs also run `video_player_tabletop` and the `media_viewer` phone steps.
- **CI:** unchanged (lint, test, build, screenshot). Nothing XR-specific can run in CI.

---

## 6. Phase 0: spikes (throwaway branch, no PR)

The answers get written into this doc before PR 3 starts.

| # | Question | Decides |
|---|---|---|
| S1 | Does a Nav3 entry keep its `rememberSaveable` and ViewModel when its content moves from the main panel to a `SpatialPanel` (and back on a Full → Home switch)? Does `movableContentOf` work across panel subcompositions? | Whether PR 3 is feasible as designed |
| S2 | Which window receives hardware key events with 3 panels? Can a panel request window focus programmatically? | Focus cycling vs. pointer-only fallback (PR 4) |
| S3 | `PlayerSurface` inside `SpatialPanel` vs. `SpatialExternalSurface`: does it render, and what do frame pacing and power look like? | Theater surface (PR 7) |
| S4 | `PointSourceExoplayerAudioOutput` with `:core:video`'s shared player: wired at build time or live? Is `USAGE_MEDIA` accepted? | Whether PR 8 ships |
| S5 | Does an `Orbiter` inside an `adaptiveDialog` route (Dialog window) attach to anything? | Composer in B vs. Dialog (PR 6) |
| S6 | On the XREAL Aura (~50°–70° diagonal FoV class, additive optical see-through): which panel widths and row footprints fit, how dark surfaces read against bright real-world backgrounds, and which z direction / Δ values look right? | Defaults for PR 3 / PR 5. **Required deliverables below** |

**S6 deliverables** (written into this doc and copied into the openspec design before PR 3 starts):

1. **Angular footprint bounds.** For each panel and for the whole curved row at 825dp radius, give the measured angle: θ ≈ panel width ÷ 825dp in radians, ≈ 69° for 1000dp of row. Give the largest panel width (dp) and the largest 2-panel and 3-panel row width that stay inside the Aura's comfortable FoV with no head turn. Record them as constants (`SpatialWorkspaceDefaults.maxRowWidth`, `panelMinWidth` / `panelMaxWidth`) that PR 3 and PR 5 use, plus the rule that decides whether panel C is offered on a device.
2. **Minimum surface tone in Full Space.** No panel or Orbiter background may render pure #000000 / near-black in Full Space, because on an additive display it turns transparent. Find the darkest `surfaceContainer*` role that stays legible against a bright window or sky. The candidates are `surfaceContainerLow` and `surfaceContainer` in the dark scheme. Record the minimum role (and the measured luminance) for panel roots, Orbiters and the theater / lightbox letterbox. PR 3 then makes `SpatialScaffold` / panel roots use it in Full Space. This is an XR-only exception to the "Screen canvas = `surface`" rule in `docs/design-system/surface-roles.md`, which that doc gets updated to state.
3. **Evidence.** Photos or captures through the Aura (light and dark theme, indoor and bright backgrounds) committed under `docs/adaptive-testing/`, with the device firmware and date.
4. **Theater Mode on see-through glasses.** Record what `preferredPassthroughOpacity = 0` actually does on the Aura (dims or does nothing). If it can't darken the room, Theater Mode's copy and behaviour on optical see-through devices get adjusted in PR 7.

---

## 7. PR stack (`gh stack`, one release)

Before the stack, as a standalone PR to `main`: this doc + `openspec/changes/xr-spatial-workspace/`. Close `nubecita-h6kf` and archive `android-xr-readiness` separately.

Each child gets **lint on its touched modules**. The top of the stack gets the full gate (`:app:assembleDebug`, lint on all touched modules, compose-expert review of `git diff origin/main...HEAD`).

| PR | Title | Scope | Acceptance criteria | Tests / verification |
|---|---|---|---|---|
| 1 | `chore(xr): bump androidx.xr to 1.0.0 and extract NubecitaOrbiter` | `libs.versions.toml`. `NubecitaOrbiter` replaces the hand-written offsets in `SpatialScaffold` and `BottomControlsOrbiter` | No visual change. rc01 → 1.0.0 API diff is checked against §2 | `orbiterOffset` unit tests. Existing XR screenshots unchanged. `xr_spatial_shell` Full Space steps |
| 2 | `feat(a11y): post custom actions, headings and pane titles` | `PostCard` `customActions`, `heading()` on thread focus post and titles, `paneTitle` on list-detail panes | TalkBack can like/repost/reply from the actions menu. No layout change | `PostCardSemanticsTest`. Screenshots unchanged. TalkBack pass on a phone |
| 3 | `feat(xr): curved two-panel workspace in Full Space` | `SpatialWorkspaceSceneStrategy` (A list \| B main), `SpatialCurvedRow` 825dp, nav Orbiter moved, "Spread out" action. **Blocked by S1 and `nubecita-c7ew`** | Full Space: list and detail as two curved panels. Home Space, phones and foldables identical. Home ⇄ Full keeps scroll and ViewModels | `workspaceLayout` + strategy-declines unit tests. Foldable retention journeys. New journey section |
| 4 | `feat(xr): resizable panels and keyboard focus across panels` | `.resizable` on A, `WorkspaceKeyRouter`, per-panel `KeyboardFocusAnchors`, panel-cycle shortcut in the Shortcut Helper | Global shortcuts work from either panel. Cycling moves focus (or the S2 fallback is documented). Resize min/max respected | `KeyboardShortcutsTest` extended. Journey: Bluetooth keyboard on emulator / Aura |
| 5 | `feat(xr): opt-in companion panel` | Panel C (Notifications \| pinned feed), Settings toggle (es-419/pt-BR strings), z pushed back | Off by default. A tap opens the target in B. Removed from composition when off | Settings VM unit test. Screenshots for the setting. Aura FoV check (S6) |
| 6 | `feat(xr): composer and media chrome in Orbiters` | Composer in B with toolbar Orbiter; media viewer `PostDetailsOverlay` Orbiter | Nothing clipped or overlapping in Full Space. Home Space and phones unchanged | Composer and media-viewer screenshots (non-XR unchanged). `composer` + `media_viewer` journeys |
| 7 | `feat(xr): forward theater panel for video` | Theater `SpatialPanel` in front of the row, aspect-locked and resizable, controls Orbiter on it, comments in B. Closes `nubecita-0639` (re-scoped) | Opening video in Full Space spawns the panel, and closing it leaves the row intact. PiP and tabletop unchanged | Placement unit tests. `video_player_tabletop` + phone `media_viewer` + XR hardware video steps |
| 8 | `feat(xr): panel-anchored spatial audio` | `rememberPointSourceExoplayerAudioOutput` on the theater panel. **Ships only if S4 passes** | Audio follows the panel when it is resized or moved, and normal audio comes back on close | Hardware only (Galaxy XR / Aura); note in the journey |
| 9 | `feat(xr): spatial lightbox with elevation depth` | Media viewer forward panel, feathering, `SpatialElevation` on the selected image | Carousel swipes, zoom and keys unchanged. Depth only in Full Space | `gallery_lightbox_carousel` journey + XR steps |
| 10 | `docs(xr): workspace journeys and Play XR screenshots` | Update `xr_spatial_shell`, `MarketingScreenshotJourney` XR set, Fastfile crop (one 8:5 box around the row) | New 8:5 ≥1920×1200 store set that shows the workspace | Run the XR store set and check the crops |

At least one child is `feat:`, so the stack cuts one minor release that reaches Play.

---

## 8. Out of scope

- 3D models / glTF, immersive environments, and stereo photo detection (no lexicon support).
- Movable panels with persisted positions (possible follow-up after PR 4).
- Jetpack Compose Glimmer and projected display glasses. Glimmer stays a separate companion track.
- `androidx.xr.compose.material3`: not needed while `NavigationSuiteScaffold` + `SpatialScaffold` cover the chrome.

---

## 9. bd issues

Epic **`nubecita-l8ls`**, created 2026-12-04. All children are labelled `xr`.

| bd id | Item |
|---|---|
| `nubecita-l8ls.1` | Phase 0 spikes S1–S6 (blocks .4, .6, .7, .8, .9) |
| `nubecita-l8ls.2` | PR 1: androidx.xr 1.0.0 + `NubecitaOrbiter` |
| `nubecita-l8ls.3` | PR 2: a11y custom actions, headings, pane titles |
| `nubecita-l8ls.4` | PR 3: curved two-panel workspace (blocked by .1, .2, `nubecita-c7ew`) |
| `nubecita-l8ls.5` | PR 4: resizable panels + keyboard focus |
| `nubecita-l8ls.6` | PR 5: opt-in companion panel |
| `nubecita-l8ls.7` | PR 6: composer and media chrome in Orbiters |
| `nubecita-l8ls.8` | PR 7: forward theater panel (supersedes `nubecita-0639`, linked as related) |
| `nubecita-l8ls.9` | PR 8: panel-anchored spatial audio (only if S4 passes) |
| `nubecita-l8ls.10` | PR 9: spatial lightbox |
| `nubecita-l8ls.11` | PR 10: journeys + Play XR screenshots |

Still to do before the stack starts: close `nubecita-h6kf` and archive `openspec/changes/android-xr-readiness`. Its open tasks 3.3, 4.4 and 5.4 are covered by this epic's journey and verification steps.
