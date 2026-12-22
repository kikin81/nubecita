#!/usr/bin/env bash
# Pulls Play's adaptive app quality guidelines (overview, Tiers 1-3 and the
# Tier 1 experiences Nubecita targets) from the Android CLI knowledge base into
# docs/references/adaptive-app-quality/, which is gitignored: the text is
# Google's, so the repo keeps only the requirement index in
# openspec/changes/adaptive-quality-tier-1/design.md, which cites these URLs.
#
# Usage: scripts/fetch-adaptive-quality-guidelines.sh
# Needs the `android` CLI (https://developer.android.com/tools/agents).
set -euo pipefail

if ! command -v android >/dev/null 2>&1; then
  echo "error: the 'android' CLI is not on PATH; install it from https://developer.android.com/tools/agents" >&2
  exit 1
fi

out="$(git rev-parse --show-toplevel)/docs/references/adaptive-app-quality"
mkdir -p "$out"

base="kb://android/docs/quality-guidelines"
pages=(
  "overview|$base/adaptive-app-quality"
  "tier-3|$base/adaptive-app-quality/tier-3"
  "tier-2|$base/adaptive-app-quality/tier-2"
  "tier-1|$base/adaptive-app-quality/tier-1"
  "experience-desktop|$base/adaptive-app-quality/experiences/desktop"
  "experience-foldables|$base/adaptive-app-quality/experiences/foldables"
  "experience-stylus|$base/adaptive-app-quality/experiences/stylus"
  "experience-camera-audio|$base/adaptive-app-quality/experiences/camera-audio"
  "experience-widgets|$base/widget-quality"
  "experience-xr|$base/android-xr/index"
)

for entry in "${pages[@]}"; do
  name="${entry%%|*}"
  url="${entry#*|}"
  # The CLI prints index-loading chatter before the page; keep from the title on.
  android docs fetch "$url" | sed -n '/^Title:/,$p' >"$out/$name.md"
  printf '%-26s %5s lines  %s\n' "$name" "$(wc -l <"$out/$name.md")" "$url"
done

date -u +%Y-%m-%dT%H:%M:%SZ >"$out/FETCHED_AT"
echo "Saved to $out"
