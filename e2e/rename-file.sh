#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=1500
# --write: renaming one file and one folder (selection bar > More > Rename, RenameFileDialogFragment), the normal way and
# the careless ways, each checked on disk: only the base name is selected, a folder is renamed whole with its content;
# empty name, only spaces, "/", "..", ".", a name that exists (visible, hidden, differing only in case) are refused in the
# dialog and nothing changes; the same name closes the dialog; spaces around a name are cut; cancel and Back change
# nothing; a name of 255 bytes works, 256 is refused in the dialog; emoji and umlauts survive a rename; the typed name
# survives a rotation; OK hit twice at the same instant renames once and shows no error. WRITES: creates
# /storage/emulated/0/ordo-e2e-rename and removes it at the end; rotation is put back. Nothing else is touched.
. "$(dirname "$0")/lib.sh" "$@"
export E2E_FAST=0 # a dialog moves with the keyboard: no remembered tap spots
DIR=/storage/emulated/0/ordo-e2e-rename
UNI='Grüße-ñ-😀.txt'
LONG255=$(printf 'l%.0s' $(seq 251)).txt
BASE252=$(printf 'm%.0s' $(seq 252))
EMPTY_ERR="Dateiname darf nicht leer sein|File name cannot be empty"
INVALID_ERR="Ungültiger Dateiname|Invalid file name"
EXISTS_ERR="Eine Datei mit diesem Namen existiert bereits|A file with this name already exists"
trap 'rot_restore; a shell "rm -rf $DIR"' EXIT

f_is() { [ "$(a shell "cat '$DIR/$1'" | tr -d '\r')" = "$2" ]; }
f_exists() { a shell "test -e '$DIR/$1'"; }
f_gone() { ! a shell "test -e '$DIR/$1'"; }
f_isdir() { a shell "test -d '$DIR/$1'"; }
# n255: how many names in the folder are exactly 255 characters (ASCII only here, so bytes).
n255() { a shell "cd '$DIR' && for f in *; do [ \${#f} = 255 ] && echo x; done | wc -l" | tr -d '\r'; }
snap() { a shell "cd '$DIR' && ls -A" | tr -d '\r'; }
# reveal NAME: the row on screen (the list is longer than a phone's screen and re-sorts after a rename).
reveal() {
    local i
    ui has "$1" nameText && return 0
    scroll_to "$1" 10 && return 0
    for i in 1 2 3 4 5 6; do scroll_in down || break; done
    scroll_to "$1" 10
}
# open_rename NAME: long press, More, Rename; the name dialog is up and the keyboard is away.
open_rename() {
    reveal "$1" || return 1
    ui longtap "$1" nameText >/dev/null; sleep 1
    ui tap selectionMoreButton >/dev/null
    more_entry "Umbenennen|Rename" || return 1
    ui tap "Umbenennen|Rename" >/dev/null
    ui wait nameEdit 6 >/dev/null || return 1
    sleep 1 # deliberate: the keyboard comes up with the dialog
    ime_off
}
ok_tap() { ime_off; ui tap button1 >/dev/null; }
cancel_tap() { ime_off; ui tap button2 >/dev/null; }
dialog_up() { ui has nameEdit; }
# refused: the error line shows, the dialog stays and the folder is as it was.
refused() { ui see "$1" && dialog_up && [ "$(snap)" = "$before" ]; }

mk() { a shell "printf '%s' '$2' > '$DIR/$1'"; }
a shell "rm -rf '$DIR'; mkdir -p '$DIR/fold.v1'"
mk alpha.txt alpha-content; mk fold.v1/inner.txt inner-content; mk keep.txt keep-content; mk other.txt other-content
mk .hid hidden-content; mk casetgt.txt casetgt-content; mk rot.txt rot-content; mk dbl.txt dbl-content
mk lng.txt lng-content; mk lng2.txt lng2-content; mk trim.txt trim-content; mk "$UNI" uni-content
check_or_abort "the test files are on disk" f_is alpha.txt alpha-content
# Is /sdcard case-insensitive (FUSE is)? Then a name differing only in case is the same file.
a shell "echo probe > '$DIR/ci-probe'"
ci=0; f_exists CI-PROBE && ci=1
a shell "rm -f '$DIR/ci-probe'"
rot_save

launch
open_dir "$DIR"
check_or_abort "the test folder opens" ui wait nameText 8
guard

# --- the normal way ---
check_or_abort "Rename opens the name dialog for a file" open_rename alpha.txt
check "the dialog holds the whole current name" test "$(edit_text nameEdit)" = alpha.txt
type_text beta; ok_tap
check "only the base name was selected: alpha.txt is now beta.txt, content kept" \
    eventually 10 eval 'f_is beta.txt alpha-content'
check "alpha.txt is gone" f_gone alpha.txt
check "the list shows the new name" ui see beta.txt nameText

check_or_abort "Rename opens the name dialog for a folder" open_rename fold.v1
check "a folder's dialog holds its whole name" test "$(edit_text nameEdit)" = fold.v1
type_text foldnew; ok_tap
check "the whole folder name was selected: fold.v1 is now foldnew" eventually 10 f_isdir foldnew
check "the folder kept its content" f_is foldnew/inner.txt inner-content
check "fold.v1 is gone" f_gone fold.v1

# --- the same name ---
check_or_abort "Rename opens for keep.txt" open_rename keep.txt
before=$(snap)
ok_tap
check "OK on an unchanged name closes the dialog" ui waitgone nameEdit 5
check "nothing changed" test "$(snap)" = "$before"
check "keep.txt kept its content" f_is keep.txt keep-content

# --- names that are refused: one dialog, one refusal after the other ---
check_or_abort "Rename opens for keep.txt again" open_rename keep.txt
before=$(snap)
clear_field; ok_tap
check "an empty name is refused" refused "$EMPTY_ERR"
clear_field; type_text '%s%s%s'; ok_tap
check "a name of only spaces is refused" refused "$EMPTY_ERR"
clear_field; type_text 'a/b'; ok_tap
check "a name with a slash is refused" refused "$INVALID_ERR"
check "the slash made no folder" f_gone a
clear_field; type_text '..'; ok_tap
check "\"..\" is refused" refused "$INVALID_ERR"
clear_field; type_text '.'; ok_tap
check "\".\" is refused" refused "$INVALID_ERR"
clear_field; type_name 'other.txt'; ok_tap
check "a name of another file is refused" refused "$EXISTS_ERR"
check "the other file kept its content" f_is other.txt other-content
clear_field; type_name '.hid'; ok_tap
check "the name of a hidden file is refused" refused "$EXISTS_ERR"
check "the hidden file kept its content" f_is .hid hidden-content
check "keep.txt kept its content through all of it" f_is keep.txt keep-content
cancel_tap
check "Cancel closes the dialog" ui waitgone nameEdit 5
check "no refusal changed the folder" test "$(snap)" = "$before"

# --- a name that differs only in case (the same file on a case-insensitive card) ---
if [ $ci = 1 ]; then
    check_or_abort "Rename opens for keep.txt (case)" open_rename keep.txt
    clear_field; type_name 'CASETGT.TXT'; ok_tap
    sleep 3 # deliberate: a wrong rename needs its job to run
    close_job_errors
    check "a name differing only in case is not allowed to replace another file" f_is casetgt.txt casetgt-content
    check "keep.txt is still there with its content" f_is keep.txt keep-content
    dialog_up && cancel_tap
else
    echo "SKIP case-only collision (this card is case-sensitive)"
fi

# --- cancel and Back ---
check_or_abort "Rename opens for keep.txt (cancel)" open_rename keep.txt
before=$(snap)
type_text zzz; cancel_tap
check "Cancel closes the dialog" ui waitgone nameEdit 5
check "Cancel renamed nothing" test "$(snap)" = "$before"
check_or_abort "Rename opens for keep.txt (Back)" open_rename keep.txt
type_text zzz
for _ in 1 2 3; do dialog_up || break; back; done
check "Back closes the dialog" ui waitgone nameEdit 5
check "Back renamed nothing" test "$(snap)" = "$before"

# --- spaces around the name are cut ---
check_or_abort "Rename opens for trim.txt" open_rename trim.txt
type_text '%s%sspaced'; a shell input keyevent KEYCODE_MOVE_END; type_text '%s%s'; ok_tap
check "spaces around a name are cut" eventually 10 eval 'f_is spaced.txt trim-content'

# --- emoji and umlauts (adb cannot type them: the name comes from the dialog's own text, a letter is added) ---
check_or_abort "Rename opens for a name with umlauts and an emoji" open_rename "$UNI"
check "the dialog holds that name unharmed" test "$(edit_text nameEdit)" = "$UNI"
a shell input keyevent KEYCODE_MOVE_HOME; type_text x; ok_tap
check "the renamed file keeps umlauts and emoji, content kept" eventually 10 eval 'f_is "x$UNI" uni-content'
check "the old name is gone" f_gone "$UNI"

# --- the typed name survives a rotation ---
check_or_abort "Rename opens for rot.txt" open_rename rot.txt
type_text rotated
read -r w0 _ < <(screen_size)
rotate_other
read -r w1 _ < <(screen_size)
check "the screen rotated" test "$w0" != "$w1"
ime_off
check "the dialog is still open after the rotation" ui see nameEdit
check "the typed name survived the rotation" test "$(edit_text nameEdit)" = rotated.txt
rotate_back
ime_off
check "the dialog is still open after rotating back" ui see nameEdit
check "the typed name survived rotating back" test "$(edit_text nameEdit)" = rotated.txt
ok_tap
check "the file is renamed after the rotation" eventually 10 eval 'f_is rotated.txt rot-content'
check "rot.txt is gone" f_gone rot.txt

# --- OK at the same instant twice ---
check_or_abort "Rename opens for dbl.txt" open_rename dbl.txt
type_text dbl2; ime_off
double_tap button1
sleep 3 # deliberate: a second rename job would fail and show its error by now
check "a double tap on OK renamed the file" f_is dbl2.txt dbl-content
check "dbl.txt is gone" f_gone dbl.txt
check "a double tap on OK shows no error" eval '! job_error'
close_job_errors
check "the folder is still showing" ui see dbl2.txt nameText

# --- 255 bytes are fine, 256 are not ---
check_or_abort "Rename opens for lng.txt" open_rename lng.txt
type_text "$(printf 'l%.0s' $(seq 251))"; ok_tap
check "a name of 255 bytes is renamed, content kept" eventually 15 eval 'f_is "$LONG255" lng-content'
check "the name on disk is 255 bytes long" test "$(n255)" = 1
check "the list shows the 255-byte name" ui see "$LONG255" nameText
check_or_abort "Rename opens for lng2.txt" open_rename lng2.txt
type_text "$BASE252"; ok_tap
sleep 3 # deliberate: the job of a name that is too long fails and shows its error
if job_error; then
    fail "a name of 256 bytes is refused in the dialog (the job failed instead)"; close_job_errors
else
    check "a name of 256 bytes is refused in the dialog" dialog_up
fi
check "lng2.txt kept its name and content" f_is lng2.txt lng2-content
dialog_up && cancel_tap

finish
