# Epic: Android XR Spatial Experience

Status: built, except spatial audio (PR 8), and released in 1.407.0. The whole stack was tried on an XREAL Aura on 2026-12-28 (§6.2), and its last fixes on 2026-12-30 (§6.3); the design rests on the spikes and on measurements there (§6.1). This doc holds the design: no `xr-spatial-workspace` openspec change was written.

Targets: Android XR headsets (Galaxy XR, `Nubecita_Bench_XR` emulator) and optical see-through glasses (XREAL Aura: 1920×1200 per eye, 6DoF, hand tracking, trackpad puck, Bluetooth keyboard).

---

## 1. What already ships (audit)

### SDK pinned

| Artifact | Version | Where |
|---|---|---|
| `androidx.xr.compose:compose` | `1.0.0-rc02` (`androidxXr`, `gradle/libs.versions.toml`) | `implementation` in `:designsystem`, `androidTestImplementation` in `:app` |
| `androidx.xr.scenecore:scenecore`, `androidx.xr.runtime:runtime`, `androidx.xr.arcore:*` | `scenecore` 1.0.1, `runtime` 1.0.0, transitive only | `arcore-play-services` excluded in `app/build.gradle.kts:643` |
| `androidx.xr.compose.material3` | **not on the classpath** | The `android-xr-readiness` proposal planned it, but it never landed |
| Media3 | `1.11.1` | `:core:video`, `:feature:videoplayer` |

`1.0.0-rc02` is the newest `androidx.xr.compose` release outside the 1.1 alphas (checked 2026-12-27), so there is no version to bump. Move to `1.0.0` when it is published, as its own `chore`.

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
- **Journey:** `app/src/journeysTest/xr_spatial_shell.journey.xml`. It enters Full Space with `am start --xrActivityStartMode 1` and checks with `dumpsys … xrDesktopMode`. Orbiters are separate windows, so `adb input tap` cannot reach them. The app's own players crashed there because the app gives every emulator the software video decoders, and this image's GPU cannot import their frames. PR 7 leaves the XR image its own decoder, and video plays there now.
- **Play store set:** `MarketingScreenshotJourney` with `xrFullSpace=true` produces 7 screens at 2320×1305 (16:9), cropped by the `xr` entry of `STORE_SCREENSHOT_SETS` in `fastlane/Fastfile` (`docs/adaptive-testing.md` §XR).

### Open work this epic absorbs or replaces

- `nubecita-h6kf` (epic, still open): the readiness work is shipped. Its leftovers are openspec tasks **3.2** (supporting pane for video comments), **3.3** (`SpatialWindowResizeStateTest`), **4.4** (foldable pass) and **5.4** (video journeys on XR hardware). Close h6kf and archive `openspec/changes/android-xr-readiness` before this epic starts, so two XR epics are never open at once.
- `nubecita-0639` (curved Theater screen): covered by the curved-screen switch in PR 7 (§4.2). `SpatialCurvedRow` curves the *row*, not a panel, so the curve comes from a `SurfaceEntity` mesh instead.
- `nubecita-c7ew` (XR bug: tapping a text-only post opens the media viewer in Full Space multi-pane): it did not reproduce on current `main` on 2026-12-23: 9 of 9 taps on text-only posts opened the post, and so did a real XR pointer click. The original report came from `adb` coordinates that landed on a photo, plus bench data that has since been fixed (#1070, #1349).

### Places where the brief doesn't match the repo

- There is **no `:core:ui`** module. Spatial primitives live in `:designsystem/spatial` (and `:designsystem/adaptive`). Nav and scene code lives in `:app/shell`, and per-feature XR behaviour lives in `:feature:*:impl`. This epic keeps that split.
- There is **no detekt**. The gate is Spotless, ktlint 1.4.1 + Compose rules, Android Lint and `checkSortDependencies`.
- There is **no Robolectric**. JVM tests are JUnit 5 with MockK and Turbine. A `Subspace` cannot run on the JVM in any case, so XR logic is designed as pure functions that unit tests can reach (see §5).

---

## 2. What the pinned SDK can and cannot do

Read from the `1.0.0-rc01` class files (`javap`), not from the docs, then checked against `1.0.0-rc02` sources during the spikes.

| Need | API present in rc01 | Notes |
|---|---|---|
| Curved multi-panel row | `SpatialCurvedRow(modifier, verticalAlignment, depthAlignment, horizontalArrangement, curveRadius, content)` and `SpatialCurvedRowDefaults.curveRadius` = **825.dp** | Panels stay flat; they are laid out along the arc. `SpatialRow` is the flat version |
| Extra panels | `SpatialPanel(modifier, shape, interactionPolicy, content)` and `SpatialMainPanel(modifier, shape, interactionPolicy)` | `SpatialMainPanel` places the activity's own window inside a `Subspace` layout, so the existing shell can be one slot of the row |
| Root | `Subspace { }`, `PlanarEmbeddedSubspace`, `FollowingSubspace` (`@ExperimentalFollowingSubspaceApi`) | |
| Move / resize | `SubspaceModifier.movable(enabled, MovePolicy)`, `.resizable(enabled, minSize: DpVolumeSize, maxSize, maintainAspectRatio, ResizePolicy)`, `.aspectRatio`, `.offset(x,y,z)`, `.rotate`, `clampToMaxSafePanelSize()` | Custom move and resize policies are available. Panel positions are **not** persisted by the SDK |
| Depth inside a panel | `SpatialElevation(level) { }` with `SpatialElevationLevel.Level0…5` | Full Space only. This lifts a 2D composable off the panel, by moving it to a window of its own: scrolling, keys and shared elements stop at its edge |
| Orbiters / dialogs / popups | `Orbiter(position = OrbiterPosition.*, shape)`, `SpatialDialog`, `SpatialPopup` | An Orbiter attaches to the nearest enclosing panel |
| Video surface / stereo | `SpatialExternalSurface(stereoMode, …)`, `…Hemisphere`, `…Sphere`. `StereoMode.Mono / SideBySide / TopBottom / MultiviewLeftPrimary / MultiviewRightPrimary`. `SpatialFeatheringEffect` (surfaces only, not panels) | Gives a `Surface` for ExoPlayer, or for a Canvas you lock |
| Curved video | `SurfaceEntity` with `Shape.Quad` (flat) or `Shape.CustomMesh` (curved), hosted in a `SceneCoreEntity` | `CustomMesh` is `@RestrictTo(LIBRARY_GROUP)` in scenecore 1.0.1 and still in 1.1.0-alpha03: it works, but it is not public API and a library update may break it. Lint's `RestrictedApi` check needs a suppression with a comment, as in `wear/app/…/widget/LauncherWidget.kt` |
| Spatial audio for ExoPlayer | `rememberPointSourceExoplayerAudioOutput(PointSourceParams)` → a Media3 `AudioOutputProvider`, attached to a panel's entity with `SubspaceModifier.spatializedAudioOutput(output)`. Scenecore also has `SpatialAudioTrack(Builder)`, `PositionalAudioComponent` and `SpatialMediaPlayer` | **This contradicts openspec task 5.2** ("nothing to configure in Media3"). That conclusion predates this compose hook. Spike S4 re-checks it |
| 3D models | `SpatialGltfModel` (`@ExperimentalSpatialGltfModelApi`) | Out of scope: a heavy asset pipeline |
| **`Volume`** | **Not in rc01** | No volumetric container. "Depth" has to mean panels, z offsets and `SpatialElevation` |
| Panel semantics | `SubspaceModifier.semanticsSubspace { contentDescription; testTag }` | Names a panel for accessibility and for tests |

---

## 3. Design constraints

1. **Phones, foldables and tablets don't change.** Every spatial path is gated on `isSpatialUiEnabled` (Full Space) and falls through to today's code. Home Space keeps today's single adaptive panel, including its list-detail panes.
2. **One `NavDisplay` and one back stack.** Panels are a *placement* of Nav3 entries, decided by a `SceneStrategy`, never a second navigation graph. Entry state retention (CLAUDE.md § Entry state retention) has to survive a panel moving between windows.
3. **Same strategy pattern as `AdaptiveDialogSceneStrategy`:** the new strategy declines (`calculateScene` → `null`) whenever its condition fails, and it goes **after** the dialog and sheet strategies and before the list-detail one. It takes every route of a tab that has a list, tagged or not: declining for an untagged one (Settings, the composer) loops, because the panel gets its Home Space width back, the dialog strategy takes the route, and the workspace returns under it.
4. **Full Space only on user intent.** Start mode stays Home Space. Workspace mode starts from the system title-bar control, the Theater button, or the Full Space button at the end of the navigation capsule (`nubecita-wexz`), which PR 3 can reuse as its "Spread out" action. Leaving Full Space by any route collapses cleanly.
5. **Play XR quality:** 16:9 or 9:16 screenshots with each side between 720 and 7,680 px (Play Console's upload form; it refuses the 8:5 its Help page names), 56dp minimum targets (already enforced by a token), no Orbiter covering content, panels inside `clampToMaxSafePanelSize`, and Home Space ⇄ Full Space without losing state.
6. **Optical see-through specifics (XREAL Aura):** on an additive display black renders as *transparent*, and Theater Mode cannot darken the room (S6(4)). The Aura reports `ADDITIVE` blending, so the app never promises a dark room there. The default workspace is **two panels**, and the third panel is opt-in. Three panels fit without a head turn on the Aura, but the wearer still preferred two (§6.1).
7. **Battery first:** extra panels are extra surfaces. The companion panel is opt-in, and hidden panels are removed from composition, never just made invisible.
8. **A dp is not a fixed size in space.** The Aura reports about 1,915 dp per metre and the emulator 800, and both scale the scene by about 1.75. The same 560dp panel is 0.52 m wide on the Aura and 1.22 m on the emulator, at about the same distance. Distances in the room, such as the curve's radius, are defined in metres and converted to dp at runtime. Panel sizes stay in dp, because the layouts inside them do: sized in metres for the Aura, the panels would have under half the dp on the emulator and draw a different layout. A device with another density needs its own size check. Fit results from the emulator do not carry over to the glasses.

---

## 4. Proposed design

### 4.1 Curved workspace: `SpatialWorkspaceSceneStrategy` (goal 1)

```
Full Space, workspace on:
  Subspace {
    SpatialCurvedRow(curveRadius = /* 1.0 m → dp */, scale = /* text size, see below */) {
      SpatialPanel   [A]  list pane of the active tab      resizable, z = 0
      SpatialMainPanel [B] the shell: detail / sub-routes   system-resized, z = 0, nav Orbiter
      SpatialPanel   [C]  companion (opt-in)               fixed size, z = -Δ (slightly back)
    }
  }
Home Space / not XR: the strategy declines, so today's ListDetailSceneStrategy runs.
```

- **Panel A** holds the entry tagged `listPane` (Feed timeline, Search results, Notifications, Chats list). **Panel B** is the main window. It renders the `detailPane` entry or, when nothing is selected, the **existing `detailPlaceholder`** (Search's Explore pane, etc.), so no new placeholder UI is needed. Sub-routes without pane metadata (Settings, Composer) render in B, and so does a second `listPane` entry, such as the account's own profile opened from a notification.
- **Panel C (companion)** is Notifications or a pinned feed, chosen in Settings. It is a lightweight screen with no back stack of its own. A tap pushes onto `MainShellNavState`, so the target opens in B.
- **Radius:** the library default of 825dp is about 1.0 m on the emulator but only 0.43 m on the Aura, before the system's own scaling, so the same row bends much more there. PR 3 converts a radius in metres instead: 1.0 m. The Aura then scales the scene by about 1.75, which puts the centre of the curve where the wearer is, 1.73 m away. The wearer saw no difference between 1.0 m and 0.43 m (§6.1).
- **Text size:** the smallest comfortable text on the Aura was 18sp, and post text is 17sp. PR 3 scales the whole row, `max(1, dpPerMeter × 1.1 / 1915)`, so layouts keep their dp widths: 1.1× on the Aura and unchanged on the emulator, where text is already larger. Post text was good to read on the glasses with 1.1 (§6.2).
- **Z hierarchy:** A and B at z = 0, C pushed back slightly. Positive z is towards the viewer. The lightbox sits *forward* of the row (§4.3). While a video is open, its layout replaces the row (§4.2). The Δ values are tuned on device (spike S6).
- **Move and resize:** `.resizable` on A, from 360×480dp to 840×880dp (the sizes tried on the glasses). C has a fixed size: with three panels the row is already at its widest. It needs a custom `ResizePolicy`: the system's own resizes the panel without telling the row, and A would cover B. The size is kept for the session. B's size is handled by the system. `.movable()` stays **off** in v1, because the curved row *is* the layout and the SDK does not persist positions. A follow-up could reconsider it with a custom `MovePolicy` and persisted offsets: the wearer looked for a way to move the row, and found it a little low (§6.2).
- **Nav Orbiter:** `SpatialScaffold`'s capsule stays attached to B. On a wide row its `CenterStart` position falls between A and B, where panel A hides it (seen on the emulator, §6.1). PR 3 moves it to `BottomCenter` of B as a horizontal bar, which worked in the spike. It has to stay visible when a detail is open. That gets a screenshot plus a device check. The composer's toolbar takes its place while it is open.
- **State:** entries are still decorated by `MainShellNavState.rememberDecoratedEntries`, and the strategy only chooses *where* `entry.Content()` composes. `SaveableStateHolder` and `ViewModelStore` are CompositionLocal-scoped, and spike S1 confirmed that both hold when an entry moves into a `SpatialPanel` and back (§6.1). Plain `remember` does not survive the move into the panel, so anything a list screen must keep goes in `rememberSaveable` or the ViewModel.
- **Popups from panel A:** a bottom sheet or the expanded search opened from A is drawn over B (§6.1). PR 3 accepts that: they work there, and hosting them in A would need a second implementation of each.
- **`Subspace` lifecycle:** `Subspace` treats `LocalLifecycleOwner` as the activity. It hands the main panel back on dispose only if that owner is not destroyed, and inside a Nav3 entry the owner is the entry. Without the activity's owner around it, opening a photo from the workspace made the whole app disappear.

**Keyboard focus across panels.** Every `SpatialPanel` is its own window, so Compose focus does not move between panels. Hardware keys go to whichever panel has window focus: the system gives it on pinch, gaze or a trackpad click.

- `j`/`k`/`r`/`l` already live on `PostCard`, so they work in whichever panel holds focus.
- Global shortcuts (`/`, Ctrl+N, Ctrl+1–5) are handled at **every panel's root**: the shell passes its handler to each side window (`WorkspaceSideWindow`). They then work from any panel, not only the main window. Back needs the same treatment: without forwarding, neither Back nor `/` did anything while panel A had focus (§6.1).
- New: **F6 / Shift+F6** cycles **logical** focus between A, B, C and the navigation bar, and goes back to the element that had focus there. Not Ctrl+[ / Ctrl+]: on Spanish and Portuguese keyboards the brackets need a modifier of their own. Each panel gets its own `KeyboardFocusAnchors`. The shortcut is listed in `KeyboardShortcutGroups`.
- Code **cannot** move window focus between panels (S2): the focus requests report success and nothing changes. So `WorkspaceKeyRouter` keeps the chosen panel itself and forwards keys to that panel's `rootView.dispatchKeyEvent`. It also takes Compose focus off the content of the other panels, which the system does not do, and `LocalWindowInfo` counts the chosen panel as focused, because content such as the composer waits for that before it focuses its text field. Text from the on-screen keyboard still goes to the panel with window focus.

### 4.2 Video layout and spatial audio (goal 2)

Modelled on YouTube's Full Space player, which was measured on the Aura (§6.1). When the video route (`VideoPlayerRoute` and the vertical video feed) opens in workspace mode, the strategy swaps the row for this layout. Closing the video brings the row back.

| Part | Content | Size (m) | Offset from the video's centre (m) | Turned |
|---|---|---|---|---|
| Video | The player, 16:9 letterbox | 0.94 × 0.53 | 0 | – |
| Left pane | The post, its actions and the comments. This is **B** (`SpatialMainPanel`) in a new slot | 0.24 × 0.30 | x −0.45, z +0.36 | 45° inwards |
| Right pane | More videos, as still images only | 0.24 × 0.30 | x +0.45, z +0.36 | 45° inwards |
| Controls | Title, play/pause, seek, volume, settings, close | 0.33 × 0.12 | y −0.25, z +0.27 | 24° up |

The values are in activity-space metres and are starting points. The system then scales the whole scene (about 1.75× on the Aura). Panes and controls sit in front of the video's plane, which is also the only order that works: a surface placed forward still draws behind the panels.

- **The panes come and go with the controls.** They appear and hide together, by the same rule as today's player controls, which leaves only the video on screen. Hidden panes leave composition. The list panel A is hidden while a video is open and keeps its state.
- **The vertical video feed opens in the same cinema** (PR 11), and only in Full Space. The player gets the feed as a queue: "Up next" on the right in the feed's order, Previous and Next in the controls (keys N and P), and bookmark and share next to the post. It stops at the end of a video, as the player does, and doesn't go on by itself. The flat feed stays in Home Space and on every other device.
- **Turning your head for the panes is fine.** Seen straight on, they start just outside the video's edges. YouTube makes the same choice.
- **Comments stay readable:** they replace the bottom sheet in this layout. That closes openspec task 3.2 in a better way than `SupportingPaneSceneStrategy`.
- **Flat by default, with a "Curved screen" switch**, in the first version. The switch is in the player's settings in Full Space only, starts off, and is remembered. The curve's radius equals the video's width, which is what YouTube's curve measures as (§6.1).
- **Surface:** one `SurfaceEntity` for both shapes, `Shape.Quad` when flat and `Shape.CustomMesh` when curved. `CustomMesh` is restricted API, so it lives in one small file, the only one with `@file:SuppressLint("RestrictedApi")`. If a library update breaks it, the switch is removed and flat is unaffected. Found while building PR 7, on the emulator: a `CustomMesh` is drawn scaled by the `Quad` set before it, so a 1×1 `Quad` goes first, and it has no hit area, so a clear `Quad` across its opening takes the clicks. The single-player coordinator in `:core:video` needs a surface-binding seam.
- **`nubecita-0639`** (curved Theater screen) closes with PR 7 through the switch.
- **No picture-in-picture from Full Space:** the system accepts the request and does nothing with it (emulator), so the cinema has no pop-out button. It works from Home Space.
- **`Subspace` never stops observing the lifecycle it is given.** With the activity's, every closed screen stays in memory. `ActivitySubspace` gives it one that ends with it.
- **See-through glasses:** black areas around the video show the room on an additive display. `preferredPassthroughOpacity = 0` does nothing visible on the Aura, and the system goes on reporting 1.0 (S6(4)). Theater Mode there means "only the video", and its copy must not mention a dark room.
- **Spatial audio (PR 8) is optional.** YouTube plays plain stereo on the Aura. S4 found that `USAGE_MEDIA` is accepted and that the anchor can move between panels live. The provider must be set when the ExoPlayer is built, though, and it needs an activity-tied XR `Session`, while `SharedVideoPlayer` is process-scoped. PR 8 ships only if that lifetime problem has a clean answer and it sounds better on the glasses. Otherwise the system default stays.

### 4.3 Spatial lightbox and depth (goal 3)

- **No stereo.** rc01 can display side-by-side or top-bottom content through `SpatialExternalSurface`, but `app.bsky.embed.images` carries no stereo metadata. Guessing from aspect ratio would split ordinary panoramas in half. Rejected until Bluesky has a stereo or spatial media lexicon.
- **No `Volume` and no glTF.** `Volume` does not exist in rc01, and glTF is a heavy asset pipeline that is out of scope.
- **What to ship:** the media viewer (`feature/mediaviewer/impl/MediaViewerScreen.kt`) stays in the main panel, which moves 0.1 m forward and has its background cleared, so only the photo shows.
- **The post's other photos are in a strip below the open one** (`PhotoStrip`), a Material 3 carousel between the photo and its card, as in the Android XR spatial UI guide. Selecting or dragging in it turns the page. First built as pictures looking out from behind the photo, 0.12 m further back. On the glasses those competed with swiping as a second way to page, and a wide photo hid them (§6.2).
- **The photo can be resized** by the handle at its panel's corners, from 0.6 to 1.5 times the normal size. The panel keeps its shape and the size stays while paging. The panel is larger than most photos, so the handle is away from a tall one; the wearer had no objection to that.
- **Why not `SpatialElevation` and feathering on the photo,** as first planned: `SpatialElevation` puts its content in another window, which breaks the pager's swipe, zoom, keys and the shared element, and `SpatialFeatheringEffect` doesn't work on panels.
- **Details and input:** `PostDetailsOverlay` (author, text, engagement) moves to a card in a bottom Orbiter (PR 6), dark in both themes. It waits for the opening transition, because the shell's navigation bar is there until then. Zoom (`ScrollZoom.kt`) and keys (`MediaViewerKeys.kt`) don't change.

### 4.4 Context-aware Orbiters and assistant semantics (goal 4)

- **`NubecitaOrbiter`** in `:designsystem/spatial` is one helper with an RTL-aware `EdgeAlignment.Outside` gap. It replaces the hand-written math in `SpatialScaffold` and `BottomControlsOrbiter`.
- **Composer** (`feature/composer/impl/ComposerScreen.kt`): in workspace mode it renders in B, or in a `SpatialDialog`, instead of `AdaptiveDialogSceneStrategy`'s `Dialog`. An `Orbiter` inside a plain `Dialog` crashes (S5, §6.1), so the toolbar must never move to an Orbiter while the composer is still in that `Dialog`. Its toolbar (grapheme counter, language and audience pills, media/GIF pickers) moves to a bottom `NubecitaOrbiter`. While the on-screen keyboard is up the toolbar goes back into the panel: on the emulator the keyboard opens in the same place and covers it. In Home Space and on phones, nothing changes.
- **Media viewer and dialogs:** as in §4.3. Confirmation dialogs (`ComposerDiscardDialog`) stay plain Compose `Dialog`s, which XR already raises as spatial dialogs. Audit only: none of them clip on the row.
- **Semantics for Gemini on XR (and TalkBack everywhere):**
  - `PostCard` exposes like, repost, reply, quote and share as **`customActions`**. There are none anywhere in the repo today. This needs a `PostCardSemanticsTest` (JVM compose-ui-test or instrumented).
  - The thread's focus post and screen titles get `heading()`. Today only search, feeds and profile-edit use it.
  - Each panel root gets `Modifier.semantics { paneTitle = … }` (2D), and each panel gets `SubspaceModifier.semanticsSubspace { contentDescription = … }`, so "the panel on the left" maps to "Home timeline".
  - Alt text already reaches `contentDescription` (`PostCardImageEmbed.kt:156,260`, `PostCardVideoEmbed.kt:326`). The audit covers the media viewer, quoted posts and the lightbox.
  - Verify with `uiautomator dump --windows` per panel on the XR emulator, plus Accessibility Scanner on a phone. "Gemini summarizes the visible thread" is a manual journey step on hardware, not something we can assert in a test.

---

## 5. Testing strategy

- **Decisions are pure functions.** `workspaceListIndex(paneRoles)`, `spatialWorkspaceMetrics(…)` and `orbiterOffset(edge)` have JUnit 5 tests in `:app` and `:designsystem`. The strategy's `calculateScene` returning null outside Full Space gets the same unit test shape as the dialog strategy.
- **Screenshots** (layoutlib renders no `Subspace`): they cover panel *contents* and the Home Space fallback through `LocalSpatialSessionEnvironment`, and they prove phone, foldable and tablet baselines are byte-identical. Baselines come through the `update-baselines` bot, never from a local regeneration.
- **XR emulator journey:** `xr_spatial_shell.journey.xml` gains a "Workspace" section (row layout, panel resize, focus cycling, companion toggle, Home ⇄ Full round trip keeping scroll). Fit, comfort, audio and power steps run on hardware (Galaxy XR / XREAL Aura).
- **Measuring panels:** `adb shell dumpsys spf_cpm` prints the position, rotation, scale and pixel size of every panel, for our app and others. Use it to check spatial layouts instead of judging screenshots by eye.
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

### 6.1 Results so far

Run on 2026-12-23 on the `Nubecita_Bench_XR` emulator: bench debug build, `androidx.xr.compose` 1.0.0-rc02, two panels (list in a `SpatialPanel`, detail in `SpatialMainPanel`) in a `SpatialCurvedRow`. The second round (S2 with three panels, S3–S5) used a standalone test app on the same emulator. The Aura results are listed separately below.

| # | Status | Result |
|---|---|---|
| S1 | **Yes** | The Feed entry kept its `rememberSaveable` value, `ViewModelStore` and scroll position on Home → Full → Home, and an open post stayed open on exit. Switching tabs in Full Space also restored the Feed. `movableContentOf` does **not** carry an entry into the panel: the entry is disposed and entered again, so plain `remember` values are lost on the way in (they survived the way out). No duplicate-key crash |
| S2 | **Yes, except a physical keyboard** | With two panels, hardware keys go to the panel that was clicked last. With the list panel focused, Back and `/` did nothing. An `OnUnhandledKeyEventListener` on the panel's view that sends Back to the back dispatcher and other keys to the main window's `rootView.dispatchKeyEvent` fixed both. With three panels, code could not move window focus, but forwarding keys to a chosen panel worked. Not tested: a physical keyboard (keys were sent with `adb`) |
| S3 | **Renders; power not measured** | A real H.264 clip played on flat and curved surfaces between two side panels, with no dropped frames on the emulator. Both shapes also render on the Aura without a crash. A `SurfaceView` in a `SpatialPanel` was checked only with drawn frames |
| S4 | **Works, with a lifetime problem** | `USAGE_MEDIA` is accepted. The provider is fixed when the player is built, but the anchor can move live. It needs an activity-tied XR `Session` (§4.2). By ear on the Aura, sound anchored to the right pane came from the right, but sound anchored to the left pane came from the middle |
| S5 | **Yes: it crashes** | An `Orbiter` inside a plain Compose `Dialog` throws a `ClassCastException`. Inside `SpatialDialog` it attaches. Nothing we ship does this today |
| S6 | **Measured** | Sizes, text, tones and passthrough are listed under "S6 results" below. Photos through the lens were dropped (S6 deliverable 3), and nothing was judged outdoors |

Layout notes from the same run:

- 480dp + 680dp panels at 720dp tall did not fit the emulator's view. 400dp + 560dp at 600dp tall, with a 24dp gap, did. No three-panel row fitted there. None of this predicts the Aura (§3, item 8).
- Bottom sheets (the Lists picker) and the expanded search opened from the list panel are drawn over the main panel.

**On the XREAL Aura (2026-12-27).** Android 14, spatial API 5, test app and YouTube XR 1.94.08, measured with `dumpsys spf_cpm`.

| Measurement | Value |
|---|---|
| Display blending | `ADDITIVE`: black is see-through |
| Density | about 1,915 dp per metre (emulator: 800) |
| Recommended content box | 0.96 × 0.51 m = 1,836 × 980dp |
| Two panels, 400 + 560dp | 30° wide, fully in view (about 69° on the emulator) |
| Three panels, 360 / 520 / 360dp | 39° wide, all three seen "easily" while looking at the middle one |
| Video at YouTube's size | 1.65 × 0.93 m after scaling, 1.7 m away, 52° wide |

- **YouTube's layout:** the sizes and offsets in §4.2 are YouTube's. Its panes are 456 × 570dp and its controls 640 × 230dp. The test app reproduces the same pixel sizes. Panes and controls were always shown or hidden together, but whether a timer or the wearer hid them is not known.
- **YouTube's curve:** a "Curved screen" switch in the player settings. The radius is not reported by the system. Fitted from one capture, it is about 1.0× the video's width (plausible range 0.8–1.3×). The panes were further out in that session, but the video was also larger, so the cause is not known.
- **Tilt:** Full Space content follows where the window was placed. The test app once opened tilted by 19°.
- **Moving B to the left slot** and back, and leaving it out while the panes are hidden, kept its content's state on the emulator. Not checked on the Aura.
- **Still open:** long-session comfort, outdoor backgrounds, spatial audio on the left, battery (flat against curved), and most of what a Bluetooth keyboard does (§6.3). Bright indoor light, the third panel and the on-screen keyboard were tried with the finished stack (§6.2).

**S6 results (2026-12-27).** One wearer, seated indoors in daylight with a TV behind the panels. Build `UXP4.261122.001.O5` (17117622). The test app asked 18 questions inside the glasses. Angles come from `dumpsys spf_cpm`, with the scene 1.73 m away and scaled by 1.75.

| Check | Size | Answer |
|---|---|---|
| Two panels, 400 + 560 × 600dp | 30° × 18° | Seen easily. **Preferred for 20 minutes of browsing** |
| Two panels, 480 + 680 × 720dp | 36° × 22° | Seen easily |
| Two panels, 600 + 840 × 800dp | 44° × 24° | Seen easily |
| Three panels, 360 / 520 / 360 × 600dp | 39° × 18° | Seen easily |
| Three panels, 400 / 560 / 400 × 600dp | about 42°, from the layout | Seen easily |
| Row radius 0.43 m against 1.0 m | 30° both | The same |
| Smallest comfortable text | 18sp (0.54°), dark and light theme | Choices were 11, 12, 14, 16, 18, 20 and 24sp |
| Darkest tone that is easy to read | `surfaceContainer` `#171A1D`, relative luminance 0.010 | Given in 3 of 4 tries; `surfaceContainerHigh` once |
| Darkest tone that looks solid | `surfaceContainerHighest` `#2C2E32`, relative luminance 0.027 | |
| `preferredPassthroughOpacity = 0` | The system reports 1.0 back | No visible change |
| Flat or curved video | 1.0 m radius | Curved. The switch still starts off, as decided earlier |
| Tapping the video | | Hides and shows the panes |
| Controls below the video (§4.2) | | Good position |
| Sound anchored to the left pane, then the right | | "Middle", then "Right". The left side is not confirmed |

**S6 deliverables** (written into this doc):

1. **Angular footprint bounds: done.** Activity-space metres on the Aura, with the dp that the code uses:

   | Constant | Value | Basis |
   |---|---|---|
   | List and detail width | 0.21 m and 0.29 m (400 and 560dp) | Preferred size |
   | Panel height | 0.31 m (600dp) | Preferred size |
   | `panelMinWidth` | 0.19 m (360dp) | Narrowest panel tried |
   | `panelMaxWidth` | 0.44 m (840dp) | Widest panel tried |
   | `maxRowWidth` | 0.76 m (1,464dp, 44°) | Widest row tried. It fitted easily, so the real limit is higher |

   Widths are before the text enlargement in §4.1. **Rule for panel C:** offer it only when all three panels fit in `maxRowWidth`, and keep it off by default.
2. **Minimum surface tone in Full Space: done.** The darkest tone allowed is dark-scheme `surfaceContainer` (`#171A1D`, relative luminance 0.010). Today's canvas is `surface` (`#090B0E`, 0.003), which was not easy to read over the room. PR 3 raises the whole dark surface ladder in Full Space from one place, so that insets on `surfaceContainerLow` do not end up more see-through than their panel. `docs/design-system/surface-roles.md` records it as an XR exception in the same PR. Roots, Orbiters and dialogs that must look solid use `surfaceContainerHighest`. The light theme showed no problem indoors, in bright light either (§6.2).
3. **Evidence: won't do** (2026-12-30, `nubecita-l8ls.16`). The plan asked for photos through the Aura's lens, in light and dark theme. The dark tones have since been decided and shipped from hands-on tests on the Aura (deliverable 2 and §6.2), and the text here and in `docs/design-system/surface-roles.md` explains them, so the photos would only illustrate it. Don't use a screen capture to judge a dark tone: the system draws it over a camera image, so dark tones look solid in it.
4. **Theater Mode on see-through glasses: done.** `preferredPassthroughOpacity = 0` does nothing visible. PR 7 adjusts Theater Mode's copy and behaviour on optical see-through devices.

### 6.2 The finished stack on the Aura (2026-12-28)

One wearer, indoors, build `UXP4.261122.001.O5`, with the offline bench build of the stack installed beside the real app. Seven rounds of questions, answered in the wearer's own words or, for the last three rows, with one "all good" for the round. No crash. LeakCanary found no leak after the video rounds.

| Part | Answer |
|---|---|
| Two panels, dark theme | Text, scrolling, gestures and the navigation bar are good, and a post opens on the right while the feed stays. The panels appeared "a little low"; the system chooses the height at each launch |
| Composer | The on-screen keyboard covers neither the text nor the toolbar. The toolbar's height and distance are good. Attaching a photo works |
| Video | Size, distance and controls are good. Seeing the panes takes a slight turn of the head, as in YouTube. Flat and curved are both liked: **it starts flat and keeps the switch** |
| Vertical videos | Good, stopping at the end included. **The seek bar is not:** the handle doesn't follow the finger from the press, and jumps back on release (`nubecita-6wzj`; the player's own, not only in XR) |
| Photos | Good, except the neighbouring photos, replaced by the strip (§4.3) |
| Photo strip and resizing | All good, and dragging the strip works, which the emulator can't show |
| Third panel | All good: reading, comfort, opening a post from it, a feed in place of notifications |
| Bright room, light theme, feed panel's handle, a profile's video | All good |

**Not checked:** a Bluetooth keyboard (partly checked since, §6.3), TalkBack and Gemini with the post actions, battery with a flat against a curved video, and outdoors.

**Follow-ups:** the seek bar (`nubecita-6wzj`), a way to move the row (§4.1), and the XR library's abort when the app is dismissed over an open video (`nubecita-l8ls.13`).

### 6.3 The last fixes on the Aura (2026-12-30)

The same wearer and build, with 1.407.0 installed from Play. The last PR of the stack fixed six things, checked here against screen recordings. No Nubecita crash.

| Fix | Result |
|---|---|
| The strip follows the photo | Swiping there, back and there again always ends on the right photo. On the way the strip moves twice (`nubecita-l8ls.17`) |
| Skip after Next | Good. Eight videos chosen in Up next, with skip pressed one or two seconds after each: every one skipped from its own position |
| Shift+Tab in the photo viewer | Good, with a Bluetooth keyboard: the photo stays, and the focus moves between Close and Save. The white focus ring can't be seen over a white photo (`nubecita-zdjo`, not only in XR) |
| A reply that is open while entering Full Space | Not reachable by hand on the Aura: the composer covers Nubecita's button, and the system's window bar offers only Follow and Minimize. Automated test only |
| Up next's retry, and Retry followed by Next | Automated tests only |

Also seen: when the cinema changes to a video of another shape, the old picture is stretched into the new shape for about a third of a second (`nubecita-l8ls.18`).

**Not checked:** a skip before the new video has started, the arrow keys and Esc in the photo viewer with a Bluetooth keyboard, and selecting a photo in the strip or dragging the strip in this release (dragging was good on 2026-12-28).

**For the next check with keys:** without a keyboard attached, the viewer's focus handling is off, so keys sent with `adb shell input` prove nothing. `am get-config` has to say `qwerty`, not `nokeys`.

---

## 7. PR stack (`gh stack`, one release)

This doc's own changes are the top PR of the stack, so that everything lands together. Close `nubecita-h6kf` and archive `android-xr-readiness` separately.

Each child gets **lint on its touched modules**. The top of the stack gets the full gate (`:app:assembleDebug`, lint on all touched modules, compose-expert review of `git diff origin/main...HEAD`).

| PR | Title | Scope | Acceptance criteria | Tests / verification |
|---|---|---|---|---|
| 1 | `chore(xr): extract NubecitaOrbiter` | `NubecitaOrbiter` replaces the hand-written offsets in `SpatialScaffold` and `BottomControlsOrbiter` | No visual change | `orbiterOffset` unit tests. Existing XR screenshots unchanged. `xr_spatial_shell` Full Space steps |
| 2 | `feat(a11y): post custom actions, headings and pane titles` | `PostCard` `customActions`, `heading()` on thread focus post and titles, `paneTitle` on list-detail panes | TalkBack can like/repost/reply from the actions menu. No layout change | `PostCardSemanticsTest`. Screenshots unchanged. TalkBack pass on a phone |
| 3 | `feat(xr): curved two-panel workspace in Full Space` | `SpatialWorkspaceSceneStrategy` (A list \| B main), `SpatialCurvedRow` with its radius from metres, nav Orbiter moved, "Spread out" action. Sizes, tones and text scale from the S6 deliverables | Full Space: list and detail as two curved panels. Home Space, phones and foldables identical. Home ⇄ Full keeps scroll and ViewModels | `workspaceListIndex` + strategy-declines unit tests. Foldable retention journeys. New journey section |
| 4 | `feat(xr): resizable panels and keyboard focus across panels` | `.resizable` on A, `WorkspaceKeyRouter`, per-panel `KeyboardFocusAnchors`, panel-cycle shortcut in the Shortcut Helper | Global shortcuts work from either panel. Cycling moves focus (or the S2 fallback is documented). Resize min/max respected | `KeyboardShortcutsTest` extended. Journey: Bluetooth keyboard on emulator / Aura |
| 5 | `feat(xr): opt-in companion panel` | Panel C (Notifications \| pinned feed), Settings toggle (es-419/pt-BR strings), z pushed back | Off by default. A tap opens the target in B. Removed from composition when off | Settings VM unit test. Screenshots for the setting. Aura FoV check (S6) |
| 6 | `feat(xr): composer and media chrome in Orbiters` | Composer in B with toolbar Orbiter; media viewer `PostDetailsOverlay` Orbiter | Nothing clipped or overlapping in Full Space. Home Space and phones unchanged | Composer and media-viewer screenshots (non-XR unchanged). `composer` + `media_viewer` journeys |
| 7 | `feat(xr): cinema layout for video` | §4.2: video in the centre, post and comments left, more videos right, controls below, all shown and hidden together. "Curved screen" switch (es-419/pt-BR strings), off by default and remembered. Closes `nubecita-0639` | Opening a video in Full Space shows the layout, and closing it restores the row with its state. The switch changes shape without restarting the video. PiP and tabletop unchanged | Placement and mesh unit tests. `video_player_tabletop` + phone `media_viewer` + XR hardware video steps |
| 8 | `feat(xr): panel-anchored spatial audio` | `rememberPointSourceExoplayerAudioOutput` on the video. **Optional: ships only under the conditions in §4.2** | Audio follows the panel when it is resized or moved, and normal audio comes back on close | Hardware only (Galaxy XR / Aura); note in the journey |
| 9 | `feat(xr): spatial lightbox with elevation depth` | Media viewer without its panel, moved forward. Its neighbouring photos are replaced in PR 12 | Carousel swipes, zoom and keys unchanged. Depth only in Full Space | `gallery_lightbox_carousel` journey + XR steps |
| 10 | `docs(xr): workspace journeys and Play XR screenshots` | Update `xr_spatial_shell`, `MarketingScreenshotJourney` XR set, Fastfile crop (one 16:9 box around the row) | New 16:9 store set that shows the workspace | Run the XR store set and check the crops |
| 11 | `feat(xr): vertical video feed in Full Space` | The vertical video feed in the cinema of §4.2, as a queue. In the stack before PR 10, whose journeys and screenshots cover it | Trending and profile videos open in the cinema in the feed's order. Closing goes back to where it was opened. Home Space and phones unchanged | Queue unit tests, screenshots, `xr_spatial_shell` |
| 12 | `feat(xr): strip of photos and a resizable photo viewer` | §4.3: a strip of the post's photos below the open one, in place of the neighbours, and a resize handle | Selecting in the strip and paging follow each other. The size stays while paging. No strip for one photo | Unit tests for the sizes, screenshots of the strip, `xr_spatial_shell` |
| 13 | `docs(xr): update spatial epic with headset results and video layout` | This doc | | |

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
| `nubecita-l8ls.2` | PR 1: `NubecitaOrbiter` |
| `nubecita-l8ls.3` | PR 2: a11y custom actions, headings, pane titles |
| `nubecita-l8ls.4` | PR 3: curved two-panel workspace (blocked by .1 for S6, and .2) |
| `nubecita-l8ls.5` | PR 4: resizable panels + keyboard focus |
| `nubecita-l8ls.6` | PR 5: opt-in companion panel |
| `nubecita-l8ls.7` | PR 6: composer and media chrome in Orbiters |
| `nubecita-l8ls.8` | PR 7: cinema layout for video, with the curved switch (supersedes `nubecita-0639`, linked as related) |
| `nubecita-l8ls.9` | PR 8: panel-anchored spatial audio (optional) |
| `nubecita-l8ls.10` | PR 9: spatial lightbox |
| `nubecita-l8ls.11` | PR 10: journeys + Play XR screenshots |
| `nubecita-l8ls.12` | PR 11: vertical video feed in Full Space |
| `nubecita-l8ls.13` | Bug in the XR library: abort when the app is dismissed over an open video (waits for a newer SceneCore) |
| `nubecita-l8ls.14` | PR 12: photo strip and resizing |
| `nubecita-l8ls.15` | Fixes from the final review (§6.3) |
| `nubecita-l8ls.16` | Photos through the Aura's lens: won't do (S6 deliverable 3) |
| `nubecita-l8ls.17` | Bug: the photo strip moves twice when the photo is swiped |
| `nubecita-l8ls.18` | Bug: the cinema stretches the old picture when the next video has another shape |

Still to do before the stack starts: close `nubecita-h6kf` and archive `openspec/changes/android-xr-readiness`. Its open tasks 3.3, 4.4 and 5.4 are covered by this epic's journey and verification steps.
