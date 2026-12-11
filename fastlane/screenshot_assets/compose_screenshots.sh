#!/usr/bin/env bash
#
# Turn raw captures into the Play Store marketing images: the capture as a
# rounded screen (thin outline, soft shadow, no device bezel) on a sky-and-
# clouds backdrop, under a two-line caption. One script for every set that is
# composed, so the sets cannot drift apart:
#
#   compose_screenshots.sh carousel [locale ...]
#       The phone set. Every capture in <locale>/images/phoneScreenshots
#       becomes a 1080x1920 (9:16) image. The backdrop is ONE panorama as
#       wide as the whole set, cut into a slice per image, so the clouds run
#       on from one image to the next when the listing is swiped. A landscape
#       capture (the big-screen slot, taken on a foldable) sits in its slice
#       at its own ratio. With no locale: every locale that has captures.
#
#   compose_screenshots.sh panel <locale> <bucket> <canvas WxH> <shot width> [text|plain]
#       One image per capture in <locale>/images/<bucket>, each on its own
#       backdrop of the given size, the capture scaled to <shot width> (or,
#       with `fit`, as large as the canvas allows inside its margins).
#       `text` (the default) adds the caption; `plain` adds none, which is
#       what Play asks of large-screen screenshots.
#
# Input : <metadata>/<locale>/images/<bucket>/NN_name.png   (raw captures)
# Output: <metadata>/<locale>/images/<bucket>/NN_name_framed.jpg, under 500 KB
#
# The caption is NN_name's line in the locale's phoneScreenshots/title.strings
# (headline, Fraunces) and subtitle.strings (second line, Roboto Flex), for
# every bucket, so the sets share one wording. Play counts a caption as a
# tagline and caps taglines at 20% of the image: the caption block here ends
# at 300 of 1920 px (15.6%), measured in check_caption_height below.
#
# The fonts are the app's own variable fonts (designsystem/src/main/res/font),
# cut to one weight each with fontTools, which ImageMagick cannot do itself.
#
# Requires ImageMagick 7 (`magick`) and Python 3 with fontTools
# (`pip install fonttools`).
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
META="$(cd "$HERE/../metadata/android" && pwd)"
FONTS="$(cd "$HERE/../../designsystem/src/main/res/font" && pwd)"
MAX_BYTES=500000

# Everything below is laid out on a 1080x1920 canvas and scaled for the others.
BASE_W=1080
BASE_H=1920
CAPTION_TOP=78      # top of the headline's line
SUBTITLE_TOP=196    # top of the subtitle's line
CAPTION_END=300     # nothing of the caption below this; the screen starts here
HEADLINE_PT=88
SUBTITLE_PT=42
SIDE_MARGIN=40      # the least space beside a screen
BOTTOM_MARGIN=40
TEXT_MARGIN=64      # the least space beside a caption line
# Brand palette (designsystem Color.kt): Sky40 to Sky70 top to bottom, with
# Lagoon50 coming in toward the right-hand end of a panorama.
SKY_TOP='#0061A6'
SKY_BOTTOM='#67AFFF'
SKY_DRIFT='#098396'

usage() {
  sed -n '3,33p' "$0" | sed 's/^# \{0,1\}//'
  exit 64
}

command -v magick > /dev/null || { echo "error: ImageMagick 7 (magick) is not installed" >&2; exit 1; }
python3 -c 'import fontTools' 2> /dev/null || { echo "error: Python fontTools is not installed (pip install fonttools)" >&2; exit 1; }

# Per-invocation scratch dir, so two runs cannot clobber each other's
# intermediates. Removed on exit.
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

# One weight of each variable font. Fraunces at its display optical size with
# the "wonky" alternates off, which read as a mistake in a two-word headline.
HEADLINE_FONT="$WORK/headline.ttf"
SUBTITLE_FONT="$WORK/subtitle.ttf"
python3 -m fontTools varLib.instancer "$FONTS/fraunces.ttf" wght=600 opsz=144 SOFT=50 WONK=0 -o "$HEADLINE_FONT" -q
python3 -m fontTools varLib.instancer "$FONTS/roboto_flex.ttf" wght=500 opsz=36 -o "$SUBTITLE_FONT" -q

# scaled <base px> <scale as a fraction of 1000>: an integer, at least 1.
scaled() {
  local v=$((($1 * $2 + 500) / 1000))
  [ "$v" -lt 1 ] && v=1
  echo "$v"
}

# string_for <file.strings> <key>: the value of "key" = "value"; or nothing.
string_for() {
  [ -f "$1" ] || return 0
  grep "^[[:space:]]*\"$2\"[[:space:]]*=" "$1" | head -1 | sed -E 's/^[^=]*=[[:space:]]*"(.*)";[[:space:]]*$/\1/' || true
}

# raw_captures <dir>: the raw captures of a bucket, in order.
raw_captures() {
  local f
  for f in "$1"/[0-9]*.png; do
    [ -e "$f" ] || continue
    case "$f" in *_framed*) continue ;; esac
    echo "$f"
  done
}

# make_backdrop <width> <height> <scale> <out>: sky and clouds. The clouds sit
# on the seams between 1080-wide slices (and a far, fainter row between
# them), so in a panorama each one is shared by two neighbouring images.
make_backdrop() {
  local w=$1 h=$2 s=$3 out=$4
  local slice far="" near="" k x y r
  slice="$(scaled $BASE_W "$s")"
  # Heights cycle so neighbouring seams differ; all below the caption.
  local near_y=(1480 880 1700 1120 1560 760 1340 980)
  local far_y=(640 1260 520 1820 700 1420 560 1640)
  k=0
  while [ $((k * slice)) -le $((w + slice)) ]; do
    # Nudged off the seam by turns (left, on it, right), so the row is not a grid.
    x=$((k * slice + (k % 3 - 1) * 70 * s / 1000))
    y="$(scaled "${near_y[$((k % 8))]}" "$s")"
    r="$(scaled $((230 + (k % 3) * 40)) "$s")"
    # A cloud: a flat base and three bumps.
    near="$near ellipse $x,$y $((r * 13 / 10)),$((r * 4 / 10)) 0,360"
    near="$near ellipse $((x - r * 6 / 10)),$((y - r * 2 / 10)) $((r * 5 / 10)),$((r * 4 / 10)) 0,360"
    near="$near ellipse $((x + r / 10)),$((y - r * 4 / 10)) $((r * 6 / 10)),$((r * 5 / 10)) 0,360"
    near="$near ellipse $((x + r * 7 / 10)),$((y - r * 15 / 100)) $((r * 45 / 100)),$((r * 35 / 100)) 0,360"
    x=$((k * slice + slice / 2))
    y="$(scaled "${far_y[$((k % 8))]}" "$s")"
    r="$(scaled $((300 + (k % 2) * 80)) "$s")"
    far="$far ellipse $x,$y $((r * 14 / 10)),$((r * 35 / 100)) 0,360"
    far="$far ellipse $((x - r * 5 / 10)),$((y - r * 2 / 10)) $((r * 6 / 10)),$((r * 4 / 10)) 0,360"
    far="$far ellipse $((x + r * 4 / 10)),$((y - r * 3 / 10)) $((r * 7 / 10)),$((r * 45 / 100)) 0,360"
    k=$((k + 1))
  done
  magick -size "${w}x${h}" gradient:"$SKY_TOP"-"$SKY_BOTTOM" \
    \( -size "${h}x${w}" gradient:"${SKY_DRIFT}00"-"${SKY_DRIFT}66" -rotate -90 \) -composite \
    \( -size "${w}x${h}" xc:none -fill white -draw "$far" -blur "0x$(scaled 46 "$s")" -channel A -evaluate multiply 0.22 +channel \) -composite \
    \( -size "${w}x${h}" xc:none -fill white -draw "$near" -blur "0x$(scaled 22 "$s")" -channel A -evaluate multiply 0.5 +channel \) -composite \
    "$out"
}

# fitted_pointsize <font> <start pt> <max width> <text>: the largest size from
# <start pt> down (to 60% of it) at which <text> is no wider than <max width>.
fitted_pointsize() {
  local font=$1 pt=$2 max=$3 text=$4 floor=$(($2 * 6 / 10)) w
  while :; do
    w="$(magick -font "$font" -pointsize "$pt" label:"$text" -format %w info:)"
    if [ "$w" -le "$max" ] || [ "$pt" -le "$floor" ]; then
      echo "$pt"
      return
    fi
    pt=$((pt - 2))
  done
}

# place_screen <capture> <backdrop> <scale> <screen width> <top> <out>: the
# capture at <screen width>, rounded, outlined and shadowed, centred
# horizontally with its top edge at <top>.
place_screen() {
  local src=$1 bg=$2 s=$3 sw=$4 top=$5 out=$6
  local cw sh radius sigma lift x
  cw="$(magick identify -format %w "$bg")"
  magick "$src" -resize "${sw}x" "$WORK/screen.png"
  sh="$(magick identify -format %h "$WORK/screen.png")"
  # Corner radius follows the screen, not the canvas: a phone's corners are
  # tighter than a tablet's at the same canvas scale.
  radius=$((sw * 64 / 1000))
  [ "$sw" -gt "$sh" ] && radius=$((sh * 48 / 1000))
  sigma="$(scaled 26 "$s")"
  lift="$(scaled 18 "$s")"
  x=$(((cw - sw) / 2))
  magick -size "${sw}x${sh}" xc:none -fill white \
    -draw "roundrectangle 0,0 $((sw - 1)),$((sh - 1)) $radius,$radius" "$WORK/mask.png"
  magick "$WORK/screen.png" "$WORK/mask.png" -alpha set -compose DstIn -composite \
    -compose Over -fill none -stroke 'rgba(255,255,255,0.5)' -strokewidth 2 \
    -draw "roundrectangle 1,1 $((sw - 2)),$((sh - 2)) $radius,$radius" "$WORK/rounded.png"
  # -shadow grows the image by 2 sigma on every side.
  magick "$WORK/mask.png" -background '#001C37' -shadow "38x${sigma}+0+0" "$WORK/shadow.png"
  magick "$bg" \
    "$WORK/shadow.png" -geometry "+$((x - 2 * sigma))+$((top - 2 * sigma + lift))" -composite \
    "$WORK/rounded.png" -geometry "+${x}+${top}" -composite \
    "$out"
}

# add_caption <image> <scale> <headline> <subtitle> <out>
add_caption() {
  local img=$1 s=$2 title=$3 subtitle=$4 out=$5
  local cw max hpt spt
  cw="$(magick identify -format %w "$img")"
  max=$((cw - 2 * $(scaled $TEXT_MARGIN "$s")))
  hpt="$(fitted_pointsize "$HEADLINE_FONT" "$(scaled $HEADLINE_PT "$s")" "$max" "$title")"
  if [ -n "$subtitle" ]; then
    spt="$(fitted_pointsize "$SUBTITLE_FONT" "$(scaled $SUBTITLE_PT "$s")" "$max" "$subtitle")"
    magick "$img" -gravity north \
      -font "$HEADLINE_FONT" -pointsize "$hpt" -fill white -annotate "+0+$(scaled $CAPTION_TOP "$s")" "$title" \
      -font "$SUBTITLE_FONT" -pointsize "$spt" -fill 'rgba(255,255,255,0.9)' -annotate "+0+$(scaled $SUBTITLE_TOP "$s")" "$subtitle" \
      "$out"
  else
    magick "$img" -gravity north \
      -font "$HEADLINE_FONT" -pointsize "$hpt" -fill white -annotate "+0+$(scaled $CAPTION_TOP "$s")" "$title" \
      "$out"
  fi
}

# The caption must end above the screen, which is what keeps it under Play's
# 20% tagline cap: fail if the two lines at full size would run past it.
check_caption_height() {
  local h
  h="$(magick -font "$SUBTITLE_FONT" -pointsize "$SUBTITLE_PT" label:'Ágjpqy' -format %h info:)"
  if [ $((SUBTITLE_TOP + h)) -gt "$CAPTION_END" ] || [ $((CAPTION_END * 100)) -gt $((BASE_H * 20)) ]; then
    echo "error: the caption block ends at $((SUBTITLE_TOP + h)) px, past $CAPTION_END px or 20% of $BASE_H px" >&2
    exit 1
  fi
}

# write_jpg <lossless composite> <out.jpg>: the highest quality from 92 down
# to 70 that fits the repository's (and this pipeline's) 500 KB cap.
write_jpg() {
  local q=92
  magick "$1" -background white -alpha remove -alpha off -quality "$q" "$2"
  while [ "$(wc -c < "$2")" -gt "$MAX_BYTES" ] && [ "$q" -gt 70 ]; do
    q=$((q - 3))
    magick "$1" -background white -alpha remove -alpha off -quality "$q" "$2"
  done
  if [ "$(wc -c < "$2")" -gt "$MAX_BYTES" ]; then
    rm -f "$2"
    echo "error: $(basename "$2") is over $((MAX_BYTES / 1000)) KB even at q$q; not written" >&2
    exit 1
  fi
  echo "$q"
}

compose_carousel() {
  local locale=$1 dir="$META/$1/images/phoneScreenshots"
  local titles="$dir/title.strings" subtitles="$dir/subtitle.strings"
  local shots=() f name title subtitle i w h sw sh top avail_w avail_h q
  while IFS= read -r f; do shots+=("$f"); done < <(raw_captures "$dir")
  if [ "${#shots[@]}" -eq 0 ]; then
    echo "error: no raw captures in $dir" >&2
    exit 1
  fi
  for f in "${shots[@]}"; do
    name="$(basename "$f" .png)"
    if [ -z "$(string_for "$titles" "$name")" ] || [ -z "$(string_for "$subtitles" "$name")" ]; then
      echo "error: $name has no headline in $titles or no line in $subtitles" >&2
      exit 1
    fi
  done
  rm -f "$dir"/*_framed.png "$dir"/*_framed.jpg
  make_backdrop $((BASE_W * ${#shots[@]})) "$BASE_H" 1000 "$WORK/panorama.png"
  avail_w=$((BASE_W - 2 * SIDE_MARGIN))
  avail_h=$((BASE_H - CAPTION_END - BOTTOM_MARGIN))
  i=0
  for f in "${shots[@]}"; do
    name="$(basename "$f" .png)"
    title="$(string_for "$titles" "$name")"
    subtitle="$(string_for "$subtitles" "$name")"
    magick "$WORK/panorama.png" -crop "${BASE_W}x${BASE_H}+$((i * BASE_W))+0" +repage "$WORK/slice.png"
    # The largest screen that fits below the caption, at the capture's ratio.
    # The newline matters: `read` fails at an end of input without one.
    read -r w h < <(magick identify -format '%w %h\n' "$f")
    sw=$avail_w
    sh=$((sw * h / w))
    if [ "$sh" -gt "$avail_h" ]; then
      sh=$avail_h
      sw=$((sh * w / h))
    fi
    top=$((CAPTION_END + (avail_h - sh) / 2))
    place_screen "$f" "$WORK/slice.png" 1000 "$sw" "$top" "$WORK/placed.png"
    add_caption "$WORK/placed.png" 1000 "$title" "$subtitle" "$WORK/composite.png"
    q="$(write_jpg "$WORK/composite.png" "$dir/${name}_framed.jpg")"
    echo "$locale: ${name}_framed.jpg  <-  \"$title\" / \"$subtitle\"  (q$q)"
    i=$((i + 1))
  done
}

compose_panel() {
  local locale=$1 bucket=$2 canvas=$3 sw=$4 mode=${5:-text}
  local dir="$META/$locale/images/$bucket"
  local titles="$META/$locale/images/phoneScreenshots/title.strings"
  local subtitles="$META/$locale/images/phoneScreenshots/subtitle.strings"
  local cw="${canvas%x*}" ch="${canvas#*x}" width=$sw s f name title subtitle w h sh top first margin q found=0
  case "$mode" in text | plain) ;; *) usage ;; esac
  s=$((ch * 1000 / BASE_H))
  rm -f "$dir"/*_framed.png "$dir"/*_framed.jpg
  make_backdrop "$cw" "$ch" "$s" "$WORK/backdrop.png"
  while IFS= read -r f; do
    found=1
    name="$(basename "$f" .png)"
    title="$(string_for "$titles" "$name")"
    subtitle="$(string_for "$subtitles" "$name")"
    if [ "$mode" = text ] && [ -z "$title" ]; then
      echo "skip (no headline in title.strings): $name"
      continue
    fi
    # The newline matters: `read` fails at an end of input without one.
    read -r w h < <(magick identify -format '%w %h\n' "$f")
    first=0
    [ "$mode" = text ] && first="$(scaled $CAPTION_END "$s")"
    if [ "$width" = fit ]; then
      # The largest screen inside the margins, at the capture's ratio.
      margin="$(scaled 64 "$s")"
      sw=$((cw - 2 * margin))
      sh=$((sw * h / w))
      if [ "$sh" -gt $((ch - first - margin - (first == 0 ? margin : 0))) ]; then
        sh=$((ch - first - margin - (first == 0 ? margin : 0)))
        sw=$((sh * w / h))
      fi
    else
      sw=$width
      sh=$((sw * h / w))
    fi
    if [ $((first + sh)) -gt "$ch" ] || [ "$sw" -gt "$cw" ]; then
      echo "error: $name at ${sw}x${sh} does not fit a $canvas canvas below $first px" >&2
      exit 1
    fi
    top=$((first + (ch - first - sh) / 2))
    place_screen "$f" "$WORK/backdrop.png" "$s" "$sw" "$top" "$WORK/placed.png"
    if [ "$mode" = text ]; then
      add_caption "$WORK/placed.png" "$s" "$title" "$subtitle" "$WORK/composite.png"
    else
      cp "$WORK/placed.png" "$WORK/composite.png"
    fi
    q="$(write_jpg "$WORK/composite.png" "$dir/${name}_framed.jpg")"
    echo "$locale/$bucket: ${name}_framed.jpg  (${mode}, q$q)"
  done < <(raw_captures "$dir")
  if [ "$found" -eq 0 ]; then
    echo "error: no raw captures in $dir" >&2
    exit 1
  fi
}

check_caption_height
case "${1:-}" in
  carousel)
    shift
    if [ "$#" -eq 0 ]; then
      for d in "$META"/*/images/phoneScreenshots; do
        [ -n "$(raw_captures "$d")" ] && set -- "$@" "$(basename "$(dirname "$(dirname "$d")")")"
      done
      [ "$#" -gt 0 ] || { echo "error: no locale has raw phone captures under $META" >&2; exit 1; }
    fi
    for locale in "$@"; do compose_carousel "$locale"; done
    ;;
  panel)
    [ "$#" -ge 5 ] || usage
    compose_panel "$2" "$3" "$4" "$5" "${6:-text}"
    ;;
  *) usage ;;
esac
