Tracking: bd `nubecita-r2l6` (single PR).

## 1. Build and declaration

- [x] 1.1 Add `androidx.appfunctions` 1.0.0 and its KSP compiler to the version catalog and `:app`
- [x] 1.2 Declare the service, the `appfunctions.v2` property and the app-metadata property in the manifest
- [x] 1.3 Write the app-level description in `res/xml/app_metadata.xml`

## 2. Functions

- [x] 2.1 `BaseNubecitaAppFunctionService` with the three declarations and agent-facing KDoc
- [x] 2.2 `NubecitaAppFunctions`: validation, session check, repository calls, `AppFunctionFailure`
- [x] 2.3 `PostReference`: `bsky.app` link or AT URI to AT URI
- [x] 2.4 `PreparePostIntents` and the `PREPARE_POST` branch in `MainActivity.handleIntent`
- [x] 2.5 `AppFunctionAvailabilityGate` registered as an `AppInitializer`

## 3. Tests

- [x] 3.1 `PostReferenceTest`: accepted forms, rejected look-alikes, size bound
- [x] 3.2 `PreparePostIntentsTest`: untrusted extras
- [x] 3.3 `NubecitaAppFunctionsTest`: each function's success, failure and signed-out paths; cold-process session read
- [x] 3.4 `AppFunctionIdsTest`: pinned ids, gate covers every function

## 4. Gates

- [x] 4.1 `spotlessCheck`, `checkSortDependencies`, `:app:lintProductionDebug`, `:app:assembleDebug`, `:app:testProductionDebugUnitTest`
- [x] 4.2 Device pass on the offline bench build (debug and minified): list, each function, error codes, composer hand-off cold and warm, sign-out disables and sign-in re-enables
- [ ] 4.3 Production build with a real account: `bookmarkPost` writes, `listBookmarkedPosts` returns a non-empty page, quote card loads

## 5. Follow-ups (not this change)

- `unbookmarkPost`
- One shared post-link grammar for `PostReference`, `QuoteLinkDetector` and the deep-link matchers
- Apply to the Connected Apps developer preview
