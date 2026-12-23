#!/usr/bin/env bash
#
# Guard: every alert dialog on the phone app goes through the :designsystem
# wrapper net.kikin.nubecita.designsystem.component.NubecitaAlertDialog, never a
# raw Material 3 `AlertDialog(` call.
#
# Why: on a foldable in tabletop posture a raw AlertDialog is centred on the
# screen, which puts it across the hinge (Play's Foldables_Postures test). The
# wrapper moves the dialog window to the half above the hinge. A raw call
# silently brings the bug back (nubecita-96l4.2.1).
#
# Scope: tracked production Kotlin (`*/src/main/**/*.kt` and the offline
# `*/src/bench/**/*.kt` source sets) except the wrapper itself and `wear/`,
# whose AlertDialog is Wear Material's and has no hinge to avoid. Comment and
# KDoc lines are skipped. `BasicAlertDialog(` is not matched; put
# `Modifier.dialogOffHinge` on its card instead. Exits non-zero with the
# offending file:line list.
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$repo_root"

wrapper='designsystem/src/main/kotlin/net/kikin/nubecita/designsystem/component/NubecitaAlertDialog.kt'

# git grep exits 0 on a match, 1 on no match, and >1 on a real error. Only 1 is
# clean; an error must fail the hook rather than read as "no violations".
set +e
matches="$(
  git grep -nE '(^|[^A-Za-z0-9_])AlertDialog[[:space:]]*\(' \
    -- '*/src/main/*.kt' '*/src/bench/*.kt' ":(exclude)$wrapper" ':(exclude)wear/*'
)"
status=$?
set -e
if [ "$status" -gt 1 ]; then
  echo "✖ check_alert_dialogs: git grep failed (exit $status)" >&2
  exit "$status"
fi

violations="$(printf '%s\n' "$matches" | grep -vE '^[^:]+:[0-9]+:[[:space:]]*(//|\*|/\*)' | grep -v '^$' || true)"

if [ -n "$violations" ]; then
  cat >&2 <<'MSG'
✖ Raw AlertDialog call(s) found.

Use net.kikin.nubecita.designsystem.component.NubecitaAlertDialog: same
parameters and defaults as Material 3's AlertDialog, and it keeps the dialog
off the hinge of a foldable in tabletop posture.

Offending call sites:
MSG
  printf '%s\n' "$violations" >&2
  exit 1
fi
