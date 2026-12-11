#!/usr/bin/env bash
#
# Render the Play feature graphic from feature_graphic.html:
#
#   fastlane/screenshot_assets/render_feature_graphic.sh
#
# Input : feature_graphic.html, the app's fonts (designsystem/src/main/res/font)
#         and two raw en-US captures of the marketing scenario:
#           phoneScreenshots/06_chat.png                    (lane `screenshots`)
#           foldableScreenshots/4x3-unfolded/05_big_screen.png
#                                                           (lane `screenshots_store_set`)
#         The captures are git-ignored; run those lanes first on a fresh clone.
# Output: fastlane/metadata/android/en-US/images/featureGraphic.png
#         1024 x 500, 24-bit PNG, no alpha, which is what Play asks for.
#
# The page is laid out by a browser, not generated: the words are type set in
# the app's fonts and the screens are the app's own captures. The script stops
# rather than write a wrong image when a font or a capture does not load, and
# checks the result's size, its alpha channel and that the background runs to
# every edge.
#
# No lane uploads this image (every `supply` call sets skip_upload_images); it
# is uploaded by hand in Play Console, with a promote.
#
# Requires Google Chrome or Chromium (set CHROME to the binary if it is not
# found) and ImageMagick 7 (`magick`).
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
IMAGES="$(cd "$HERE/../metadata/android/en-US/images" && pwd)"
PAGE="$HERE/feature_graphic.html"
OUT="$IMAGES/featureGraphic.png"

die() { echo "render_feature_graphic: $*" >&2; exit 1; }

find_chrome() {
  if [[ -n "${CHROME:-}" ]]; then echo "$CHROME"; return; fi
  local candidate
  for candidate in \
    "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome" \
    "/Applications/Chromium.app/Contents/MacOS/Chromium" \
    google-chrome google-chrome-stable chromium chromium-browser; do
    if [[ -x "$candidate" ]] || command -v "$candidate" >/dev/null 2>&1; then
      echo "$candidate"; return
    fi
  done
  die "no Chrome or Chromium found; set CHROME to the binary"
}

CHROME_BIN="$(find_chrome)"
command -v magick >/dev/null 2>&1 || die "ImageMagick 7 (magick) is required"

for input in \
  "$IMAGES/phoneScreenshots/06_chat.png" \
  "$IMAGES/foldableScreenshots/4x3-unfolded/05_big_screen.png" \
  "$HERE/../../designsystem/src/main/res/font/fraunces.ttf" \
  "$HERE/../../designsystem/src/main/res/font/roboto_flex.ttf"; do
  [[ -f "$input" ]] || die "missing input: $input"
done

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

chrome() {
  "$CHROME_BIN" --headless=new --disable-gpu --hide-scrollbars --no-first-run \
    --user-data-dir="$WORK/profile" --allow-file-access-from-files \
    --window-size=1024,500 --virtual-time-budget=8000 "$@" "file://$PAGE" 2>/dev/null
}

# 1. The page says whether its fonts and captures loaded.
ready="$(chrome --dump-dom | grep -o 'data-ready="[^"]*"' | head -1 || true)"
[[ "$ready" == 'data-ready="ok"' ]] || die "the page did not load cleanly: ${ready:-no data-ready attribute}"

# 2. Twice the size, then down, for cleaner edges on the small type in the screens.
chrome --force-device-scale-factor=2 --screenshot="$WORK/2x.png" >/dev/null
[[ -f "$WORK/2x.png" ]] || die "Chrome wrote no screenshot"
magick "$WORK/2x.png" -filter Lanczos -resize '1024x500!' -alpha off -strip "PNG24:$WORK/out.png"

# 3. What Play requires, and what went wrong once.
[[ "$(magick identify -format '%wx%h' "$WORK/out.png")" == "1024x500" ]] || die "the image is not 1024x500"
[[ "$(magick identify -format '%[channels]' "$WORK/out.png")" != *a* ]] || die "the image has an alpha channel"
# The background is blue to every edge. A frame or a rounded corner drawn on
# the canvas shows up as dark pixels in the outer 8 px.
for band in 1024x8+0+0 1024x8+0+492 8x500+0+0 8x500+1016+0; do
  blue="$(magick "$WORK/out.png" -crop "$band" +repage -format '%[fx:int(255*minima.b)]' info:)"
  (( blue >= 120 )) || die "the edge band $band is not background (darkest blue channel: $blue)"
done

mv "$WORK/out.png" "$OUT"
echo "Wrote $OUT ($(magick identify -format '%wx%h, %B bytes' "$OUT"))"
