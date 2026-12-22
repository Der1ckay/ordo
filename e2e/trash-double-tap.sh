#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: timeout=300
# --write: delete confirmation and Empty trash accept one action when tapped twice. Creates two text files in
# /storage/emulated/0/ordo-e2e-trash-tap, moves them to Ordo's trash, and permanently deletes only those entries.
# Back and rotation cancel the empty-trash question without changing the files. The EXIT trap removes every own file
# and trash entry even when a check aborts.
. "$(dirname "$0")/lib.sh" "$@"
REL=ordo-e2e-trash-tap
DIR=/storage/emulated/0/$REL
TMP=$(mktemp)
OLD_ROT=$(a shell settings get system user_rotation | tr -d '\r')
OLD_AUTO=$(a shell settings get system accelerometer_rotation | tr -d '\r')
trap 'a shell settings put system user_rotation "${OLD_ROT:-0}" >/dev/null 2>&1; a shell settings put system accelerometer_rotation "${OLD_AUTO:-1}" >/dev/null 2>&1; trash_drop "$REL"; a shell "rm -rf $DIR" >/dev/null 2>&1; rm -f "$TMP"' EXIT
printf '%s\n' ordo-e2e-trash-double-tap > "$TMP"
a shell "rm -rf $DIR; mkdir -p $DIR"
a push "$TMP" "$DIR/one.txt" >/dev/null
a push "$TMP" "$DIR/two.txt" >/dev/null
sum=$(a shell "md5sum $DIR/one.txt" | awk '{print $1}')

open_folder() {
    a shell am start -W -a android.intent.action.VIEW -d "file://$DIR" -t inode/directory \
        -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" >/dev/null
    wait_on filelist.FileListActivity 6 && ui wait "${1:-one.txt}" 8
}
double_tap() {
    local x1 y1 x2 y2
    read -r x1 y1 x2 y2 < <(ui bounds "$1" | head -1)
    [ -n "${y2:-}" ] || return 1
    a shell "input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2)); input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2))"
}
open_trash() {
    launch
    ui tap menuButton >/dev/null
    for _ in 1 2 3 4 5 6 7 8; do ui has "Papierkorb|Trash" titleText && break; scroll_in up titleText || break; done
    ui tap "Papierkorb|Trash" titleText >/dev/null
    wait_on trash.TrashActivity 6
}
no_retry_error() { ! ui has "Erneut versuchen|Retry"; }
ask_empty_trash() {
    ui tap "Weitere Optionen|More options" >/dev/null
    ui tap "Papierkorb leeren|Empty trash" >/dev/null
    ui wait "Endgültig löschen|Delete permanently" 5
}

launch
check_or_abort "the test folder opens" open_folder; guard
ui longtap one.txt nameText >/dev/null
ui tap selectionDeleteButton >/dev/null
check_or_abort "delete asks before moving the file to trash" ui see "In den Papierkorb|Move to trash" button1
check_or_abort "the move-to-trash action can be double-tapped" double_tap button1
check "one double-tapped delete makes exactly one trash entry" eventually 15 eval '[ "$(trash_count "$REL")" = 1 ]'
check "the moved file left its folder" a shell "test ! -e $DIR/one.txt"
check "the untouched file kept its bytes" test "$(a shell "md5sum $DIR/two.txt" | awk '{print $1}')" = "$sum"
sleep 2 # deliberate: a second queued delete job would fail and show its retry dialog in this window
check "the second tap shows no false retry error" no_retry_error

# Move the second file normally so Empty trash has two entries only if a broken first double tap duplicated metadata.
check_or_abort "the folder is still open for the second file" open_folder two.txt; guard
ui longtap two.txt nameText >/dev/null
ui tap selectionDeleteButton >/dev/null
ui tap "In den Papierkorb|Move to trash" button1 >/dev/null
check "both own files are in the trash once" eventually 15 eval '[ "$(trash_count "$REL")" = 2 ]'
check "both source paths are gone" a shell "test ! -e $DIR/one.txt -a ! -e $DIR/two.txt"

# A trash of thousands of entries loads at about 1 ms each (S21: 6000, 7.12.2026).
check_or_abort "the trash opens with an own entry" eval 'open_trash && ui wait "one.txt|two.txt" 40'; guard
check_or_abort "Empty trash asks for confirmation" ask_empty_trash
back
check "Back keeps both trash entries" test "$(trash_count "$REL")" = 2

check_or_abort "the empty-trash confirmation opens again" ask_empty_trash
other=1; [ "${OLD_ROT:-0}" = 1 ] && other=0
a shell settings put system accelerometer_rotation 0
a shell settings put system user_rotation "$other"; sleep 2 # deliberate: the activity is recreated and the dialog is put back
check_or_abort "the confirmation survives rotation" ui see "Endgültig löschen|Delete permanently" button1
back
a shell settings put system user_rotation "${OLD_ROT:-0}"
a shell settings put system accelerometer_rotation "${OLD_AUTO:-1}"
check "rotation then cancel keeps both trash entries" test "$(trash_count "$REL")" = 2

check_or_abort "the final empty-trash confirmation opens" ask_empty_trash
check_or_abort "the permanent-delete action can be double-tapped" double_tap button1
check "a double tap permanently deletes every own entry exactly once" eventually 20 eval '[ "$(trash_count "$REL")" = 0 ]'
check "the trash becomes empty of the test files" ui waitgone "one.txt|two.txt" 8
sleep 2 # deliberate: a second queued permanent-delete job would fail and show its retry dialog in this window
check "the second empty-trash tap shows no false retry error" no_retry_error
check "no test file returned to its original folder" a shell "test ! -e $DIR/one.txt -a ! -e $DIR/two.txt"
finish
