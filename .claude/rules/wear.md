---
paths:
  - "wear/**"
  - "core/wear-contract/**"
  - "core/wear-sync/**"
---

# Wear OS

Follow `docs/wear-testing.md`: it has the emulator pass, the bench scenarios that reach every watch state without a phone (`--es scenario <name>`), and the definition of done for a Wear PR.

- The watch talks to the network only through the phone. `:core:wear-contract` is the versioned contract between them, `:core:wear-sync` the phone side, `:wear:data` the watch side.
- Install the bench build by serial, never with a Gradle `install…` task.
- `adb shell input text` never reaches the app on a watch; use `scripts/wear-type-keys.py`.
- Launch like the launcher does (`-a android.intent.action.MAIN -c android.intent.category.LAUNCHER`), or reopening the app stacks a second activity.
- Wear Compose Material 3 only, no phone Material 3. Journeys are in `wear/app/src/journeysTest/`.
