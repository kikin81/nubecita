---
paths:
  - "core/database/**"
  - "wear/data/**"
---

# Room

- Reads return `Flow<T>`; writes are `suspend`. Multi-statement writes are `@Transaction suspend fun`.
- Entities stay behind the repository layer. Each has a same-file `asExternalModel()` returning a `:data:models` type. Features depend on `:core:<domain>` repositories, not on `:core:database` (`RecentSearchRepository` in `:feature:search:impl` is the one existing exception; don't add another).
- A schema change bumps the version, commits the exported `schemas/…/{N}.json`, and adds an `@AutoMigration`, or a manual `Migration` in `Migrations.kt` when AutoMigration can't express the diff. Never edit a JSON for a version already on `main`; a hook blocks it.
