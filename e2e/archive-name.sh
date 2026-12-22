#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: timeout=420
# --write: archive-name validation and a 24-file archive. Creates /storage/emulated/0/ordo-e2e-archive-name and
# removes it on EXIT. Blank/whitespace, slash, duplicate and >255-byte final names stay in the dialog and create
# nothing; Back and rotation preserve the source files. A valid archive is non-empty and all source MD5s survive.
. "$(dirname "$0")/lib.sh" "$@"
REL=ordo-e2e-archive-name
DIR=/storage/emulated/0/$REL
TMP=$(mktemp)
ARCHIVE=$(mktemp)
OLD_ROT=$(a shell settings get system user_rotation | tr -d '\r')
OLD_AUTO=$(a shell settings get system accelerometer_rotation | tr -d '\r')
trap 'a shell settings put system user_rotation "${OLD_ROT:-0}" >/dev/null 2>&1; a shell settings put system accelerometer_rotation "${OLD_AUTO:-1}" >/dev/null 2>&1; a shell "rm -rf $DIR" >/dev/null 2>&1; rm -f "$TMP" "$ARCHIVE"' EXIT
printf '%s\n' ordo-e2e-archive-name > "$TMP"
a shell "rm -rf $DIR; mkdir -p $DIR"
for i in $(seq -w 1 24); do a push "$TMP" "$DIR/source-$i.txt" >/dev/null; done
a push "$TMP" "$DIR/existing.zip" >/dev/null
before=$(a shell "cd $DIR && md5sum source-*.txt" | tr -d '\r')
existing_sum=$(a shell "md5sum $DIR/existing.zip" | awk '{print $1}')

open_folder() {
    a shell am start -W -a android.intent.action.VIEW -d "file://$DIR" -t inode/directory \
        -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" >/dev/null
    wait_on filelist.FileListActivity 6 && ui wait source-01.txt 8
}
open_archive_for_all() {
    open_folder || return 1
    ui longtap source-01.txt nameText >/dev/null
    ui tap selectionMoreButton >/dev/null
    ui tap "Alles auswählen|Select all" >/dev/null
    ui tap selectionMoreButton >/dev/null
    more_entry "Komprimieren|Compress"
    ui tap "Komprimieren|Compress" >/dev/null
    ui wait "Archiv erstellen|Create archive" 5 || return 1
    # Ordo remembers the last type; another suite may have left .tar.xz (A15, 15.12.2026), and the names here are ZIPs.
    ui tap zipRadio >/dev/null
}
clear_name() {
    ui tap nameEdit >/dev/null
    a shell "input keyevent KEYCODE_MOVE_END; for i in \$(seq 300); do input keyevent KEYCODE_DEL; done"
}
set_name() {
    clear_name
    [ -z "$1" ] || a shell input text "$1"
}
# A landscape phone opens the keyboard full screen over the dialog (Samsung, A15): a tap on OK landed on the keyboard.
confirm() { ime_off; ui tap button1 >/dev/null; }
dialog_open() { ui has "Archiv erstellen|Create archive"; }
sources_unchanged() { [ "$(a shell "cd $DIR && md5sum source-*.txt" | tr -d '\r')" = "$before" ]; }

launch
check_or_abort "24 files open in the test folder" open_archive_for_all; guard
set_name ""
confirm
check "an empty base name stays in the archive dialog" dialog_open
check "an empty base name shows the shared error" ui has "Dateiname darf nicht leer sein|File name cannot be empty"
check "an empty base name creates no hidden .zip" a shell "test ! -e '$DIR/.zip'"

clear_name
a shell input keyevent KEYCODE_SPACE KEYCODE_SPACE KEYCODE_SPACE
confirm
check "a whitespace-only base name stays in the archive dialog" dialog_open
check "a whitespace-only base name creates no hidden .zip" a shell "test ! -e '$DIR/.zip'"

set_name "bad/name"
confirm
check "a slash stays in the archive dialog" dialog_open
check "a slash shows the shared invalid-name error" ui has "Ungültiger Dateiname|Invalid file name"
check "a slash creates no path or archive" a shell "test ! -e '$DIR/bad' -a ! -e '$DIR/bad/name.zip'"

set_name "existing"
confirm
check "a duplicate final name stays in the archive dialog" dialog_open
check "a duplicate shows the shared already-exists error" ui has "Eine Datei mit diesem Namen existiert bereits|A file with this name already exists"
check "the duplicate file keeps its bytes" test "$(a shell "md5sum $DIR/existing.zip" | awk '{print $1}')" = "$existing_sum"

long_name=$(printf 'a%.0s' $(seq 1 252))
set_name "$long_name"
confirm
check "a final name over 255 UTF-8 bytes stays in the archive dialog" dialog_open
check "an overlong name shows the shared invalid-name error" ui has "Ungültiger Dateiname|Invalid file name"
check "an overlong archive was not created" a shell "test ! -e '$DIR/$long_name.zip'"

for i in 1 2 3; do dialog_open || break; back 1; done
check "Back cancels archive creation" ui waitgone "Archiv erstellen|Create archive" 5
check "cancelling halfway leaves all 24 source files byte-for-byte" sources_unchanged

check_or_abort "the archive dialog opens again for rotation" open_archive_for_all; guard
set_name rotated-many
other=1; [ "${OLD_ROT:-0}" = 1 ] && other=0
a shell settings put system accelerometer_rotation 0
a shell settings put system user_rotation "$other"
check_or_abort "the archive dialog and entered base name survive rotation" ui see rotated-many nameEdit
a shell settings put system user_rotation "${OLD_ROT:-0}"
a shell settings put system accelerometer_rotation "${OLD_AUTO:-1}"
confirm
check "the valid archive is written after rotation" eventually 30 a shell "test -s $DIR/rotated-many.zip"
check "archiving many files leaves all 24 source files byte-for-byte" sources_unchanged
check "the valid archive and the 25 original files are the only entries" test "$(a shell "find $DIR -mindepth 1 -maxdepth 1 | wc -l" | tr -d '\r ')" = 26
a pull "$DIR/rotated-many.zip" "$ARCHIVE" >/dev/null
check "the archive on disk contains all 24 sources and the selected existing ZIP" python3 -c '
import sys, zipfile
names = set(zipfile.ZipFile(sys.argv[1]).namelist())
expected = {f"source-{i:02}.txt" for i in range(1, 25)} | {"existing.zip"}
raise SystemExit(names != expected)
' "$ARCHIVE"
finish
