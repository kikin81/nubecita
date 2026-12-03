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
# Scope: tracked production Kotlin (`*/src/main/**/*.kt` and the offline
# `*/src/bench/**/*.kt` source sets) except the wrapper
# itself. Comment and KDoc lines are skipped. Exits non-zero with the offending
# file:line list.
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$repo_root"

wrapper='designsystem/src/main/kotlin/net/kikin/nubecita/designsystem/component/NubecitaModalBottomSheet.kt'

# git grep exits 0 on a match, 1 on no match, and >1 on a real error. Only 1 is
# clean; an error must fail the hook rather than read as "no violations".
# `set +e` around the capture keeps this portable (bash 3 on macOS, Linux).
set +e
matches="$(
  git grep -nE '(^|[^A-Za-z0-9_])ModalBottomSheet[[:space:]]*\(' \
    -- '*/src/main/*.kt' '*/src/bench/*.kt' ":(exclude)$wrapper"
)"
status=$?
set -e
if [ "$status" -gt 1 ]; then
  echo "✖ check_modal_bottom_sheets: git grep failed (exit $status)" >&2
  exit "$status"
fi

# Skip comment and KDoc lines. grep -v exits 1 when every line is filtered out,
# which is fine here.
violations="$(printf '%s\n' "$matches" | grep -vE '^[^:]+:[0-9]+:[[:space:]]*(//|\*|/\*)' | grep -v '^$' || true)"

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
