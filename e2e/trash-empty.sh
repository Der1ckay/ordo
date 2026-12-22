#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=1500
# --write: "Empty trash" and "Delete permanently" inside the trash, the two things that lose data for good. Six
# own entries are written straight into the trash folder (five files and a folder with a file in a sub folder) and
# every entry of other days is held aside first and put back at the end (trash-common.bash), because "Empty trash"
# takes everything. Each step is checked on the disk: cancel keeps all six (also with Back, and with the screen
# rotated while the question is open), one entry is deleted with a double tap on the button (only that one goes,
# no error), the folder entry goes with its contents, two selected entries go together, and "Empty trash" removes
# the rest and nothing outside the trash (a sentinel file next to the originals). An empty trash offers no
# "Empty trash". WRITES: /storage/emulated/0/ordo-e2e-trash and the trash folder; both are cleaned in the EXIT trap.
. "$(dirname "$0")/lib.sh" "$@"
. "$(dirname "$0")/trash-common.bash"
REL=ordo-e2e-trash
DIR=/storage/emulated/0/$REL
trap 'trash_drop $REL; restore_rotation; restore_foreign_trash >/dev/null 2>&1 || echo "WARNING: entries of the trash are still in <volume>/$HOLD_NAME"; a shell "rm -rf $DIR"' EXIT
a shell "rm -rf $DIR; mkdir -p $DIR && echo ordo-e2e-keep > $DIR/keep.txt"
keep=$(a shell "md5sum $DIR/keep.txt" | awk '{print $1}')
check_or_abort "other entries of the trash are held aside" hold_foreign_trash
held=$(held_count)
check_or_abort "the trash holds nothing before the test" trash_is_empty

N1=e2e-trash-1.txt; N2=e2e-trash-2.txt; N3=e2e-trash-3.txt; N4=e2e-trash-4.txt; N5=e2e-trash-5.txt; ND=e2e-trash-folder
# Newest first is how the screen sorts; the ages only fix the order of the rows.
I1=$(mk_entry $REL $N1 60); I2=$(mk_entry $REL $N2 120); I3=$(mk_entry $REL $N3 180)
I4=$(mk_entry $REL $N4 240); I5=$(mk_entry $REL $N5 300); ID=$(mk_entry $REL $ND 360 dir)
check_or_abort "six own entries are in the trash" entries_alive $I1 $I2 $I3 $I4 $I5 $ID

open_empty_dialog() {
    ui tap "$OVERFLOW" >/dev/null; sleep 0.5
    ui tap "Papierkorb leeren|Empty trash" >/dev/null
    ui wait message 6 >/dev/null
}
empty_message() { dialog_message | grep -qE "^(Alle $1 Elemente im Papierkorb endgültig löschen|Permanently delete all $1 items in trash)\?"; }
delete_message() { dialog_message | grep -qE "^($1 Elemente? endgültig löschen|Permanently delete $1 items?)\?"; }
select_row() { ui tap "$1" nameText >/dev/null; }
bar_delete() { ui tap "Endgültig löschen|Delete permanently" deletePermanentlyButton >/dev/null; ui wait message 6 >/dev/null; }

launch
check_or_abort "the trash screen opens" open_trash
check_or_abort "the own entries are listed" eval 'ui wait "$N1" 8 >/dev/null && ui has "$ND" nameText'
guard

# --- Empty trash: cancel, rotate, Back -----------------------------------------------------------------------------
check_or_abort "Empty trash asks first" open_empty_dialog
check "the question counts all 6 entries" empty_message 6
ui tap button2 >/dev/null
check "cancel closes the question" ui waitgone message 4
check "cancel: all six entries are still there" entries_alive $I1 $I2 $I3 $I4 $I5 $ID
check "cancel: the trash screen is still in front" on trash.TrashActivity

check_or_abort "Empty trash asks again" open_empty_dialog
rotate_away; guard
# A dialog that did not survive the rotation is fine; one that did must still be answered with Cancel.
ui has button2 && ui tap button2 >/dev/null
rotate_back; guard
check "rotating with the question open deletes nothing" entries_alive $I1 $I2 $I3 $I4 $I5 $ID
check "after the rotation the screen is the trash again" wait_on trash.TrashActivity 6
check "after the rotation no question is left over" eventually 5 no_dialog

check_or_abort "Empty trash asks a third time" open_empty_dialog
back
check "Back closes the question only: the trash screen stays" eval 'no_dialog && on trash.TrashActivity'
check "Back: all six entries are still there" entries_alive $I1 $I2 $I3 $I4 $I5 $ID

# --- Delete permanently inside the trash: one entry ----------------------------------------------------------------
check_or_abort "an entry can be selected" eval 'select_row "$N1" && ui see "1 ausgewählt|1 selected"'
check_or_abort "the bar asks before deleting" bar_delete
check "the question names 1 entry" delete_message 1
ui tap button2 >/dev/null
check "cancel keeps the entry on disk" entries_alive $I1 $I2 $I3 $I4 $I5 $ID
check "cancel keeps the selection" ui see "1 ausgewählt|1 selected"
check_or_abort "the bar asks again" bar_delete
double_tap button1
check "a double tap on the button deletes the entry" eventually 20 entries_gone $I1
check "the five others are untouched after the double tap" entries_alive $I2 $I3 $I4 $I5 $ID
sleep 2 # deliberate: a second delete job, if the double tap started one, would show its error by now
check "the double tap leaves no error or question on screen" eval 'no_dialog && ui has "$N2" nameText'
guard

# --- the folder entry: the whole folder goes ------------------------------------------------------------------------
launch
check_or_abort "the trash screen opens again" open_trash
check_or_abort "the folder entry is listed" ui wait "$ND" 8
select_row "$ND"
check_or_abort "the folder entry asks before deleting" bar_delete
ui tap button1 >/dev/null
check "the folder entry and everything inside is gone" eventually 20 entries_gone $ID
check "no file of the folder entry is left" a shell "[ ! -e $TRASH/files/$ID/sub/inner.bin ]"
check "the four file entries are untouched" entries_alive $I2 $I3 $I4 $I5

# --- two entries at once -----------------------------------------------------------------------------------------
check_or_abort "the first of two entries is selected" eval 'ui wait "$N2" 8 >/dev/null && select_row "$N2"'
select_row "$N3"
check_or_abort "two entries are selected" ui see "2 ausgewählt|2 selected"
check_or_abort "the bar asks for two" bar_delete
check "the question names 2 entries" delete_message 2
ui tap button1 >/dev/null
check "both selected entries are gone" eventually 20 entries_gone $I2 $I3
check "the two not selected entries are untouched" entries_alive $I4 $I5

# --- Empty trash: confirm with a double tap ------------------------------------------------------------------------
check_or_abort "Empty trash asks for the rest" eval 'ui wait "$N4" 8 >/dev/null; open_empty_dialog'
check "the question counts the 2 that are left" empty_message 2
double_tap button1
check "Empty trash removes the rest" eventually 20 trash_is_empty
check "the empty trash screen says so" ui wait "Der Papierkorb ist leer|Trash is empty" 8
check "Empty trash did not touch the files outside the trash" test "$(a shell "md5sum $DIR/keep.txt" | awk '{print $1}')" = "$keep"
check "Empty trash did not touch the entries held aside" test "$(held_count)" = "$held"
check "the double tap leaves no question on screen" no_dialog

# --- Empty trash on an empty trash ---------------------------------------------------------------------------------
if ui has "$OVERFLOW"; then
    ui tap "$OVERFLOW" >/dev/null; sleep 0.5
    check "an empty trash does not offer Empty trash" eval '! ui has "Papierkorb leeren|Empty trash"'
    back
else
    pass "an empty trash has no menu to offer Empty trash in"
fi
check "the trash is still empty and the screen did not fail" eval 'trash_is_empty && on trash.TrashActivity'
finish
