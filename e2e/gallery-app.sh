#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: timeout=900
# Ordo Bilder (the gallery as its own app), WRITES: creates /storage/emulated/0/Pictures/ordo-e2e-gallery with three
# pictures (Pillow on the host; the first has an edit recipe beside it) and a broken .jpg, and removes it again, with
# their MediaStore rows.
# Starts the Ordo Bilder activity: the timeline lists the three pictures (the edited one says so), the Albums tab lists the
# folder and opens it, its back arrow returns to the albums; search filters by name and Back closes it; a long press selects
# ("1 selected"), a tap adds ("2 selected"), a tap on a selected one removes it, Cancel clears; with a copied recipe the
# selection bar offers "Paste settings", whose dialog writes a recipe next to the picture; a tap opens the viewer and Back
# returns; "Show as list" in the overflow opens the file list and Back returns; Back leaves the app. The recipe clipboard
# is put back to what it was. A fourth file, g4-broken.jpg, holds no picture: its tile says "Preview unavailable" and
# shows the broken-image pictogram in its middle (a screenshot), the good tiles do not say so.
. "$(dirname "$0")/lib.sh" "$@"
DIR=/storage/emulated/0/Pictures/ordo-e2e-gallery
PREFS="shared_prefs/${PKG}_preferences.xml"
tmp=$(mktemp -d)
CLIP_BEFORE=$(a shell "run-as $PKG grep -c image_edit_recipe_clipboard $PREFS 2>/dev/null" | tr -d '\r ')
scan() { a shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file://$1" >/dev/null 2>&1; }
cleanup() {
    a shell am force-stop "$PKG"
    [ "${CLIP_BEFORE:-}" = 0 ] && a shell "run-as $PKG sed -i '/image_edit_recipe_clipboard/d' $PREFS" >/dev/null 2>&1
    local f; for f in g1-alpha.jpg g2-beta.jpg g3-gamma.png g4-broken.jpg; do scan "$DIR/$f"; done
    a shell "rm -rf $DIR"
    for f in g1-alpha.jpg g2-beta.jpg g3-gamma.png g4-broken.jpg; do scan "$DIR/$f"; done
    [ -n "${SWITCHED_ON:-}" ] && images_switch
    rm -rf "$tmp"
}
trap cleanup EXIT

python3 -I - "$tmp" <<'PY' || { echo "SKIP gallery (Pillow is missing on the host)"; exit 0; }
import sys
from PIL import Image
root = sys.argv[1]
for name, fmt, colour in (("g1-alpha.jpg", "JPEG", (220, 80, 60)), ("g2-beta.jpg", "JPEG", (60, 180, 90)), ("g3-gamma.png", "PNG", (70, 90, 210))):
    Image.new("RGB", (640, 480), colour).save(f"{root}/{name}", fmt)
PY
printf '{"version":1,"operations":[{"type":"exposure","ev":0.5}]}' > "$tmp/recipe.json"
# Not a picture at all: its thumbnail fails to load.
printf 'not a picture\n' > "$tmp/g4-broken.jpg"
a shell "rm -rf $DIR; mkdir -p $DIR"
for f in g1-alpha.jpg g2-beta.jpg g3-gamma.png g4-broken.jpg; do push_checked "$tmp/$f" "$DIR/$f" || { echo "ABORT: push failed"; exit 3; }; done
push_checked "$tmp/recipe.json" "$DIR/g1-alpha.jpg.ordo-edit.json" || exit 3
for f in g1-alpha.jpg g2-beta.jpg g3-gamma.png g4-broken.jpg; do scan "$DIR/$f"; done
indexed() {
    local i; for i in $(seq 20); do
        [ "$(a shell content query --uri content://media/external/images/media --projection _display_name \
            --where "\"_data LIKE '%/ordo-e2e-gallery/%'\"" 2>/dev/null | grep -c '^Row')" -ge 3 ] && return 0
        sleep 1
    done
    return 1
}
check_or_abort "MediaStore indexed the three pictures" indexed

wake; grant; a logcat -b crash -c
a shell am force-stop "$PKG"
# The row of a picture: its description is "name, section[, Edited][, Selected]".
desc_of() { ui texts | awk -F'|' -v n="$1" 'index($3, n ",") == 1 || $3 == n { print $3; exit }'; }
row_shown() { [ -n "$(desc_of "$1")" ]; }
tap_row() { local d; d=$(desc_of "$1"); [ -n "$d" ] && ui tap "$d" >/dev/null; }
long_row() { local d; d=$(desc_of "$1"); [ -n "$d" ] && ui longtap "$d" >/dev/null; }
row_has() { desc_of "$1" | grep -Eq "$2"; }
overflow() { ui tap "Weitere Optionen|More options" >/dev/null && sleep 0.8; }
exists() { [ "$(a shell "test -e '$1' && echo y" | tr -d '\r')" = y ]; }

# The gallery activity is not exported (#411): start Ordo Bilder through its launcher alias (one per icon colour),
# which exists only while Ordo Bilder is switched on in Settings > Built-in apps.
images_alias() {
    a shell "cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER $PKG" \
        | tr -d '\r' | grep -o "[^ ]*launcher\.Images[A-Za-z]*" | head -1
}
# The shell may not switch an app component (SecurityException, Tab S9 17.12.2026): the switch in Settings > Built-in
# apps does it, as a user would (as in launcher-icons.sh).
images_switch() {
    a shell am start -W -n "$PKG/me.zhanghai.android.files.settings.SettingsActivity" >/dev/null; guard
    ui tap "Eingebaute Apps|Built-in apps" >/dev/null; ui wait "Ordo Bilder|Ordo Images" 8 >/dev/null; guard
    local before; before=$(images_alias)
    ui tap "Ordo Bilder|Ordo Images" title >/dev/null
    local end=$((SECONDS + 8)); while [ "$(images_alias)" = "$before" ] && [ $SECONDS -lt $end ]; do sleep 0.5; done
    a shell am force-stop "$PKG"
}
IMAGES=$(images_alias)
# Off by default (a fresh install): switched on for this run and off again afterwards.
if [ -z "$IMAGES" ]; then
    SWITCHED_ON=1
    images_switch
    IMAGES=$(images_alias)
    check_or_abort "Ordo Bilder is switched on in Settings" test -n "$IMAGES"
fi
a shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n "$IMAGES" >/dev/null
# Started through the alias, the activity carries the alias's name (launcher.Images<Colour>), not ImagesLauncherActivity.
GALLERY=launcher.${IMAGES##*launcher.}
check_or_abort "Ordo Bilder opens its gallery" wait_on "$GALLERY" 8
guard
check "the timeline and albums tabs are there" eval 'ui wait "Zeitleiste|Timeline" 6 && ui has "Alben|Albums"'
check_or_abort "the timeline lists the first picture" eventually 12 row_shown g1-alpha.jpg
check "and the second" row_shown g2-beta.jpg
check "and the third" row_shown g3-gamma.png
check "the picture with a recipe says Edited" row_has g1-alpha.jpg 'Bearbeitet|Edited'
check "the others do not" eval '! row_has g2-beta.jpg "Bearbeitet|Edited"'

# A tile whose thumbnail fails (#387): it says so, and draws the broken-image pictogram instead of an empty surface.
UNAVAILABLE="Vorschau nicht verfügbar|Preview unavailable"
check "the broken file's tile says its preview is unavailable" eventually 10 row_has g4-broken.jpg "$UNAVAILABLE"
check "a loaded tile does not" eval '! row_has g2-beta.jpg "$UNAVAILABLE"'
placeholder_drawn() {
    local x1 y1 x2 y2
    read -r x1 y1 x2 y2 < <(ui bounds "$(desc_of g4-broken.jpg)" | head -1)
    [ -n "${y2:-}" ] && screenshot "$tmp/shot.png" || return 1
    python3 -I - "$tmp/shot.png" "$x1" "$y1" "$x2" "$y2" <<'PY'
import sys
from PIL import Image
img = Image.open(sys.argv[1]).convert("RGB")
x1, y1, x2, y2 = map(int, sys.argv[2:6])
w, h = x2 - x1, y2 - y1
fill = img.getpixel((x1 + w // 5, y1 + h // 5))
# The pictogram is 28 % of the tile, centred: part of the middle fifth stands out from the fill; an empty tile has none.
box = img.crop((x1 + w * 2 // 5, y1 + h * 2 // 5, x1 + w * 3 // 5, y1 + h * 3 // 5))
far = sum(1 for p in box.getdata() if sum(abs(a - b) for a, b in zip(p, fill)) > 60)
sys.exit(0 if far * 50 > box.width * box.height else 1)
PY
}
check "and shows the broken-image pictogram in its middle" placeholder_drawn

ui tap "Alben|Albums" >/dev/null
check_or_abort "the Albums tab lists the folder" eventually 6 ui has ordo-e2e-gallery
ui tap ordo-e2e-gallery >/dev/null
check "an album opens its three pictures" eventually 6 eval 'row_shown g1-alpha.jpg && row_shown g3-gamma.png'
ui tap "Nach oben|Navigate up" >/dev/null
check "the back arrow returns to the albums" eventually 6 ui has ordo-e2e-gallery
ui tap "Zeitleiste|Timeline" >/dev/null
check "the Timeline tab is back" eventually 6 row_shown g1-alpha.jpg

# Search by name.
ui tap action_search >/dev/null; sleep 1
a shell input text gamma; a shell input keyevent KEYCODE_ENTER; sleep 2
check "search keeps the matching picture" row_shown g3-gamma.png
check "and hides the others" eval '! row_shown g1-alpha.jpg && ! row_shown g2-beta.jpg'
a shell input keyevent KEYCODE_BACK; sleep 1
row_shown g1-alpha.jpg || { a shell input keyevent KEYCODE_BACK; sleep 1; }
check "Back closes the search and the list is complete again" eventually 6 eval 'row_shown g1-alpha.jpg && row_shown g2-beta.jpg'

# Selection.
check_or_abort "a long press selects a picture" eval 'long_row g1-alpha.jpg; ui wait "1 ausgewählt|1 selected" 5'
check "the selected picture says so" row_has g1-alpha.jpg 'Ausgewählt|Selected'
check "the selection bar offers Cancel" ui has "Abbrechen|Cancel"
check "a tap adds a second picture" eval 'tap_row g2-beta.jpg; ui wait "2 ausgewählt|2 selected" 5'
check "a tap on a selected picture removes it" eval 'tap_row g2-beta.jpg; ui wait "1 ausgewählt|1 selected" 5'
ui tap "Abbrechen|Cancel" >/dev/null; sleep 1
check "Cancel clears the selection" eval '! ui has "Abbrechen|Cancel" && ! row_has g1-alpha.jpg "Ausgewählt|Selected"'

# Copy a recipe in the viewer, paste it from the gallery's selection bar.
check_or_abort "a tap on a picture opens the viewer" eval 'tap_row g1-alpha.jpg; wait_on viewer.image.ImageViewerActivity 8'
overflow; ui tap "Einstellungen kopieren|Copy settings" >/dev/null; sleep 1
back 1.5
check "Back returns to the gallery" on "$GALLERY"
check_or_abort "a long press on the second picture selects it" eval 'long_row g2-beta.jpg; ui wait "1 ausgewählt|1 selected" 5'
check "the selection bar offers Paste settings" ui wait "Einstellungen einfügen|Paste settings" 4
ui tap "Einstellungen einfügen|Paste settings" >/dev/null
check "its dialog asks what to apply" ui wait "Zuschnitt und Drehung übernehmen|Apply crop and rotation" 4
ui tap button1 >/dev/null
check "the paste writes the recipe next to the picture" eventually 15 eval 'a shell "cat $DIR/g2-beta.jpg.ordo-edit.json 2>/dev/null" | grep -q "\"type\":\"exposure\""'
ui has "Abbrechen|Cancel" && { ui tap "Abbrechen|Cancel" >/dev/null; sleep 1; }

# Show as list, and leaving.
overflow
check "the overflow offers Show as list" ui wait "Als Liste anzeigen|Show as list" 4
ui tap "Als Liste anzeigen|Show as list" >/dev/null
check "it opens the file list" wait_on filelist.FileListActivity 8
back 1.5
check "Back returns to the gallery" on "$GALLERY"
back 1.5
check "Back leaves Ordo Bilder" eval '! on "$GALLERY"'
finish
