## 1. unbookmarkPost (`nubecita-ixc5.1`, stack PR 1)

- [ ] 1.1 `NubecitaAppFunctions.unbookmarkPost` + unit tests (DID URI without a read, handle link resolved, not found, invalid, failure, signed out)
- [ ] 1.2 Service declaration with agent KDoc; id in `AppFunctionAvailabilityGate` and `AppFunctionIdsTest`
- [ ] 1.3 `app_metadata.xml` and display description (en, es-419, pt-BR)

## 2. saveDraft + listDrafts (`nubecita-vpad`, stack PR 2)

- [ ] 2.1 `NubecitaAppFunctions.saveDraft` / `listDrafts` + unit tests (create-only, quote resolution, blank, too long, draft limit, failure, unopenable drafts listed, signed out)
- [ ] 2.2 Serializable return types, service declarations, ids in gate and test
- [ ] 2.3 `app_metadata.xml` and display description (en, es-419, pt-BR)

## 3. Verification

- [ ] 3.1 Bench device pass over `adb shell cmd app_function`: six functions listed, each new one executes, sign-out disables all six
- [ ] 3.2 Real-account checks (non-empty `listDrafts`, a real unbookmark) added to `add-app-functions` task 4.3
- [ ] 3.3 Release run after the stack merges uploads to Play (the only check of the metadata file)
- [ ] 3.4 Archive after `add-app-functions`, and amend its "fixed set of safe functions" requirement to list all six functions
