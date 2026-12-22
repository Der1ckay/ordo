#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# --write: "Extract" in the chooser when another app opens a ZIP (issue #241). Makes /storage/emulated/0/ordo-e2e-extract
# with its own zip (two files, one nested, and an entry named ../ordo-e2e-evil.txt), fires the VIEW intent at
# ExtractActivity as a browser's "Open with" does, takes the folder picker's default (Download) and checks that the
# picker names the archive, that the files are in Download/ordo-e2e-open, that the "../" entry did not leave that
# folder, that the picker comes back after a rotation, and that a non-archive type is refused with no picker.
# A content:// MediaStore URI of the same zip is tried the same way when the device has indexed it. Only its own
# files are removed at the end.
. "$(dirname "$0")/lib.sh" "$@"
DIR=/storage/emulated/0/ordo-e2e-extract
DL=/storage/emulated/0/Download
OUT=$DL/ordo-e2e-open
EVIL=$DL/ordo-e2e-evil.txt
COMP="$PKG/me.zhanghai.android.files.viewer.extract.ExtractActivity"
trap 'a shell "rm -rf $DIR $OUT $EVIL"; a shell settings put system accelerometer_rotation 1 >/dev/null 2>&1' EXIT
wake; grant
a shell "rm -rf $DIR $OUT $EVIL; mkdir -p $DIR"
# Built here and pushed: a() gives adb no stdin, a zip piped into "a shell cat" arrived with 0 bytes.
zip=$(mktemp --suffix=.zip)
python3 - "$zip" <<'PY'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1], "w") as z:
    z.writestr("hello.txt", "ordo-e2e-extract hello\n")
    z.writestr("sub/deep.txt", "ordo-e2e-extract deep\n")
    z.writestr("../ordo-e2e-evil.txt", "must not be written\n")
PY
push_checked "$zip" "$DIR/ordo-e2e-open.zip"; rc=$?; rm -f "$zip"
[ $rc = 0 ] || { echo "ABORT: the test zip did not arrive"; exit 1; }
view() { a shell am start -W -a android.intent.action.VIEW -t "$1" -d "file://$DIR/$2" -n "$COMP" >/dev/null; }
launch
a logcat -c

view application/zip ordo-e2e-open.zip
check_or_abort "the folder picker opens" eventually 8 eval 'ui has "Ordner wählen|Select a folder"'
check "the picker names the archive" eventually 8 eval 'ui has "ordo-e2e-open.zip"'
guard

# Rotation while the picker is open: it stays, and one pick still extracts once.
a shell settings put system accelerometer_rotation 0
a shell settings put system user_rotation 1
sleep 2
check "the picker is still there after a rotation" ui has "Ordner wählen|Select a folder"
a shell settings put system user_rotation 0
sleep 2
check_or_abort "the picker is there in portrait again" ui has "Ordner wählen|Select a folder"

ui tap action_open >/dev/null
check "hello.txt is extracted" eventually 20 eval '[ "$(a shell "cat $OUT/hello.txt" | tr -d "\r")" = "ordo-e2e-extract hello" ]'
check "the nested file is extracted" eventually 5 eval '[ "$(a shell "cat $OUT/sub/deep.txt" | tr -d "\r")" = "ordo-e2e-extract deep" ]'
check "the ../ entry did not leave the folder" eval '! a shell "test -e $EVIL"'
check "Ordo shows the target folder" eventually 8 eval 'ui has "ordo-e2e-open"'
a shell am force-stop "$PKG"

# Not an archive: refused, no picker.
view text/plain ordo-e2e-open.zip
sleep 2
check "a non-archive type opens no picker" eval '! ui has "Ordner wählen|Select a folder"'

# A content:// link, as a browser hands one over. The archive is copied while the read grant still
# holds. SKIP when this device has not indexed the zip.
a shell am force-stop "$PKG"
a shell "rm -rf $OUT"
a shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file://$DIR/ordo-e2e-open.zip" >/dev/null 2>&1
sleep 3
id=$(a shell content query --uri content://media/external/file --projection _id \
    --where "_display_name=\'ordo-e2e-open.zip\'" 2>/dev/null | grep -oE '_id=[0-9]+' | head -1 | cut -d= -f2)
if [ -n "$id" ]; then
    a shell am start -W -a android.intent.action.VIEW -t application/zip \
        -d "content://media/external/file/$id" --grant-read-uri-permission -n "$COMP" >/dev/null
    check_or_abort "a content URI opens the folder picker" eventually 12 eval 'ui has "Ordner wählen|Select a folder"'
    check "the content picker names the archive" eventually 8 eval 'ui has "ordo-e2e-open.zip"'
    ui tap action_open >/dev/null
    check "a content URI extracts into Download/ordo-e2e-open/hello.txt" eventually 20 eval '[ "$(a shell "cat $OUT/hello.txt" | tr -d "\r")" = "ordo-e2e-extract hello" ]'
    check "the content URI keeps the nested file under the archive name" eventually 5 eval '[ "$(a shell "cat $OUT/sub/deep.txt" | tr -d "\r")" = "ordo-e2e-extract deep" ]'
    check "the content URI keeps the ../ entry inside the target" eval '! a shell "test -e $EVIL"'
    a shell am start -W -a android.intent.action.VIEW -t application/zip \
        -d "content://media/external/file/$id" --grant-read-uri-permission -n "$COMP" >/dev/null
    check_or_abort "a second content extraction opens the picker" eventually 12 eval 'ui has "Ordner wählen|Select a folder"'
    ui tap action_open >/dev/null
    # By its buttons: in landscape on a phone the merge question's title is scrolled out of the dialog (A15).
    check_or_abort "a second extraction meets the same archive folder" eventually 20 eval 'ui has "Zusammenführen|Merge" button1 && ui has "Überspringen|Skip" button2'
    ui tap "Überspringen|Skip" button2 >/dev/null
    check "skipping preserves the existing extraction" eval '[ "$(a shell "cat $OUT/hello.txt" | tr -d "\r")" = "ordo-e2e-extract hello" ]'
    a shell am force-stop "$PKG"
else
    echo "SKIP content:// intent (MediaStore has not indexed the zip)"
fi
finish
