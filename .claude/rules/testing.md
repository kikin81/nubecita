---
paths:
  - "**/src/{test,testBench,testProduction}/**/*.kt"
  - "**/src/{androidTest,androidTestBench,androidTestProduction}/**/*.kt"
  - "core/testing/**"
  - "core/testing-android/**"
---

# Tests

## JVM

- JUnit Jupiter, Turbine for flows, MockK for mocks. No Robolectric.
- `@ExtendWith(MainDispatcherExtension::class)` installs a `StandardTestDispatcher` as `Main`, so coroutines launched in `init` don't run until `runCurrent()` or `advanceUntilIdle()`.
- For another dispatcher, or to share the scheduler, register it: `@RegisterExtension val ext = MainDispatcherExtension(dispatcher)`, then `runTest(ext.dispatcher) { … }`. A bare `runTest` has its own scheduler and hangs or passes without testing anything.
- `RecordingAnalyticsClient` in `:core:testing` captures analytics events.

## Instrumented

- `HiltTestRunner` replaces `AndroidJUnitRunner`. `MockEngineModule` swaps every network call for a Ktor `MockEngine`. `loadFixture(name)` reads `src/androidTest/assets/fixtures/` of the consuming module.
- CI runs only `:app`'s, and only on PRs labelled `run-instrumented` (`.github/workflows/instrumented.yaml`); nothing runs them on a push to `main`. The nightly sweep runs every module in the matrix of `.github/workflows/instrumented-nightly.yaml`, `:app` included: add a module there with its first instrumented test. PRs only compile them.
- So a PR can break them and stay green. When a screen starts treating guests differently, run its module's instrumented tests on a `Nubecita_Bench_*` emulator before the PR.
- A test device has no session. For a screen that needs an account, replace `AuthBindingsModule` with a signed-in fake: `TestAuthBindingsModule` in `:feature:search:impl` is the pattern.
