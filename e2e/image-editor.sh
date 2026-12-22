#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: timeout=2700
# Picture editor, every control, WRITES: creates /storage/emulated/0/ordo-e2e-editor with a JPEG (a.jpg) and a PNG (b.png)
# made by Pillow on the host (and c.jpg, 2400 x 1800 with location and camera details) and removes it again. The editor opens from the viewer's Edit button. Five sessions:
#  1 Tools: every tool tab (Crop, Light, Color, Heal, Local, Curves, HSL, Looks, Effects) is selected; every chip of Light,
#    Color, Effects (Clarity, Texture, Dehaze, Vignette with Midpoint/Feather, Grain with Grain size), Detail (Sharpen,
#    Radius, Masking, both noise reductions), Grading (Strength and Hue for Shadows and Highlights, Balance, Blend; Hue
#    rests until its band has a strength) and HSL is pressed, then +, +, - (the value text must move each time),
#    and each of those values is in the saved recipe (Midtones stay untouched); a screenshot of Grading goes to SHOTS; Curves' RGB/R/G/B chips and a
#    drag on the curve; the eight HSL colour swatches; Heal's brush ruler and a stroke on the picture. Compare shows
#    "Original" and returns; so does a finger held on the picture. Save writes a.jpg.ordo-edit.json with exposure,
#    contrast, tone, levels, white_balance, vibrance_saturation, vignette, grain, sharpen, curves, hsl and heal in it;
#    a.jpg itself keeps its bytes.
#  2 Undo / Redo / Reset all and geometry: undo and redo follow each other, a held + is one undo step, Reset all empties the recipe (and Undo brings it
#    back), every crop aspect chip (Free, Original, 1:1, 4:3, 16:9, 3:2) turns checked when tapped, 90° rotate, Flip and
#    Straighten (+3°) end up in the recipe as crop, rotate (quarter_turns 1) and flip (horizontal true). Copy settings
#    from the overflow.
#  3 Looks: each of the six built-in looks and "None" (the strength -/+ is enabled with a look and disabled without),
#    Import opens the system picker and Back returns; the chosen look and its strength 0.9 are in the recipe. With an
#    exposure added the edit is saved as an own Look (ordo-e2e-look); after a restart b.png gets it from the Looks row
#    with the same strength and exposure, then the Look is deleted and b.png left without a recipe.
#  4 Local adjustments: linear gradient from the empty-state tile, "Add" menu for radial and brush, every chip of each mask
#    (value moves), Show mask toggles, Invert, brush Paint/Erase with a stroke each, delete + Snackbar Undo + delete.
#    The linear gradient's Opacity moves with -, -, +; the brush is moved down below it and hidden.
#    The recipe (version 2) holds two local_adjustment entries: brush first (an erase stroke, hidden), then linear
#    (invert true, opacity 0.99), no radial one.
#  5 Leaving and exporting: Back on a changed picture asks "Save changes?"; Cancel stays, Discard leaves without a recipe,
#    Save writes it. Share on the now edited picture asks "Edited" or "Original" (closed with Back, nothing is sent).
#    "Export a copy" (its dialog left at Automatic) writes b-bearbeitet.png (PNG signature, other bytes, brighter than b.png) and a-bearbeitet.jpg (JPEG signature); the "Open" button of the finished dialog opens the copy in the viewer.
#    c.jpg is exported as WebP 1080 px without details, JPEG 2048 px with them, PNG 4096 px (not enlarged): each copy's
#    format, size and EXIF are read on the host, and the dialog starts at the last choice; a.jpg's export sets Automatic,
#    original size and details removed again. "Panel at
#    the bottom" is toggled (and put back) where the window has a side panel; elsewhere it prints SKIP.
# The suite checks the sidecar next to the picture because Save closes the editor; its one screenshot (Grading, tinted)
# goes to SHOTS (default /tmp/image-editor-<serial>) for the eye check.
. "$(dirname "$0")/lib.sh" "$@"
DIR=/storage/emulated/0/ordo-e2e-editor
VIEWER=me.zhanghai.android.files.viewer.image.ImageViewerActivity
tmp=$(mktemp -d)
SHOTS=${SHOTS:-/tmp/image-editor-${SERIAL//[^A-Za-z0-9]/_}}
mkdir -p "$SHOTS"
PREFS="shared_prefs/${PKG}_preferences.xml"
PANEL_BEFORE=""
# "Copy settings" fills a persistent clipboard (image_edit_recipe_clipboard); a debug build gets its earlier state back.
CLIP_BEFORE=$(a shell "run-as $PKG grep -c image_edit_recipe_clipboard $PREFS 2>/dev/null" | tr -d '\r ')
cleanup() {
    a shell am force-stop "$PKG"
    [ "${CLIP_BEFORE:-}" = 0 ] && a shell "run-as $PKG sed -i '/image_edit_recipe_clipboard/d' $PREFS" >/dev/null 2>&1
    # The own Look of session 3, should 3b not have deleted it (a debug build only).
    a shell "run-as $PKG sh -c 'grep -l ordo-e2e-look no_backup/image-edit-looks/*.json 2>/dev/null | xargs rm -f'" >/dev/null 2>&1
    a shell "rm -rf $DIR"; rm -rf "$tmp"
}
trap cleanup EXIT

python3 -I - "$tmp" <<'PY' || { echo "SKIP image editor (Pillow is missing on the host)"; exit 0; }
import sys
from PIL import Image
root = sys.argv[1]
# Mid-tones with a colour ramp: brightness, saturation and hue edits all move the mean.
for name, fmt in (("a.jpg", "JPEG"), ("b.png", "PNG")):
    img = Image.new("RGB", (800, 600))
    px = img.load()
    for x in range(800):
        for y in range(600):
            px[x, y] = (40 + x // 8, 50 + y // 6, 90 + (x + y) // 20)
    img.save(f"{root}/{name}", fmt)
# A camera photo for the export choices: large enough for every long edge, with location, camera and date.
exif = Image.Exif()
exif[0x010F] = "Ordo Camera"; exif[0x0110] = "A15"
exif[0x8769] = {0x9003: "2026:12:15 10:00:00"}
exif[0x8825] = {1: "N", 2: (52.0, 31.0, 12.0), 3: "E", 4: (13.0, 24.0, 18.0)}
img.resize((2400, 1800)).save(f"{root}/c.jpg", "JPEG", exif=exif)
PY
a shell "rm -rf $DIR; mkdir -p $DIR"
push_checked "$tmp/a.jpg" "$DIR/a.jpg" && push_checked "$tmp/b.png" "$DIR/b.png" && push_checked "$tmp/c.jpg" "$DIR/c.jpg" || { echo "ABORT: push failed"; exit 3; }
SUM_A=$(mv_sum "$DIR/a.jpg"); SUM_B=$(mv_sum "$DIR/b.png")

wake; grant; a logcat -b crash -c
a shell am force-stop "$PKG"

val() { edit_text valueText; }
# Every chip of the local adjustment panel: the row that scrolls is found through whichever of them is on screen.
LOCAL_CHIPS="Belichtung|Exposure|Kontrast|Contrast|Temperatur|Temperature|Tönung|Tint|Sättigung|Saturation|Dynamik|Vibrance|Pinselgröße|Brush size|Weichheit|Softness"
sidecar() { a shell "cat '$DIR/$1.ordo-edit.json' 2>/dev/null" | tr -d '\r'; }
# in_recipe FILE REGEX: the saved recipe holds the pattern (given a moment: Save writes on a worker thread).
in_recipe() { eventually 8 eval "sidecar '$1' | grep -Eq '$2'"; }
not_in_recipe() { ! sidecar "$1" | grep -Eq "$2"; }
op_count() { sidecar "$1" | grep -o "\"type\":\"$2\"" | wc -l | tr -d ' '; }
# hswipe ANCHOR left|right: a sideways swipe along the row that holds ANCHOR (the tool row, a chip row, the look tiles).
# The first node of ANCHOR in document order sets the height: a chip row comes before the ruler that repeats a chip's name.
hswipe() {
    local x1 y1 x2 y2 y w
    guard
    # Inside the sideways scrolling row that holds ANCHOR and nowhere else: a swipe across the picture would paint on it
    # (the side panel of a landscape tablet has no such row: chips wrap there, and this returns 1).
    read -r x1 y1 x2 y2 < <(ui hscrollbounds "$1")
    [ -n "${y2:-}" ] || return 1
    w=$((x2 - x1)); y=$(((y1 + y2) / 2))
    if [ "$2" = left ]; then a shell input swipe $((x1 + w * 8 / 10)) "$y" $((x1 + w * 2 / 10)) "$y" 350
    else a shell input swipe $((x1 + w * 2 / 10)) "$y" $((x1 + w * 8 / 10)) "$y" 350; fi
    sleep 0.5
}
# reveal TARGET ANCHOR: TARGET on screen, moving the row ANCHOR first left, then right (wrapping panels need no move).
# vswipe LABEL up|down: inside the vertical tool rail a landscape phone shows beside the picture (no toolScroll row).
vswipe() {
    local x1 y1 x2 y2 x h
    guard
    read -r x1 y1 x2 y2 < <(ui bounds "$1" | head -1)
    [ -n "${y2:-}" ] || return 1
    h=$((y2 - y1)); x=$(((x1 + x2) / 2))
    if [ "$2" = up ]; then a shell input swipe "$x" $((y1 + h * 8 / 10)) "$x" $((y1 + h * 2 / 10)) 350
    else a shell input swipe "$x" $((y1 + h * 2 / 10)) "$x" $((y1 + h * 8 / 10)) 350; fi
    sleep 0.5
}
reveal() {
    local i
    ui has "$1" && return 0
    if [ "$2" = toolScroll ] && ! ui has toolScroll && ui has "Werkzeuge|Tools"; then
        for i in 1 2 3 4; do vswipe "Werkzeuge|Tools" up; ui has "$1" && return 0; done
        for i in 1 2 3 4 5 6 7 8; do vswipe "Werkzeuge|Tools" down; ui has "$1" && return 0; done
        return 1
    fi
    for i in 1 2 3 4; do hswipe "$2" left; ui has "$1" && return 0; done
    for i in 1 2 3 4 5 6 7 8; do hswipe "$2" right; ui has "$1" && return 0; done
    return 1
}
tool() { reveal "$1" toolScroll && ui tap "$1" >/dev/null && sleep 0.7; }
chip() { reveal "$1" "${2:-choiceScroll}" && ui tap "$1" >/dev/null && sleep 0.5; }
# moves CHIP [ANCHOR] [UP DOWN]: the chip, then +, +, -: the value text differs after each of the three presses.
# "minus plus" as UP DOWN turns it round for a control that starts at its top (a layer's opacity, 100 %).
moves() {
    local v0 v1 v2 up=${3:-plus} down=${4:-minus}
    chip "$1" "${2:-choiceScroll}" || return 1
    v0=$(val); ui tap "$up" >/dev/null; ui tap "$up" >/dev/null; v1=$(val); ui tap "$down" >/dev/null; v2=$(val)
    [ -n "$v1" ] && [ "$v1" != "$v0" ] && [ "$v2" != "$v1" ] && [ "$v2" != "$v0" ]
}
# gesture FROM_X FROM_Y TO_X TO_Y: percentages of the picture (id preview) swiped in 400 ms.
gesture() {
    local x1 y1 x2 y2 w h
    guard
    read -r x1 y1 x2 y2 < <(ui bounds preview | head -1)
    [ -n "${y2:-}" ] || return 1
    w=$((x2 - x1)); h=$((y2 - y1))
    a shell input swipe $((x1 + w * $1 / 100)) $((y1 + h * $2 / 100)) $((x1 + w * $3 / 100)) $((y1 + h * $4 / 100)) 400
    sleep 0.7
}
# open_editor FILE MIME: viewer through a VIEW intent, then its Edit button; waits for the editor's tool row.
open_editor() {
    a shell am force-stop "$PKG"
    a shell am start -W -a android.intent.action.VIEW -d "file://$DIR/$1" -t "$2" -n "$PKG/$VIEWER" >/dev/null
    wait_on viewer.image.ImageViewerActivity 8 && guard || return 1
    ui wait "Bearbeiten|Edit" 8 >/dev/null && ui tap "Bearbeiten|Edit" >/dev/null || return 1
    wait_on editor.image.ImageEditorActivity 8 && ui wait "Zuschnitt|Crop" 10 >/dev/null && sleep 1.5
}
overflow() { ui tap "Weitere Optionen|More options" >/dev/null && sleep 0.7; }
save_and_leave() { ui tap "Speichern|Save" >/dev/null; wait_on viewer.image.ImageViewerActivity 8; }
pin() { ui "$1" "Bereich $2, $3, ausgewählt|Bereich $2, $3|Local $2, $4, selected|Local $2, $4"; }
# Any pin: the row of pins scrolls sideways when the panel is narrow (the side panel is 360 dp with six controls beside them).
PIN_ANY=""
for n in 1 2 3; do for k in "Linearer Verlauf|Linear gradient" "Radialer Verlauf|Radial gradient" "Pinsel|Brush"; do
    PIN_ANY="$PIN_ANY|Bereich $n, ${k%%|*}|Bereich $n, ${k%%|*}, ausgewählt|Local $n, ${k##*|}|Local $n, ${k##*|}, selected"
done; done
PIN_ANY=${PIN_ANY#|}
PIN2R="Bereich 2, Radialer Verlauf|Bereich 2, Radialer Verlauf, ausgewählt|Local 2, Radial gradient|Local 2, Radial gradient, selected"
# pin_act tap|longtap TARGET: the pin brought into view first.
pin_act() { reveal "$2" "$PIN_ANY" && ui "$1" "$2" >/dev/null; }

# hold_plus: + held 1.5 s, many steps in one go (Grading in session 1, Undo in session 2, the export in session 5).
hold_plus() {
    local x1 y1 x2 y2
    read -r x1 y1 x2 y2 < <(ui bounds plus | head -1)
    [ -n "${y2:-}" ] || return 1
    guard
    a shell input swipe $(((x1 + x2) / 2)) $(((y1 + y2) / 2)) $(((x1 + x2) / 2)) $(((y1 + y2) / 2)) 1500; sleep 1
}

# ---- 1 Tools
check_or_abort "the editor opens from the viewer's Edit button" open_editor a.jpg image/jpeg
for t in "Zuschnitt|Crop" "Licht|Light" "Farbe|Color" "Heilen|Heal" "Bereich|Local" "Kurven|Curves" "HSL" "Looks" "Effekte|Effects"; do
    check "the tool ${t%%|*} can be selected" tool "$t"
done
check "tool Light is back" tool "Licht|Light"
for c in "Belichtung|Exposure" "Kontrast|Contrast" "Lichter|Highlights" "Schatten|Shadows" "Weiß|Whites" "Schwarz|Blacks" "Tonwerte|Levels"; do
    check "Light: ${c%%|*} moves with +, +, -" moves "$c"
done
check_or_abort "tool Color opens" tool "Farbe|Color"
for c in "Temperatur|Temperature" "Tönung|Tint" "Sättigung|Saturation" "Dynamik|Vibrance"; do
    check "Color: ${c%%|*} moves with +, +, -" moves "$c"
done
check_or_abort "tool Effects opens" tool "Effekte|Effects"
# Midpoint, Feather and Grain size rest (disabled) until their effect has a strength: Vignette and Grain come first.
for c in "Vignette" "Körnung|Grain" "Klarheit|Clarity" "Struktur|Texture" "Dunst entfernen|Dehaze" \
        "Mittelpunkt|Midpoint" "Weiche Kante|Feather" "Korngröße|Grain size"; do
    check "Effects: ${c%%|*} moves with +, +, -" moves "$c"
done
# Sharpening has its own tool since the detail controls (radius, masking, noise) came in.
check_or_abort "tool Detail opens" tool "Details|Detail"
for c in "Schärfen|Sharpen" "Radius" "Maskierung|Masking" "Rauschen mindern|Reduce noise" "Farbrauschen mindern|Reduce color noise"; do
    check "Detail: ${c%%|*} moves with +, +, -" moves "$c"
done
# Colour grading (#372): a strength and a hue per band (chips below the steppers), then balance and blend for all.
check_or_abort "tool Grading opens" tool "Tonung|Grading"
check "Grading: the three bands are offered" eval 'ui has "Schatten|Shadows" && ui has "Mitteltöne|Midtones" && ui has "Lichter|Highlights"'
ui tap "Schatten|Shadows" >/dev/null; sleep 0.5
check "Grading: Hue rests while the band has no strength" eval 'chip "Farbton|Hue" && ui disabled "Farbton erhöhen|Increase Hue"'
for b in "Schatten|Shadows" "Lichter|Highlights"; do
    ui tap "$b" >/dev/null; sleep 0.5
    for c in "Stärke|Strength" "Farbton|Hue"; do
        check "Grading ${b%%|*}: ${c%%|*} moves with +, +, -" moves "$c"
    done
done
for c in "Balance" "Übergang|Blend"; do
    check "Grading: ${c%%|*} moves with +, +, -" moves "$c"
done
# A visible tint for the screenshot: the highlights' strength held up.
chip "Stärke|Strength" >/dev/null
g0=$(val); hold_plus; g1=$(val)
check "Grading Lichter: holding + raises the strength ($g0 -> $g1)" test -n "$g1" -a "$g1" != "$g0"
screenshot "$SHOTS/grading.png" >/dev/null || true
check_or_abort "tool Curves opens" tool "Kurven|Curves"
for c in RGB R G B; do check "Curves: the $c chip can be pressed" chip "$c"; done
chip RGB >/dev/null
curve_drag() {
    local x1 y1 x2 y2 w h
    # The biggest "Curves" node is the curve view: the side panel's title and the tool button carry the word too.
    read -r x1 y1 x2 y2 < <(ui bounds "Kurven|Curves" | awk '{ a = ($3 - $1) * ($4 - $2); if (a > m) { m = a; l = $0 } } END { print l }')
    [ -n "${y2:-}" ] || return 1
    w=$((x2 - x1)); h=$((y2 - y1)); guard
    # Quick: a point held 500 ms before it is lifted is deleted again.
    a shell input swipe $((x1 + w / 2)) $((y1 + h / 2)) $((x1 + w / 2)) $((y1 + h / 4)) 300; sleep 0.7
}
check "a drag on the curve is accepted" curve_drag
check_or_abort "tool HSL opens" tool "HSL"
for c in "Farbton|Hue" "Sättigung|Saturation" "Helligkeit|Lightness"; do
    check "HSL: ${c%%|*} chip can be pressed" chip "$c"
done
# The eight swatches scroll sideways on a landscape phone: each is brought on screen through whichever one is visible.
SWATCH_ANY=""
for d in 0 45 90 135 180 225 270 315; do SWATCH_ANY="$SWATCH_ANY|Farbtonbereich bei $d°|Hue range at $d°"; done
SWATCH_ANY=${SWATCH_ANY#|}
for d in 0 45 90 135 180 225 270 315; do
    check "HSL: the swatch at $d° can be pressed" eval 'reveal "Farbtonbereich bei $d°|Hue range at $d°" "$SWATCH_ANY" && ui tap "Farbtonbereich bei $d°|Hue range at $d°"'
done
check "HSL: Hue of the last swatch moves with +, +, -" moves "Farbton|Hue"
check_or_abort "tool Heal opens" tool "Heilen|Heal"
v0=$(val); ui tap plus >/dev/null; v1=$(val)
check "Heal: the brush ruler's + changes the size ($v0 -> $v1)" test -n "$v1" -a "$v1" != "$v0"
check "Heal: a stroke on the picture is accepted" gesture 40 40 60 40
check_or_abort "tool Looks opens" tool "Looks"
check "Compare is enabled once there is an edit" eval '! ui disabled "Vorher/Nachher vergleichen|Compare before and after"'
ui tap "Vorher/Nachher vergleichen|Compare before and after" >/dev/null; sleep 0.8
check "Compare shows the original" ui has "Original" preview
ui tap "Vorher/Nachher vergleichen|Compare before and after" >/dev/null; sleep 0.8
check "Compare returns to the edit" ui has "Bearbeitet|Edited" preview
hold_picture() {
    local x1 y1 x2 y2
    read -r x1 y1 x2 y2 < <(ui bounds preview | head -1)
    [ -n "${y2:-}" ] || return 1
    guard
    # A finger held 6 s in the background; the screen is read while it is down (a dump alone takes 2.5 s on the A15).
    ( a shell input swipe $(((x1 + x2) / 2)) $(((y1 + y2) / 2)) $(((x1 + x2) / 2)) $(((y1 + y2) / 2)) 6000 & )
    sleep 1.5
    ui has "Original" preview
}
check "a finger held on the picture shows the original" hold_picture
sleep 4
check "and lifting it shows the edit again" ui see "Bearbeitet|Edited" preview
save_and_leave
check_or_abort "Save closes the editor and returns to the viewer" on viewer.image.ImageViewerActivity
# A tap on the edited picture toggles the bars and keeps the edit (it used to fall back to the original for good).
tap_edit() {
    local x1 y1 x2 y2
    read -r x1 y1 x2 y2 < <(ui bounds editedImage | head -1)
    [ -n "${y2:-}" ] || return 1
    a shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2)); sleep 1.5
}
check "the viewer shows the edit with its chip" ui wait "Bearbeitet|Edited" 10
check "a tap on the edited picture keeps the edit" eval 'tap_edit && tap_edit && ui has "Bearbeitet|Edited"'
for op in exposure contrast tone levels white_balance vibrance_saturation vignette grain sharpen noise_reduction local_contrast curves hsl heal; do
    check "the recipe holds $op" in_recipe a.jpg "\"type\":\"$op\""
done
check "the exposure is +0.1 (+, +, -)" in_recipe a.jpg '"ev":0\.[0-9]*[1-9]'
# +, +, - leaves each control one step above its start: 0.01 from 0, 0.51 from 0.5, 1.1 from 1 (size and radius).
for kv in clarity texture dehaze; do
    check "the recipe's $kv is one step up" in_recipe a.jpg "\"type\":\"local_contrast\"[^}]*\"$kv\":0\.[0-9]*[1-9]"
done
for kv in midpoint feather; do
    check "the vignette's $kv is one step up" in_recipe a.jpg "\"type\":\"vignette\"[^}]*\"$kv\":0\.5[0-9]*[1-9]"
done
check "the grain size is one step up" in_recipe a.jpg '"type":"grain"[^}]*"size":1\.[0-9]*[1-9]'
check "the sharpen radius is one step up" in_recipe a.jpg '"type":"sharpen"[^}]*"radius":1\.[0-9]*[1-9]'
check "the sharpen masking is one step up" in_recipe a.jpg '"type":"sharpen"[^}]*"masking":0\.[0-9]*[1-9]'
for kv in luminance color; do
    check "the noise reduction's $kv is one step up" in_recipe a.jpg "\"type\":\"noise_reduction\"[^}]*\"$kv\":0\.[0-9]*[1-9]"
done
# The JSON has a space after each comma: {"type":"color_grading", "balance":0.01, ...}.
check "the recipe holds the colour grading" in_recipe a.jpg '"type":"color_grading"'
for kv in shadows_amount balance; do
    check "the grading's $kv is one step up" in_recipe a.jpg "\"type\":\"color_grading\"[^}]*\"$kv\": ?0\.0[0-9]*[1-9]"
done
check "the grading's highlights_amount is above zero" in_recipe a.jpg '"type":"color_grading"[^}]*"highlights_amount": ?0\.[0-9]*[1-9]'
for kv in shadows_hue highlights_hue; do
    check "the grading's $kv is 1°" in_recipe a.jpg "\"type\":\"color_grading\"[^}]*\"$kv\": ?1(\.0*)?[,}]"
done
check "the grading's blend is one step up" in_recipe a.jpg '"type":"color_grading"[^}]*"blend": ?0\.5[0-9]*[1-9]'
check "the grading leaves the midtones untouched" in_recipe a.jpg '"type":"color_grading"[^}]*"midtones_amount": ?0(\.0*)?[,}]'
check "the picture itself keeps its bytes" test "$(mv_sum $DIR/a.jpg)" = "$SUM_A"

# ---- 2 Undo, Redo, Reset all, geometry
check_or_abort "the editor opens again with the saved recipe" open_editor a.jpg image/jpeg
tool "Licht|Light" >/dev/null; chip "Belichtung|Exposure" >/dev/null
e0=$(val); ui tap plus >/dev/null; e1=$(val)
check "Light: + changes the exposure ($e0 -> $e1)" test "$e1" != "$e0"
check "Undo is enabled after a change" eval '! ui disabled "Rückgängig|Undo"'
ui tap "Rückgängig|Undo" >/dev/null; sleep 1
check "Redo is enabled after Undo" eval '! ui disabled "Wiederholen|Redo"'
check "Undo brings the exposure back ($e1 -> $e0)" test "$(val)" = "$e0"
ui tap "Wiederholen|Redo" >/dev/null; sleep 1
check "Redo applies it again ($e0 -> $e1)" test "$(val)" = "$e1"
check "Redo is disabled again at the end of its history" ui disabled "Wiederholen|Redo"
# A held + is one change: a single Undo takes the whole hold back.
h0=$(val); hold_plus; h1=$(val)
check "holding + moves the exposure ($h0 -> $h1)" test -n "$h1" -a "$h1" != "$h0"
ui tap "Rückgängig|Undo" >/dev/null; sleep 1
check "one Undo takes the whole hold back ($h1 -> $h0)" test "$(val)" = "$h0"
ui tap "Wiederholen|Redo" >/dev/null; sleep 1
overflow; ui tap "Alles zurücksetzen|Reset all" >/dev/null; sleep 1
check "Reset all leaves nothing to compare" ui disabled "Vorher/Nachher vergleichen|Compare before and after"
check "Reset all can be undone" eval 'ui tap "Rückgängig|Undo" >/dev/null; sleep 1; ! ui disabled "Vorher/Nachher vergleichen|Compare before and after"'
overflow; ui tap "Alles zurücksetzen|Reset all" >/dev/null; sleep 1
check_or_abort "tool Crop opens" tool "Zuschnitt|Crop"
for c in "Frei|Free" "Original" "1:1" "4:3" "16:9" "3:2"; do
    # The ratio row scrolls sideways: bring each chip into view first (16:9 and 3:2 start off screen on a phone).
    check "Crop: the chip ${c%%|*} turns checked" eval "chip '$c' 'Original' && ui checked '$c'"
done
check "Crop: 16:9 stays chosen" chip "16:9" "Original"
check "Crop: 90° rotate can be pressed" ui tap "90° drehen|Rotate 90°"
check "Crop: Flip can be pressed" ui tap "Spiegeln|Flip"
s0=$(val); ui tap plus >/dev/null; ui tap plus >/dev/null; ui tap plus >/dev/null; s1=$(val)
straightened() { [ -n "$s1" ] && [ "$s1" != "$s0" ] && [[ "$s1" == *3* ]]; }
check "Crop: Straighten + moves the angle to 3° ($s0 -> $s1)" straightened
overflow
check "the overflow offers Copy settings" ui wait "Einstellungen kopieren|Copy settings" 3
ui tap "Einstellungen kopieren|Copy settings" >/dev/null
ui see "Einstellungen kopiert|Settings copied" || echo "INFO the 'Settings copied' toast was not seen (a toast is not always in the screen dump)"
save_and_leave
check_or_abort "Save returns to the viewer" on viewer.image.ImageViewerActivity
check "the recipe holds the crop" in_recipe a.jpg '"type":"crop"'
check "the recipe holds one quarter turn" in_recipe a.jpg '"quarter_turns":1'
check "the recipe holds the flip" in_recipe a.jpg '"horizontal":true'
check "Reset all dropped the earlier exposure" not_in_recipe a.jpg '"type":"(exposure|curves|heal)"'

# ---- 3 Looks
check_or_abort "the editor opens for the looks" open_editor a.jpg image/jpeg
check_or_abort "tool Looks opens" tool "Looks"
ui wait "Ohne|None" 10 >/dev/null
look() {
    local i
    for i in 1 2 3 4 5 6; do
        ui has "$1" && { ui tap "$1" >/dev/null; sleep 0.8; return 0; }
        ui has looksScroll && hswipe looksScroll left || scroll_in up || true
    done
    ui has "$1" && ui tap "$1" >/dev/null
}
for l in "Warm" "Kühl|Cool" "Verblasst|Faded" "Kontrast+|Contrast+" "Schwarzweiß|Black & white" "Film"; do
    check "Look ${l%%|*} can be chosen and the strength control wakes up" eval "look '$l' && ! ui disabled 'Stärke verringern|Decrease Strength'"
done
check "the look's strength steps down with -" eval 'a=$(val); ui tap minus >/dev/null; b=$(val); [ -n "$b" ] && [ "$a" != "$b" ]'
ui tap minus >/dev/null
# Without a look the strength row is hidden (1.1.0); older builds disabled it.
check "None removes the look: its strength control rests" eval 'look "Ohne|None"; eventually 5 eval "! ui has \"Stärke verringern|Decrease Strength\" || ui disabled \"Stärke verringern|Decrease Strength\""'
check "Film can be chosen again" look "Film"
ui tap minus >/dev/null
LOOK_STRENGTH=$(val)
check "Import opens the system picker" eval '
    for l in 1 2 3 4 5 6 7 8; do ui has "Importieren|Import" && break; hswipe looksScroll left || scroll_in up || break; done
    ui tap "Importieren|Import" >/dev/null; sleep 2; ! on editor.image.ImageEditorActivity'
a shell input keyevent KEYCODE_BACK; sleep 1.5
guard
check "Back from the picker returns to the editor" on editor.image.ImageEditorActivity
# An own Look from this edit (#371): Film at 90 % plus an exposure; 3b applies it to b.png.
LOOK_NAME=ordo-e2e-look
tool "Licht|Light" >/dev/null; chip "Belichtung|Exposure" >/dev/null
for i in 1 2 3; do ui tap plus >/dev/null; done
LOOK_EV=$(val)
check_or_abort "tool Looks opens for Save look" tool "Looks"
# The tile rests while the edit has nothing a Look can carry: its name dialog opening proves it is enabled.
check "Save look asks for a name" eval '
    reveal "Look speichern|Save look" looksScroll && ui tap "Look speichern|Save look" >/dev/null && ui wait button1 4'
type_text "$LOOK_NAME"; ime_off; ui tap button1 >/dev/null; sleep 1.5
check "the saved Look appears in the Looks row" eval 'ui wait "$LOOK_NAME" 5 || reveal "$LOOK_NAME" looksScroll'
save_and_leave
check "the recipe holds the look" in_recipe a.jpg '"type":"lut"'
check "with the strength 0.9x (one step down from full)" in_recipe a.jpg '"strength":0\.9'

# ---- 3b The own Look on another picture, after a restart (open_editor stops the app first)
check_or_abort "the PNG opens for the own Look" open_editor b.png image/png
check_or_abort "tool Looks opens on the PNG" tool "Looks"
check_or_abort "the own Look is still offered after the restart" eval 'ui wait "$LOOK_NAME" 6 || reveal "$LOOK_NAME" looksScroll'
ui tap "$LOOK_NAME" >/dev/null; sleep 1.5
check "applying it sets its look strength ($LOOK_STRENGTH)" eval '[ -n "$LOOK_STRENGTH" ] && [ "$(val)" = "$LOOK_STRENGTH" ]'
check "and its exposure ($LOOK_EV)" eval 'tool "Licht|Light" && chip "Belichtung|Exposure" && [ -n "$LOOK_EV" ] && [ "$(val)" = "$LOOK_EV" ]'
tool "Looks" >/dev/null
check "a long press on the own Look deletes it after asking" eval '
    reveal "$LOOK_NAME" looksScroll && ui longtap "$LOOK_NAME" >/dev/null && ui tap "Löschen|Delete" >/dev/null &&
    ui wait button1 4 && ui tap button1 >/dev/null && ui waitgone "$LOOK_NAME" 5'
back 1.5
ui wait "Änderungen speichern?|Save changes?" 4 >/dev/null && ui tap "Verwerfen|Discard" >/dev/null; sleep 1.5
check "the PNG is left without a recipe" eval '! on editor.image.ImageEditorActivity && [ -z "$(sidecar b.png)" ]'

# ---- 4 Local adjustments
check_or_abort "the editor opens for local adjustments" open_editor a.jpg image/jpeg
check_or_abort "tool Local opens" tool "Bereich|Local"
check "the empty state names its hint" ui wait "Bereich hinzufügen, um Teile des Bildes gezielt anzupassen|Add a local adjustment to target parts of the picture" 4
check "the empty state offers the three mask types" eval 'ui has "Linearer Verlauf|Linear gradient" && ui has "Radialer Verlauf|Radial gradient" && ui has "Pinsel|Brush"'
check_or_abort "a linear gradient is added" eval 'ui tap "Linearer Verlauf|Linear gradient" >/dev/null; sleep 1; pin wait 1 "Linearer Verlauf" "Linear gradient"'
for c in "Belichtung|Exposure" "Kontrast|Contrast" "Temperatur|Temperature" "Tönung|Tint" "Sättigung|Saturation" "Dynamik|Vibrance"; do
    check "Local: ${c%%|*} moves with +, +, -" moves "$c" "$LOCAL_CHIPS"
done
# A layer starts at full opacity, the top of its range: down twice, up once (#356).
check "Local: Opacity moves with -, -, +" moves "Deckkraft|Opacity" "$LOCAL_CHIPS" minus plus
sm0=$(ui checked "Maske zeigen|Show mask" && echo on || echo off)
ui tap "Maske zeigen|Show mask" >/dev/null; sleep 0.5
sm1=$(ui checked "Maske zeigen|Show mask" && echo on || echo off)
check "Show mask toggles ($sm0 -> $sm1)" test "$sm0" != "$sm1"
ui tap "Maske zeigen|Show mask" >/dev/null
check "Invert is offered by the three dots and turns on" eval 'ui tap "Weitere Bereichsoptionen|More local adjustment options" >/dev/null; sleep 0.7; ui tap "Umkehren|Invert" >/dev/null; sleep 0.7'
check "Invert stays checked when the menu opens again" eval 'ui tap "Weitere Bereichsoptionen|More local adjustment options" >/dev/null; sleep 0.7; ui checked "Umkehren|Invert"'
back 1
check_or_abort "a radial gradient is added from the plus menu" eval 'ui tap "Bereich hinzufügen|Add local adjustment" >/dev/null; sleep 0.7; ui tap "Radialer Verlauf|Radial gradient" >/dev/null; sleep 1; pin wait 2 "Radialer Verlauf" "Radial gradient"'
check "Local radial: Softness moves with +, +, -" moves "Weichheit|Softness" "$LOCAL_CHIPS"
check_or_abort "a brush is added from the plus menu" eval 'ui tap "Bereich hinzufügen|Add local adjustment" >/dev/null; sleep 0.7; ui tap "Pinsel|Brush" >/dev/null; sleep 1; pin wait 3 "Pinsel" "Brush"'
check "Brush: Brush size moves with +, +, -" moves "Pinselgröße|Brush size" "$LOCAL_CHIPS"
check "Brush: Softness moves with +, +, -" moves "Weichheit|Softness" "$LOCAL_CHIPS"
check "Brush: a paint stroke is accepted" gesture 30 30 70 30
check "Brush: Erase can be chosen" eval 'ui tap "Radieren|Erase" >/dev/null; sleep 0.5; ui checked "Radieren|Erase"'
check "Brush: an erase stroke is accepted" gesture 40 30 60 30
check "Brush: Paint can be chosen again" eval 'ui tap "Malen|Paint" >/dev/null; sleep 0.5; ui checked "Malen|Paint"'
check "a long press on a pin opens its options" eval 'pin_act longtap "$PIN2R"; sleep 0.8; ui has "Bereich löschen|Delete local adjustment"'
check "the options delete the radial area" eval 'ui tap "Bereich löschen|Delete local adjustment" >/dev/null; sleep 1; ui wait "Bereich gelöscht|Local adjustment deleted" 4'
check "Undo on the Snackbar brings it back" eval 'ui tap "Rückgängig|Undo" >/dev/null; sleep 1.5; reveal "$PIN2R" "$PIN_ANY"'
check "and a second delete, with the radial pin selected, removes it for good" eval 'pin_act tap "$PIN2R"; sleep 0.8; ui tap "Weitere Bereichsoptionen|More local adjustment options" >/dev/null; sleep 0.7; ui tap "Bereich löschen|Delete local adjustment" >/dev/null; sleep 1.5; ! ui has "$PIN2R" && reveal "Bereich 2, Pinsel|Bereich 2, Pinsel, ausgewählt|Local 2, Brush|Local 2, Brush, selected" "$PIN_ANY"'
# Layer order and visibility: the brush (now pin 2) moves below the gradient and becomes pin 1, then is hidden.
check "Move down puts the brush first (pin 1, selected)" eval '
    pin_act tap "Bereich 2, Pinsel|Bereich 2, Pinsel, ausgewählt|Local 2, Brush|Local 2, Brush, selected"; sleep 0.8
    ui tap "Weitere Bereichsoptionen|More local adjustment options" >/dev/null; sleep 0.7
    ui tap "Nach unten|Move down" >/dev/null; sleep 1
    reveal "Bereich 1, Pinsel, ausgewählt|Local 1, Brush, selected" "$PIN_ANY"'
check "Hide in the options hides it: the menu then offers Show" eval '
    ui tap "Weitere Bereichsoptionen|More local adjustment options" >/dev/null; sleep 0.7
    ui tap "Ausblenden|Hide" >/dev/null; sleep 1
    ui tap "Weitere Bereichsoptionen|More local adjustment options" >/dev/null; sleep 0.7
    ui has "Einblenden|Show"'
back 1
save_and_leave
check "two local adjustments are in the recipe" eval 'sleep 1; [ "$(op_count a.jpg local_adjustment)" = 2 ]'
check "the recipe is version 2 (layer settings)" in_recipe a.jpg '^\{"version":2,'
check "the brush layer comes before the gradient" in_recipe a.jpg '"type":"brush".*"type":"linear_gradient"'
check "the brush layer is hidden" in_recipe a.jpg '"visible":false'
check "the gradient keeps its opacity 0.99" in_recipe a.jpg '"type":"linear_gradient"[^}]*\}, ?"opacity": ?0\.9[0-9]*[1-9]'
check "one is a linear gradient, inverted" in_recipe a.jpg '"type":"linear_gradient"[^}]*"invert":true|"invert":true[^}]*"type":"linear_gradient"'
check "one is a brush with an erase stroke" in_recipe a.jpg '"erase":true'
check "the radial gradient is gone" not_in_recipe a.jpg '"type":"radial_gradient"'

# ---- 5 Leaving, Save as copy, panel position
check_or_abort "the PNG opens in the editor" open_editor b.png image/png
tool "Licht|Light" >/dev/null; chip "Belichtung|Exposure" >/dev/null
for i in 1 2 3; do ui tap plus >/dev/null; done
back 1.5
check_or_abort "Back on a changed picture asks to save" ui wait "Änderungen speichern?|Save changes?" 4
check "the dialog offers Save, Discard and Cancel" eval 'ui has "Speichern|Save" && ui has "Verwerfen|Discard" && ui has "Abbrechen|Cancel"'
ui tap "Abbrechen|Cancel" >/dev/null; sleep 1
check "Cancel keeps the editor open" on editor.image.ImageEditorActivity
check "and keeps the edit" test -n "$(val)"
ui tap "Nach oben|Navigate up" >/dev/null; sleep 1
check "the toolbar's back arrow asks too" ui wait "Änderungen speichern?|Save changes?" 4
ui tap "Verwerfen|Discard" >/dev/null; sleep 1.5
check "Discard leaves the editor" eval '! on editor.image.ImageEditorActivity'
check "Discard writes no recipe" eval '[ -z "$(sidecar b.png)" ]'
check "Discard leaves the PNG untouched" test "$(mv_sum $DIR/b.png)" = "$SUM_B"
check_or_abort "the PNG opens again" open_editor b.png image/png
tool "Licht|Light" >/dev/null; chip "Belichtung|Exposure" >/dev/null
# A held + (about +0.1 EV) and not three taps: a tap is 0.01 EV since 1.1.1, too little for "brighter" on the export below.
hold_plus
back 1.5
ui wait "Änderungen speichern?|Save changes?" 4 >/dev/null; ui tap "Speichern|Save" >/dev/null; sleep 1.5
check "Save in the dialog writes the recipe and leaves" eval 'in_recipe b.png "\"type\":\"exposure\"" && ! on editor.image.ImageEditorActivity'
# Share on the edited picture asks which version; Back closes the question, so nothing is sent to another app.
ui tap "Teilen|Share" >/dev/null
check "Share on an edited picture asks which version" ui wait "Welche Fassung teilen?|Share which version?" 6
check "it offers Edited and Original" eval 'ui has "Bearbeitet|Edited" && ui has "Original"'
back 1
check "Back closes the question without a share sheet" eval 'on viewer.image.ImageViewerActivity && ! ui has "Welche Fassung teilen?|Share which version?"'
check_or_abort "the PNG opens a third time" open_editor b.png image/png
check "the toolbar offers Export a copy beside Save" ui wait "Als Kopie exportieren|Export a copy" 3
ui tap "Als Kopie exportieren|Export a copy" >/dev/null
# The export dialog: format (Automatic keeps a PNG as PNG and makes JPEG of a JPEG), size and metadata.
check "the export dialog offers Automatic" eval 'ui wait imageExportAuto 5 && ui tap button1 >/dev/null'
check "the export finishes with its dialog" ui wait "Kopie exportiert|Copy exported" 40
ui tap "Abbrechen|Cancel" >/dev/null; sleep 1
magic() { a shell "head -c 8 '$1' | od -An -tx1" | tr -d ' \r\n'; }
check "b-bearbeitet.png exists with the PNG signature" test "$(magic $DIR/b-bearbeitet.png)" = 89504e470d0a1a0a
check "it is not the original's bytes" eval '[ -n "$(mv_sum $DIR/b-bearbeitet.png)" ] && [ "$(mv_sum $DIR/b-bearbeitet.png)" != "$SUM_B" ]'
brighter() {
    a pull "$DIR/b-bearbeitet.png" "$tmp/out.png" >/dev/null 2>&1 || return 1
    python3 -I - "$tmp/b.png" "$tmp/out.png" <<'PY'
import sys
from PIL import Image, ImageStat
a, b = (Image.open(p).convert("RGB") for p in sys.argv[1:3])
ok = a.size == b.size and sum(ImageStat.Stat(b).mean) > sum(ImageStat.Stat(a).mean) + 3
sys.exit(0 if ok else 1)
PY
}
check "the copy is as large as the original and brighter" brighter
a shell "rm -f '$DIR/b-bearbeitet.png'"
# Export choices (#375): each one is read back from the written copy of c.jpg.
STRIP="Standort und Kameradaten entfernen|Remove location and camera details"
# strip on|off: the details checkbox of the open export dialog set to that state.
strip() { if ui checked "$STRIP"; then [ "$1" = on ] || ui tap imageExportStripMetadata >/dev/null; else [ "$1" = off ] || ui tap imageExportStripMetadata >/dev/null; fi; }
# export_with on|off ID...: Export a copy with those radio buttons and the details checkbox; waits for and closes the result.
export_with() {
    local id strip_state=$1; shift
    ui tap "Als Kopie exportieren|Export a copy" >/dev/null
    ui wait imageExportAuto 5 >/dev/null || return 1
    for id in "$@"; do ui tap "$id" >/dev/null || return 1; done
    strip "$strip_state"
    ui tap button1 >/dev/null && ui wait "Kopie exportiert|Copy exported" 60 >/dev/null || return 1
    ui tap "Abbrechen|Cancel" >/dev/null; sleep 1
}
# exported FILE FORMAT WIDTH HEIGHT stripped|kept: the copy's type and size (Pillow), and whether location and camera survived.
exported() {
    a pull "$DIR/$1" "$tmp/$1" >/dev/null 2>&1 || return 1
    python3 -I - "$tmp/$1" "$2" "$3" "$4" "$5" <<'PY'
import sys
from PIL import Image
path, fmt, width, height, meta = sys.argv[1:6]
img = Image.open(path)
img.load()  # a PNG's eXIf chunk may follow the pixels
exif = img.getexif()
# The date stays either way, which also proves this EXIF was read at all.
ok = img.format == fmt and img.size == (int(width), int(height)) and exif.get_ifd(0x8769).get(0x9003) == "2026:12:15 10:00:00"
located = 2 in exif.get_ifd(0x8825) or 0x010F in exif or 0x0110 in exif
sys.exit(0 if ok and located == (meta == "kept") else 1)
PY
}
check_or_abort "the camera JPEG opens for the export choices" open_editor c.jpg image/jpeg
check "export: WebP, long edge 1080 px, details removed" export_with on imageExportWebp imageExport1080
check "c-bearbeitet.webp is WebP, 1080 x 810, without location and camera" exported c-bearbeitet.webp WEBP 1080 810 stripped
ui tap "Als Kopie exportieren|Export a copy" >/dev/null; ui wait imageExportAuto 5 >/dev/null
check "the export dialog starts at the last choice" eval 'ui checked WebP && ui checked "Lange Kante 1080 px|Long edge 1080 px" && ui checked "$STRIP"'
ui tap button2 >/dev/null; sleep 1
check "export: JPEG, long edge 2048 px, details kept" export_with off imageExportJpeg imageExport2048
check "c-bearbeitet.jpg is JPEG, 2048 x 1536, with location and camera" exported c-bearbeitet.jpg JPEG 2048 1536 kept
check "export: PNG, long edge 4096 px, details removed" export_with on imageExportPng imageExport4096
check "c-bearbeitet.png is PNG at its own 2400 x 1800 (never enlarged), without location and camera" exported c-bearbeitet.png PNG 2400 1800 stripped
check_or_abort "the JPEG opens in the editor for its copy" open_editor a.jpg image/jpeg
ui tap "Als Kopie exportieren|Export a copy" >/dev/null
# Back to the defaults (Automatic, original size, details removed) for the next run and for the user.
check "the export dialog goes back to Automatic and original size" eval 'ui wait imageExportAuto 5 && ui tap imageExportAuto && ui tap imageExportOriginal && strip on && ui checked "$STRIP"'
ui tap button1 >/dev/null
check "the JPEG export finishes" ui wait "Kopie exportiert|Copy exported" 40
ui tap "Öffnen|Open" >/dev/null; sleep 2
check "Open shows the copy in the viewer" eval 'on viewer.image.ImageViewerActivity && ui wait "a-bearbeitet.jpg" 6'
check "a-bearbeitet.jpg exists with the JPEG signature" eval 'case "$(magic $DIR/a-bearbeitet.jpg)" in ffd8ff*) true ;; *) false ;; esac'
check "and is not the original's bytes" eval '[ "$(mv_sum $DIR/a-bearbeitet.jpg)" != "$SUM_A" ]'
# Panel position: only a wide landscape window has a side panel; the menu entry is hidden elsewhere.
if is_debuggable; then
    check_or_abort "the PNG opens for the panel menu" open_editor b.png image/png
    overflow
    if ui has "Bedienfeld unten|Panel at the bottom"; then
        PANEL_BEFORE=$(a shell "run-as $PKG cat $PREFS 2>/dev/null" | grep -o 'image_editor_panel_bottom" value="[a-z]*"')
        ui tap "Bedienfeld unten|Panel at the bottom" >/dev/null; sleep 1.5
        PANEL_AFTER=$(a shell "run-as $PKG cat $PREFS 2>/dev/null" | grep -o 'image_editor_panel_bottom" value="[a-z]*"')
        check "the panel position toggles ($PANEL_BEFORE -> $PANEL_AFTER)" test "$PANEL_AFTER" != "$PANEL_BEFORE"
        check "the tool row is still there after the move" ui has "Zuschnitt|Crop"
        overflow; ui tap "Bedienfeld unten|Panel at the bottom" >/dev/null; sleep 1.5
        # Never written means the default: the panel at the bottom.
        check "and it moves back" test "$(a shell "run-as $PKG cat $PREFS 2>/dev/null" | grep -o 'image_editor_panel_bottom" value="[a-z]*"')" = "${PANEL_BEFORE:-image_editor_panel_bottom\" value=\"true\"}"
    else
        echo "SKIP panel position (this window has no side panel; the farm's landscape run on a tablet checks it)"
        back 1
    fi
else
    echo "SKIP panel position (release build: preferences are not readable)"
fi
finish
