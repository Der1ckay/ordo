#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=600
# Move by cut and paste in the selection bar (selectionMoveButton, then action_paste): inside one volume and onto the
# SD card (SKIP without a writable card). Careless paths: close the paste bar halfway, paste twice (two quick taps),
# cut and then delete the source before pasting, paste into the folder the files came from.
# WRITES: creates /storage/emulated/0/ordo-e2e-move-cut (and <card>/ordo-e2e-move-cut) and removes both at the end.
. "$(dirname "$0")/lib.sh" "$@"
DIR=/storage/emulated/0/ordo-e2e-move-cut
SRC=$DIR/src
DST=$DIR/dst
A=ordoe2e-mv-a.txt; B=ordoe2e-mv-b.txt; C=ordoe2e-mv-c.bin; G=ordoe2e-mv-gone.txt; BIG=ordoe2e-mv-big.bin
SD=$(mv_sd)
trap 'mv_unrotate; a shell rm -rf "$DIR" >/dev/null 2>&1; [ -z "$SD" ] || a shell rm -rf "$SD/ordo-e2e-move-cut" >/dev/null 2>&1' EXIT

a shell "rm -rf $DIR; mkdir -p $SRC $DST"
a shell "printf 'alpha-%s' $$ > $SRC/$A; printf 'bravo-%s' $$ > $SRC/$B; dd if=/dev/urandom of=$SRC/$C bs=1k count=300 2>/dev/null"
SA=$(mv_sum $SRC/$A); SB=$(mv_sum $SRC/$B); SC=$(mv_sum $SRC/$C)
check_or_abort "the test files are in place" test -n "$SA" -a -n "$SB" -a -n "$SC"
# is_sum FILE SUM: the file is there and has exactly that content.
is_sum() { [ "$(mv_sum "$1")" = "$2" ]; }
# no_dialog_or_close WHAT: a job dialog that nobody expected is closed with Back (never answered) and fails the check.
no_dialog_or_close() {
    if mv_no_dialog; then pass "$1: no dialog"; else fail "$1: an unexpected dialog: $(mv_dialog_title)"; back; fi
}

launch

# 1. Cut, then close the paste bar: nothing moves and the bar is gone.
mv_open "$SRC"
check_or_abort "the source folder opens" ui see $A
check_or_abort "three files are selected" mv_select $A $B $C
mv_pick move
check "after Move the paste bar offers Move here for 3" mv_paste_bar move 3
check "nothing has moved yet" is_sum $SRC/$A "$SA"
ui tap "Schließen|Close" >/dev/null; sleep 1
check "closing the bar removes the paste offer" test "$(ui has action_paste && echo y)" != y
mv_open "$DST"
check "the closed paste offer does not follow into another folder" test "$(ui has action_paste && echo y)" != y
check "closing the bar moved nothing" test "$(a shell "ls $SRC | wc -l" | tr -d '\r')" = 3 -a "$(a shell "ls $DST | wc -l" | tr -d '\r')" = 0

# 2. Cut again, paste in the other folder, tap Paste twice at once.
mv_open "$SRC"
check_or_abort "three files are selected again" mv_select $A $B $C
mv_pick move
mv_open "$DST"
check_or_abort "the paste bar follows into the destination folder" mv_paste_bar move 3
ui tap action_paste >/dev/null
E2E_FAST=0 ui tap action_paste >/dev/null 2>&1 # a second tap: the bar is gone or ignores it, it must not start a second job
sleep 3; guard
check "the three files arrive at the destination" eventually 20 eval '[ "$(a shell "ls $DST | wc -l" | tr -d "\r")" = 3 ]'
check "$A has its content at the destination" is_sum $DST/$A "$SA"
check "$B has its content at the destination" is_sum $DST/$B "$SB"
check "$C has its content at the destination" is_sum $DST/$C "$SC"
check "the source folder is empty (moved, not copied)" test "$(a shell "ls $SRC | wc -l" | tr -d '\r')" = 0
check "no part file or copy of another name was left" test "$(a shell "ls -a $DST | grep -c 'part\|(1)\|copy'" | tr -d '\r')" = 0
check "pasting twice opened no dialog" mv_no_dialog
check "the paste bar is gone after the paste" eventually 5 eval '! ui has action_paste'
check "the destination list shows the moved file" ui see $A

# 3. Cut, delete the source with adb before pasting: nothing may appear, nothing may crash.
a shell "printf 'gone-%s' $$ > $SRC/$G"
mv_open "$SRC"
check_or_abort "the soon-deleted file is listed" ui see $G
check_or_abort "it is selected" mv_select $G
mv_pick move
a shell rm -f "$SRC/$G"
mv_open "$DST"
check "the paste offer is still there" mv_paste_bar move 1
ui tap action_paste >/dev/null; sleep 4; guard
if ! mv_no_dialog; then
    echo "INFO a dialog opened for a source deleted before the paste: '$(mv_dialog_title)' (closed with Cancel)"
    ui tap "Abbrechen|Cancel" >/dev/null 2>&1 || back
    sleep 1
fi
check "nothing was created for the deleted source" test "$(a shell "ls $DST $SRC | grep -c $G" | tr -d '\r')" = 0
check "the destination still holds exactly its three files" test "$(a shell "ls $DST | wc -l" | tr -d '\r')" = 3
check "the screen is the list again, no dialog left" mv_no_dialog

# 4. Cut and paste into the folder the file came from: a no-op, nothing replaced or duplicated.
mv_open "$DST"
check_or_abort "$B is selected" mv_select $B
mv_pick move
check "the paste offer is there in the same folder" mv_paste_bar move 1
ui tap action_paste >/dev/null; sleep 3; guard
check "the file is unchanged after paste into its own folder" is_sum $DST/$B "$SB"
check "no copy was made next to it" test "$(a shell "ls $DST | wc -l" | tr -d '\r')" = 3
check "no dialog for the same folder" mv_no_dialog

# 5. SD card: the move is a copy plus delete (another volume).
if [ -n "$SD" ]; then
    SDD=$SD/ordo-e2e-move-cut
    a shell "rm -rf $SDD; mkdir -p $SDD; dd if=/dev/urandom of=$SRC/$BIG bs=1M count=8 2>/dev/null"
    SBIG=$(mv_sum $SRC/$BIG)
    mv_open "$SRC"
    check_or_abort "the card test file is listed" ui see $BIG
    check_or_abort "it is selected" mv_select $BIG
    mv_pick move
    mv_open "$SDD"
    check_or_abort "the paste bar is offered on the card" mv_paste_bar move 1
    ui tap action_paste >/dev/null
    check "the file arrives on the card with its content" eventually 60 is_sum $SDD/$BIG "$SBIG"
    check "the file is gone from the internal storage" eventually 30 eval '! mv_exists $SRC/$BIG'
    check "no part file is left on the card" test "$(a shell "ls -a $SDD | grep -c part" | tr -d '\r')" = 0
    check "the card move opened no dialog" mv_no_dialog
else
    echo "SKIP SD card move (no writable SD card). By hand: cut a file, open the card, paste: it is on the card, gone from the phone."
fi

finish
