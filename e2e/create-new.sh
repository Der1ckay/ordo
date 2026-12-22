#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=1500
# --write: creating a folder and a file from the FAB (speed dial > Folder / File, CreateDirectoryDialogFragment and
# CreateFileDialogFragment), the normal way and the careless ways, each checked on disk: the new folder is a folder, the
# new file is empty; Enter on the keyboard confirms; empty name, only spaces, "/", "..", "." and a name that exists
# (file or folder, in either dialog) are refused in the dialog and nothing changes, the existing file keeps its content;
# spaces around a name are cut; a name of 255 bytes works, 256 is refused in the dialog; Cancel creates nothing; Back
# closes the speed dial first and the dialog without creating; the typed name survives a rotation; OK hit twice at the
# same instant creates once and shows no error. Emoji and umlauts cannot be typed through adb: not covered here (the
# rename suite covers a name that has them). WRITES: creates /storage/emulated/0/ordo-e2e-create and removes it at the
# end; rotation is put back.
. "$(dirname "$0")/lib.sh" "$@"
export E2E_FAST=0 # a dialog moves with the keyboard: no remembered tap spots
DIR=/storage/emulated/0/ordo-e2e-create
EMPTY_ERR="Dateiname darf nicht leer sein|File name cannot be empty"
INVALID_ERR="Ungültiger Dateiname|Invalid file name"
EXISTS_ERR="Eine Datei mit diesem Namen existiert bereits|A file with this name already exists"
FOLDER="Ordner|Folder"
FILE="Datei|File"
trap 'rot_restore; a shell "rm -rf $DIR"' EXIT

f_is() { [ "$(a shell "cat '$DIR/$1'" | tr -d '\r')" = "$2" ]; }
f_exists() { a shell "test -e '$DIR/$1'"; }
f_gone() { ! a shell "test -e '$DIR/$1'"; }
f_isdir() { a shell "test -d '$DIR/$1'"; }
f_isfile() { a shell "test -f '$DIR/$1'"; }
f_empty() { [ "$(a shell "stat -c %s '$DIR/$1'" | tr -d '\r')" = 0 ]; }
n255() { a shell "cd '$DIR' && for f in *; do [ \${#f} = 255 ] && echo x; done | wc -l" | tr -d '\r'; }
snap() { a shell "cd '$DIR' && ls -A" | tr -d '\r'; }
# open_new LABEL: the FAB, then the speed-dial entry; the name dialog is up and the keyboard is away.
open_new() {
    ui tap sd_main_fab >/dev/null
    ui wait "$1" 5 >/dev/null || return 1
    ui tap "$1" >/dev/null
    ui wait nameEdit 6 >/dev/null || return 1
    sleep 1 # deliberate: the keyboard comes up with the dialog
    ime_off
}
ok_tap() { ime_off; ui tap button1 >/dev/null; }
cancel_tap() { ime_off; ui tap button2 >/dev/null; }
dialog_up() { ui has nameEdit; }
refused() { ui see "$1" && dialog_up && [ "$(snap)" = "$before" ]; }

a shell "rm -rf '$DIR'; mkdir -p '$DIR/existsdir'"
a shell "printf '%s' exists-content > '$DIR/exists.txt'; printf '%s' inner-content > '$DIR/existsdir/inner.txt'"
check_or_abort "the test files are on disk" f_is exists.txt exists-content
rot_save

launch
open_dir "$DIR"
check_or_abort "the test folder opens" ui wait nameText 8
guard

# --- the speed dial ---
ui tap sd_main_fab >/dev/null
check "the FAB opens the speed dial with Folder and File" eval 'ui wait "$FOLDER" 5 && ui has "$FILE"'
before=$(snap)
back
check "Back closes the speed dial" eventually 5 eval '! ui has "$FOLDER"'
check "Back closed only the speed dial: the folder is still open" ui see exists.txt nameText
check "Back created nothing" test "$(snap)" = "$before"

# --- the normal way ---
check_or_abort "Folder opens the name dialog" open_new "$FOLDER"
check "the dialog starts empty" test -z "$(edit_text nameEdit)"
type_text newdir; ok_tap
check "the new folder exists and is a folder" eventually 10 f_isdir newdir
check "the new folder is empty" test -z "$(a shell "ls -A '$DIR/newdir'" | tr -d '\r')"
check "the list shows the new folder" ui see newdir nameText
check_or_abort "File opens the name dialog" open_new "$FILE"
check "the dialog starts empty" test -z "$(edit_text nameEdit)"
type_name newfile.txt; ok_tap
check "the new file exists and is a file" eventually 10 f_isfile newfile.txt
check "the new file is empty" f_empty newfile.txt
check "the list shows the new file" ui see newfile.txt nameText

# --- Enter on the keyboard confirms ---
check_or_abort "File opens the name dialog (Enter)" open_new "$FILE"
type_name entered.txt; a shell input keyevent KEYCODE_ENTER
check "Enter on the keyboard creates the file" eventually 10 f_isfile entered.txt
check "the dialog is closed" ui waitgone nameEdit 5

# --- names that are refused: one dialog per kind, one refusal after the other ---
for kind in "$FILE" "$FOLDER"; do
    check_or_abort "$kind opens the name dialog (refusals)" open_new "$kind"
    before=$(snap)
    ok_tap
    check "$kind: an empty name is refused" refused "$EMPTY_ERR"
    type_text '%s%s%s'; ok_tap
    check "$kind: a name of only spaces is refused" refused "$EMPTY_ERR"
    clear_field; type_text 'a/b'; ok_tap
    check "$kind: a name with a slash is refused" refused "$INVALID_ERR"
    check "$kind: the slash made no folder" f_gone a
    clear_field; type_name '..'; ok_tap
    check "$kind: \"..\" is refused" refused "$INVALID_ERR"
    clear_field; type_name '.'; ok_tap
    check "$kind: \".\" is refused" refused "$INVALID_ERR"
    clear_field; type_name 'exists.txt'; ok_tap
    check "$kind: the name of an existing file is refused" refused "$EXISTS_ERR"
    check "$kind: the existing file kept its content" f_is exists.txt exists-content
    clear_field; type_text 'existsdir'; ok_tap
    check "$kind: the name of an existing folder is refused" refused "$EXISTS_ERR"
    check "$kind: the existing folder kept its content" f_is existsdir/inner.txt inner-content
    cancel_tap
    check "$kind: Cancel closes the dialog" ui waitgone nameEdit 5
    check "$kind: no refusal changed the folder" test "$(snap)" = "$before"
done

# --- cancel and Back with a typed name ---
check_or_abort "Folder opens the name dialog (cancel)" open_new "$FOLDER"
before=$(snap)
type_text nope; cancel_tap
check "Cancel closes the dialog" ui waitgone nameEdit 5
check "Cancel created nothing" test "$(snap)" = "$before"
check_or_abort "File opens the name dialog (Back)" open_new "$FILE"
type_text nope
for _ in 1 2 3; do dialog_up || break; back; done
check "Back closes the dialog" ui waitgone nameEdit 5
check "Back created nothing" test "$(snap)" = "$before"

# --- spaces around the name are cut ---
check_or_abort "File opens the name dialog (spaces)" open_new "$FILE"
type_name '%s%sspaced.txt%s%s'; ok_tap
check "spaces around a name are cut" eventually 10 f_isfile spaced.txt

# --- the typed name survives a rotation ---
check_or_abort "Folder opens the name dialog (rotation)" open_new "$FOLDER"
type_text rotated
read -r w0 _ < <(screen_size)
rotate_other
read -r w1 _ < <(screen_size)
check "the screen rotated" test "$w0" != "$w1"
ime_off
check "the dialog is still open after the rotation" ui see nameEdit
check "the typed name survived the rotation" test "$(edit_text nameEdit)" = rotated
rotate_back
ime_off
check "the typed name survived rotating back" test "$(edit_text nameEdit)" = rotated
ok_tap
check "the folder is created after the rotation" eventually 10 f_isdir rotated

# --- OK at the same instant twice ---
check_or_abort "Folder opens the name dialog (double tap)" open_new "$FOLDER"
type_text dbl2; ime_off
double_tap button1
sleep 3 # deliberate: a second create job would fail and show its error by now
check "a double tap on OK created the folder" f_isdir dbl2
check "a double tap on OK made exactly one folder" test "$(a shell "ls '$DIR' | grep -c '^dbl2'" | tr -d '\r')" = 1
check "a double tap on OK shows no error" eval '! job_error'
close_job_errors

# --- 255 bytes are fine, 256 are not ---
check_or_abort "File opens the name dialog (255 bytes)" open_new "$FILE"
type_text "$(printf 'l%.0s' $(seq 255))"; ok_tap
check "a name of 255 bytes is created" eventually 15 eval '[ "$(n255)" = 1 ]'
check_or_abort "File opens the name dialog (256 bytes)" open_new "$FILE"
before=$(snap)
type_text "$(printf 'm%.0s' $(seq 256))"; ok_tap
sleep 3 # deliberate: the job of a name that is too long fails and shows its error
if job_error; then
    fail "a name of 256 bytes is refused in the dialog (the job failed instead)"; close_job_errors
else
    check "a name of 256 bytes is refused in the dialog" dialog_up
fi
check "the 256-byte name was not created" test "$(snap)" = "$before"
dialog_up && cancel_tap

finish
