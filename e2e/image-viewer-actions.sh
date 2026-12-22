#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: timeout=900
# Picture viewer, every button, WRITES: creates /storage/emulated/0/ordo-e2e-viewer with 01-a.jpg, 02-b.jpg and 03-c.png
# (Pillow on the host) and removes it again. Opened from the folder list, the viewer shows the title and the "1/3" count;
# a sideways swipe goes to the next picture and back; Share asks "Edited" or "Original" (the first picture has a recipe)
# and then opens the system chooser, with the original from the bottom bar and the edit from the overflow (Back returns);
# the bottom bar's and the overflow's Edit open the editor, which Back closes without a question while nothing changed;
# Delete asks and Cancel keeps the file; the overflow lists Edit, Share and Delete and, with a recipe next to the picture,
# Copy settings; Paste settings opens its dialog (Cancel closes it) and its Paste writes the recipe next to the
# second picture while its bytes stay the same. The clipboard of the recipes is put back to what it was.
. "$(dirname "$0")/lib.sh" "$@"
DIR=/storage/emulated/0/ordo-e2e-viewer
PREFS="shared_prefs/${PKG}_preferences.xml"
tmp=$(mktemp -d)
CLIP_BEFORE=$(a shell "run-as $PKG grep -c image_edit_recipe_clipboard $PREFS 2>/dev/null" | tr -d '\r ')
cleanup() {
    a shell am force-stop "$PKG"
    [ "${CLIP_BEFORE:-}" = 0 ] && a shell "run-as $PKG sed -i '/image_edit_recipe_clipboard/d' $PREFS" >/dev/null 2>&1
    a shell "rm -rf $DIR"; rm -rf "$tmp"
}
trap cleanup EXIT

python3 -I - "$tmp" <<'PY' || { echo "SKIP image viewer actions (Pillow is missing on the host)"; exit 0; }
import sys
from PIL import Image
root = sys.argv[1]
for name, fmt, colour in (("01-a.jpg", "JPEG", (200, 60, 60)), ("02-b.jpg", "JPEG", (60, 200, 60)), ("03-c.png", "PNG", (60, 60, 200))):
    Image.new("RGB", (640, 480), colour).save(f"{root}/{name}", fmt)
PY
a shell "rm -rf $DIR; mkdir -p $DIR"
for f in 01-a.jpg 02-b.jpg 03-c.png; do push_checked "$tmp/$f" "$DIR/$f" || { echo "ABORT: push failed"; exit 3; }; done
# A saved recipe beside the first picture: the viewer then offers "Copy settings".
printf '{"version":1,"operations":[{"type":"exposure","ev":0.5}]}' > "$tmp/recipe.json"
push_checked "$tmp/recipe.json" "$DIR/01-a.jpg.ordo-edit.json" || exit 3
SUM_A=$(mv_sum "$DIR/01-a.jpg"); SUM_B=$(mv_sum "$DIR/02-b.jpg")

wake; grant; a logcat -b crash -c
a shell am force-stop "$PKG"
overflow() { ui tap "Weitere Optionen|More options" >/dev/null && sleep 0.8; }
exists() { [ "$(a shell "test -e '$1' && echo y" | tr -d '\r')" = y ]; }
in_recipe() { eventually 15 eval "a shell \"cat '$DIR/$1.ordo-edit.json' 2>/dev/null\" | grep -q '$2'"; }
# The system took the focus away from Ordo (the share chooser, the file picker); $1 half-seconds at most (default 6).
system_focus() {
    local i; for i in $(seq "${1:-6}"); do
        a shell dumpsys window | grep -m1 mCurrentFocus | grep -qv "$PKG" && return 0; sleep 0.5
    done
    return 1
}

a shell am start -W -a android.intent.action.VIEW -d "file://$DIR" -t inode/directory \
    -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" >/dev/null
guard
check_or_abort "the test folder lists the first picture" ui wait 01-a.jpg 10
ui tap 01-a.jpg >/dev/null
check_or_abort "a tap opens the viewer" wait_on viewer.image.ImageViewerActivity 8
guard
check "the title is the file name" ui wait 01-a.jpg 6
check "the count says 1/3" ui wait "1/3" 4
check "the bottom bar offers Share, Edit and Delete" eval 'ui has "Teilen|Share" && ui has "Bearbeiten|Edit" && ui has "Löschen|Delete"'

read -r W H < <(screen_size)
a shell input swipe $((W * 8 / 10)) $((H / 2)) $((W * 2 / 10)) $((H / 2)) 300; sleep 1.2
check "a swipe to the left shows the second picture (2/3)" ui wait "02-b.jpg" 5
a shell input swipe $((W * 2 / 10)) $((H / 2)) $((W * 8 / 10)) $((H / 2)) 300; sleep 1.2
check "a swipe to the right goes back (1/3)" ui wait "1/3" 5

# Share: the first picture has a recipe, so Share asks which version first (Edited is preselected); after the choice the
# system chooser takes the focus; Back brings the viewer back.
ui tap "Teilen|Share" >/dev/null
check "the bottom bar's Share asks which version" ui wait "Welche Fassung teilen?|Share which version?" 6
check "it offers Edited and Original" eval 'ui has "Bearbeitet|Edited" && ui has "Original"'
ui tap "Original" >/dev/null; sleep 0.5; ui tap button1 >/dev/null
check "the bottom bar's Share opens the system chooser with the original" system_focus
a shell input keyevent KEYCODE_BACK; sleep 1.5; guard
check "Back from the chooser returns to the viewer" on viewer.image.ImageViewerActivity
overflow
check "the overflow lists Edit" ui has "Bearbeiten|Edit"
check "the overflow lists Share" ui has "Teilen|Share"
check "the overflow lists Delete" ui has "Löschen|Delete"
check "the overflow offers Copy settings (a recipe is next to the picture)" ui wait "Einstellungen kopieren|Copy settings" 5
ui tap "Teilen|Share" >/dev/null
check "the overflow's Share asks too" ui wait "Welche Fassung teilen?|Share which version?" 6
# The edited version asks for the export choices, is rendered (a progress dialog may show), then the chooser opens.
ui tap button1 >/dev/null
check "the edited version asks for format and size" eval 'ui wait imageExportAuto 5 && ui tap button1 >/dev/null'
check "the overflow's Share opens the chooser with the edited version" system_focus 30
a shell input keyevent KEYCODE_BACK; sleep 1.5; guard

# Edit, from the overflow and from the bottom bar; without a change Back closes the editor with no question.
overflow; ui tap "Bearbeiten|Edit" >/dev/null
check "the overflow's Edit opens the editor" wait_on editor.image.ImageEditorActivity 8
back 1.5
check "Back on an unchanged picture leaves without a question" on viewer.image.ImageViewerActivity
ui tap "Bearbeiten|Edit" >/dev/null
check "the bottom bar's Edit opens the editor" wait_on editor.image.ImageEditorActivity 8
back 1.5
check "and Back returns again" on viewer.image.ImageViewerActivity

# Copy settings, then Paste settings on the second picture.
overflow; ui tap "Einstellungen kopieren|Copy settings" >/dev/null
ui see "Einstellungen kopiert|Settings copied" || echo "INFO the 'Settings copied' toast was not seen (a toast is not always in the screen dump)"
a shell input swipe $((W * 8 / 10)) $((H / 2)) $((W * 2 / 10)) $((H / 2)) 300; sleep 1.5
check_or_abort "the second picture is shown" ui wait 02-b.jpg 5
overflow
check "the second picture has nothing to copy" eval '! ui has "Einstellungen kopieren|Copy settings"'
check "the second picture offers Paste settings" ui has "Einstellungen einfügen|Paste settings"
ui tap "Einstellungen einfügen|Paste settings" >/dev/null
check "Paste settings asks what to apply" ui wait "Zuschnitt und Drehung übernehmen|Apply crop and rotation" 4
ui tap "Abbrechen|Cancel" >/dev/null; sleep 1
check "Cancel closes the dialog and writes nothing" eval '! exists "$DIR/02-b.jpg.ordo-edit.json" && ! ui has "Zuschnitt und Drehung übernehmen|Apply crop and rotation"'
overflow; ui tap "Einstellungen einfügen|Paste settings" >/dev/null
ui wait "Zuschnitt und Drehung übernehmen|Apply crop and rotation" 4 >/dev/null
ui tap "Zuschnitt und Drehung übernehmen|Apply crop and rotation" >/dev/null; sleep 0.5
ui tap button1 >/dev/null; sleep 2
check "Paste writes the recipe next to the second picture" in_recipe 02-b.jpg '"type":"exposure"'
check "and the picture's bytes stay the same" test "$(mv_sum $DIR/02-b.jpg)" = "$SUM_B"
check "the first picture's bytes stay the same" test "$(mv_sum $DIR/01-a.jpg)" = "$SUM_A"

# Delete asks first; Cancel keeps the file, from the bottom bar and from the overflow.
ui tap "Löschen|Delete" >/dev/null
check "the bottom bar's Delete asks" ui wait button1 4
ui tap "Abbrechen|Cancel" >/dev/null; sleep 1
check "Cancel keeps the picture" exists "$DIR/02-b.jpg"
overflow; ui tap "Löschen|Delete" >/dev/null
check "the overflow's Delete asks too" ui wait button1 4
ui tap "Abbrechen|Cancel" >/dev/null; sleep 1
check "Cancel keeps the picture again" exists "$DIR/02-b.jpg"
check "the viewer is still open" on viewer.image.ImageViewerActivity
finish
