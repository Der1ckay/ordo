#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=1500
# --write: deleting for good from the file list. In /storage/emulated/0/ordo-e2e-delperm (three files, three empty
# folders, and a folder with 30 files and a sub folder) and a sentinel beside it. With the trash on and "Offer
# “Delete permanently”" on, the question has the third button; with the trash switched off it asks "Delete “x”?"
# with OK, no trash button and no "can't be moved to trash" line. Each question is cancelled (button), left with Back
# and rotated while open; only then it is answered: with the third button, with OK by a double tap, and for
# everything left at once (the folder with its 30 files too). Every step is checked on the disk, and that no trash
# entry came out of the deletes. WRITES: the two folders; the trash switch and the offer switch are put back.
. "$(dirname "$0")/lib.sh" "$@"
. "$(dirname "$0")/trash-common.bash"
REL=ordo-e2e-delperm
DIR=/storage/emulated/0/$REL
KEEP=/storage/emulated/0/$REL-keep
LIST=me.zhanghai.android.files.filelist.FileListActivity
TRASH_BUTTON="In den Papierkorb|Move to trash"
PERMANENT="Endgültig löschen|Delete permanently"
ORIG_TRASH=on; ORIG_OFFER=on
trap 'set_trash_switch "$T_ENABLED" on >/dev/null 2>&1; set_trash_switch "$T_OFFER" "$ORIG_OFFER" >/dev/null 2>&1
      set_trash_switch "$T_ENABLED" "$ORIG_TRASH" >/dev/null 2>&1; trash_drop $REL; restore_rotation; a shell "rm -rf $DIR $KEEP"' EXIT
a shell "rm -rf $DIR $KEEP; mkdir -p $DIR/f1 $DIR/f2 $DIR/f3 $DIR/many/sub $KEEP
    echo ordo-e2e-keep > $KEEP/keep.txt
    for n in one two three; do echo ordo-e2e-\$n > $DIR/\$n.txt; done
    for i in \$(seq -w 1 30); do echo m\$i > $DIR/many/m\$i.txt; done; echo deep > $DIR/many/sub/deep.txt"
keep=$(a shell "md5sum $KEEP/keep.txt" | awk '{print $1}')
exists() { a shell "[ -e $DIR/$1 ]"; }
absent() { a shell "[ ! -e $DIR/$1 ]"; }
no_trash_entry() { test "$(trash_count $REL)" = 0; }
keep_intact() { test "$(a shell "md5sum $KEEP/keep.txt" | awk '{print $1}')" = "$keep"; }
open_folder() {
    a shell am start -W -a android.intent.action.VIEW -d "file://$DIR" -t inode/directory -n "$PKG/$LIST" >/dev/null
    ui wait "$1" 8 >/dev/null
}
# ask NAME: long-press selects it, the bin icon asks.
ask() {
    ui has selectionDeleteButton && back # a selection left from the step before would turn the long-press into something else
    ui longtap "$1" >/dev/null; sleep 1
    ui tap selectionDeleteButton >/dev/null
    ui wait message 6 >/dev/null
}
msg_is() { dialog_message | grep -qE "^($1)\$"; }

launch
check_or_abort "the trash settings open" open_trash_settings
ui checked "$T_ENABLED" || ORIG_TRASH=off
ui checked "$T_OFFER" || ORIG_OFFER=off
check_or_abort "the trash switch is on" set_trash_switch "$T_ENABLED" on
check_or_abort "the offer switch is on" set_trash_switch "$T_OFFER" on
guard

# --- trash on, offer on: the third button -------------------------------------------------------------------------
check_or_abort "the test folder opens" open_folder one.txt
check_or_abort "the delete question comes" ask one.txt
check "the question offers the trash button" ui has "$TRASH_BUTTON" button1
check "the question offers Delete permanently as the third button" ui has "$PERMANENT" button3
ui tap button2 >/dev/null
check "cancel closes the question" ui waitgone message 4
check "cancel keeps the file" exists one.txt

check_or_abort "the question comes again" ask one.txt
rotate_away; guard
check "the question is still open after the rotation" ui has "$PERMANENT" button3
ui has button2 && ui tap button2 >/dev/null
rotate_back; guard
check "rotating with the question open deletes nothing" exists one.txt
check "no trash entry came out of the cancelled question" no_trash_entry

check_or_abort "the question comes a third time" eval 'open_folder one.txt && ask one.txt'
back
check "Back closes the question only" eval 'no_dialog && on filelist.FileListActivity'
check "Back keeps the file" exists one.txt

check_or_abort "the question comes a fourth time" eval 'open_folder one.txt && ask one.txt'
ui tap button3 >/dev/null
check "Delete permanently removes the file from the disk" eventually 20 absent one.txt
check "it did not go to the trash" no_trash_entry
check "the other files are untouched" eval 'exists two.txt && exists three.txt && exists many/m01.txt'

# --- trash off: OK, and no trash words -------------------------------------------------------------------------------
check_or_abort "the trash switch turns off" set_trash_switch "$T_ENABLED" off
check_or_abort "the folder opens with the trash off" open_folder two.txt
check_or_abort "the question comes with the trash off" ask two.txt
check "off: the question is the plain one" msg_is "“two.txt” löschen\\?|Delete “two.txt”\\?"
check "off: OK is the confirm button" ui has "OK" button1
check "off: no trash button" eval '! ui has "$TRASH_BUTTON"'
check "off: no Delete permanently button" eval '! ui has "$PERMANENT"'
check "off: no \"can't be moved to trash\" line" eval '! dialog_message | grep -qiE "Papierkorb|trash"'
ui tap button2 >/dev/null
check "off: cancel keeps the file" eval 'ui waitgone message 4 && exists two.txt'

check_or_abort "off: the question comes again" ask two.txt
rotate_away; guard
check "off: the question is still open after the rotation" ui has message
ui has button2 && ui tap button2 >/dev/null
rotate_back; guard
check "off: rotating with the question open deletes nothing" exists two.txt

check_or_abort "off: the question comes a third time" eval 'open_folder two.txt && ask two.txt'
back
check "off: Back closes the question only" eval 'no_dialog && on filelist.FileListActivity'
check "off: Back keeps the file" exists two.txt

check_or_abort "off: the question comes a fourth time" eval 'open_folder two.txt && ask two.txt'
double_tap button1
check "off: a double tap on OK deletes the file" eventually 20 absent two.txt
check "off: it did not go to the trash" no_trash_entry
sleep 2 # deliberate: a second delete job from the double tap would show its error by now
guard
check "off: the double tap left no question or error" no_dialog
check "off: the other files are untouched" eval 'exists three.txt && exists many/m30.txt'

# --- everything left, with the 30 files folder -------------------------------------------------------------------
check_or_abort "the folder opens for the last delete" open_folder three.txt
ui longtap three.txt >/dev/null; sleep 1
ui tap selectionMoreButton >/dev/null; ui tap "Alles auswählen|Select all" >/dev/null; sleep 1
ui tap selectionDeleteButton >/dev/null
check_or_abort "the question comes for everything" ui wait message 6
check "the question counts the 5 items" msg_is "Delete 5 items\\?|5 Einträge löschen\\?"
ui tap button2 >/dev/null
check "cancel keeps all of them" eval 'ui waitgone message 4 && exists three.txt && exists many/sub/deep.txt && exists f1'
ui tap selectionDeleteButton >/dev/null
check_or_abort "the question comes again for everything" ui wait message 6
ui tap button1 >/dev/null
check "the folder with its 30 files and everything else is gone" eventually 30 eval '[ -z "$(a shell "ls -A $DIR")" ]'
check "nothing of it went to the trash" no_trash_entry
check "the sentinel beside the folder is untouched" keep_intact
check "the folder itself is still there" a shell "[ -d $DIR ]"
finish
