#!/usr/bin/env bash
#
# Composite tablet (tenInch) and foldable screenshots onto the brand backdrop
# with a headline — NO device bezel. frameit ships no modern Android-tablet frame
# (only a 2014 Nexus 9, 4:3), so the tablet marketing treatment is done here
# with ImageMagick instead of frameit. Titles are read from the phone bucket's
# title.strings so phone + tablet stay in sync on one source.
#
# Input : <metadata>/<locale>/images/<bucket>/NN_name.png  (raw captures)
# Output: <metadata>/<locale>/images/<bucket>/NN_name_framed.jpg
#
# Usage: compose_tablet.sh [locale] [bucket] [canvas WxH] [screenshot width]
#   locale            defaults to en-US
#   bucket            directory under images/, defaults to tenInchScreenshots
#   canvas WxH        defaults to 2560x2080 (the tablet set)
#   screenshot width  the capture is scaled to this width; defaults to 2200
# The defaults are the tablet set. The foldable sets (`screenshots_foldable`)
# pass their own bucket and sizes, e.g.
#   compose_tablet.sh es-419 foldableScreenshots/10x16-folded 1560x2660 1200
# Requires ImageMagick 7 (`magick`) — `brew install imagemagick`.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
META="$(cd "$HERE/../metadata/android" && pwd)"
FONT="$HERE/fraunces.ttf"
LOCALE="${1:-en-US}"
BUCKET="${2:-tenInchScreenshots}"
CANVAS="${3:-2560x2080}"
SHOT_W="${4:-2200}"
CANVAS_W="${CANVAS%x*}"
TEN="$META/$LOCALE/images/$BUCKET"
TITLES="$META/$LOCALE/images/phoneScreenshots/title.strings"

# Per-invocation scratch dir so concurrent runs (e.g. two locales on a shared
# machine) can't clobber each other's intermediates. Auto-removed on exit.
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

rm -f "$TEN"/*_framed.png "$TEN"/*_framed.jpg
shopt -s nullglob
for f in "$TEN"/[0-9]*.png; do
  [[ "$f" == *_framed* ]] && continue
  name="$(basename "$f" .png)"
  title="$(grep "\"$name\"" "$TITLES" 2>/dev/null | sed -E 's/.*= *"(.*)";/\1/' || true)"
  if [ -z "$title" ]; then
    echo "skip (no title in title.strings): $name"
    continue
  fi
  W="$(identify -format %w "$f")"
  H="$(identify -format %h "$f")"
  # Rounded corners via a roundrectangle alpha mask.
  magick -size "${W}x${H}" xc:none -draw "roundrectangle 0,0,$((W - 1)),$((H - 1)),36,36" "$WORK/mask.png"
  magick "$f" "$WORK/mask.png" -alpha set -compose DstIn -composite "$WORK/rounded.png"
  magick "$WORK/rounded.png" -resize "${SHOT_W}x" "$WORK/scaled.png"
  # Backdrop (matches the phone Framefile navy background: a Sky-blue radial
  # glow fading to near-black — keeps the white title legible up top and lets
  # the dark-themed screenshot separate from the backdrop), screenshot centered
  # below a top title band. 2560x2080 keeps the ratio under Play's 2:1.
  # Render to a lossless composite first, then JPG-encode below.
  # A title wider than the canvas less a 120 px margin each side (only on the
  # narrower foldable canvases; every tablet title fits) wraps onto two lines
  # at the same size instead of running off the edge.
  title_w="$(magick -font "$FONT" -pointsize 104 label:"$title" -format %w info:)"
  max_title_w=$((CANVAS_W - 240))
  if [ "$title_w" -le "$max_title_w" ]; then
    magick -size "$CANVAS" radial-gradient:'#0A4E8C'-'#000D1F' \
      "$WORK/scaled.png" -gravity north -geometry +0+560 -composite \
      -gravity north -font "$FONT" -pointsize 104 -fill white -annotate +0+180 "$title" \
      "$WORK/composite.png"
  else
    magick -background none -size "${max_title_w}x" -font "$FONT" -pointsize 104 \
      -fill white -gravity center caption:"$title" "$WORK/title.png"
    magick -size "$CANVAS" radial-gradient:'#0A4E8C'-'#000D1F' \
      "$WORK/scaled.png" -gravity north -geometry +0+560 -composite \
      "$WORK/title.png" -gravity north -geometry +0+120 -composite \
      "$WORK/composite.png"
  fi
  # Encode under the repo's 500 KB asset cap — the busier shots (feed list +
  # thread) exceed it at q90. Step quality down from the lossless composite (no
  # compounding re-encode loss) until it fits.
  out="$TEN/${name}_framed.jpg"
  q=90
  magick "$WORK/composite.png" -quality "$q" "$out"
  while [ "$(wc -c < "$out")" -gt 500000 ] && [ "$q" -gt 70 ]; do
    q=$((q - 4))
    magick "$WORK/composite.png" -quality "$q" "$out"
  done
  if [ "$(wc -c < "$out")" -gt 500000 ]; then
    rm -f "$out"
    echo "error: ${name}_framed.jpg is over 500 KB even at q$q; not written" >&2
    exit 1
  fi
  echo "framed: ${name}_framed.jpg  <-  \"$title\"  (q$q)"
done
