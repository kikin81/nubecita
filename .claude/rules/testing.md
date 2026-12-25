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
- They run in CI on pushes to `main`, nightly, and on PRs labelled `run-instrumented`. Other PRs only compile them.
