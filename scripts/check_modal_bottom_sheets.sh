#!/usr/bin/env bash
#
# Guard: every modal bottom sheet goes through the :designsystem wrapper
# net.kikin.nubecita.designsystem.component.NubecitaModalBottomSheet, never a
# raw Material 3 `ModalBottomSheet(` call.
#
# Why: a ModalBottomSheet is its own window, and that window swallows a
# hardware Esc key (Play's large-screen Keyboard_Exit test requires Esc to close
# it). The wrapper adds EscapeKeyGoesBack, which sends Esc to the sheet's back
# handling. A raw call silently brings the bug back.
#
# Scope: tracked production Kotlin (`*/src/main/**/*.kt`) except the wrapper
# itself. Comment and KDoc lines are skipped. Exits non-zero with the offending
# file:line list.
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$repo_root"

wrapper='designsystem/src/main/kotlin/net/kikin/nubecita/designsystem/component/NubecitaModalBottomSheet.kt'

violations="$(
  git grep -nE '(^|[^A-Za-z0-9_])ModalBottomSheet[[:space:]]*\(' -- '*/src/main/*.kt' ":(exclude)$wrapper" \
    | grep -vE '^[^:]+:[0-9]+:[[:space:]]*(//|\*|/\*)' \
    || true
)"

if [ -n "$violations" ]; then
  cat >&2 <<'MSG'
✖ Raw ModalBottomSheet call(s) found.

Use net.kikin.nubecita.designsystem.component.NubecitaModalBottomSheet: same
parameters and defaults as Material 3's ModalBottomSheet, plus a hardware Esc
that closes the sheet the way Back does.

Offending call sites:
MSG
  printf '%s\n' "$violations" >&2
  exit 1
fi
