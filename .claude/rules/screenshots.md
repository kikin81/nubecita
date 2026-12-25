---
paths:
  - "**/src/screenshotTest*/**"
---

# Screenshot tests

Preview sources are in `src/screenshotTest/`; baselines are in `src/screenshotTestDefault<Flavor><BuildType>/reference/`. They run as an AGP test suite wired by `configureScreenshotTests()` in `build-logic`, for the debug variant only (`productionDebug` in flavored modules).

- `./gradlew :<module>:validateScreenshots` and `:<module>:updateScreenshots` pick the right variant in every module. `:app` has no alias and CI doesn't check its baselines.
- CI on Linux is the authority. On macOS `validateScreenshots` fails even on a clean `main`.
- Get new baselines from the `update-baselines` PR label. If you regenerate locally, every image in the module is rewritten, mostly with 1/255 antialiasing noise: keep the ones your change altered and `git checkout --` the rest. `scripts/triage-screenshot-failures.py` helps.
- The label pushes a commit to the PR's branch. In a stack, run `gh stack sync` and `gh stack submit` afterwards.
- Keep the screenshot engine at `0.0.1-alpha17` or newer; alpha16 can't load library `R` classes and fails every render.
