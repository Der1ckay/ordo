#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=600
# "Copy to…" and "Move to…" with the destination picker, from the selection bar's More menu and from a row's menu.
# Careless paths: back out of the picker (nothing happens), rotate while the picker is open (it must still know what
# to transfer), double tap on "Select" (one job, not two). Also: the row menu button must have a spoken name.
# WRITES: creates /storage/emulated/0/ordo-e2e-move-picker and removes it at the end; the display rotation is put back.
. "$(dirname "$0")/lib.sh" "$@"
DIR=/storage/emulated/0/ordo-e2e-move-picker
W=$DIR/work
TA=ordoe2e-to-a; TB=ordoe2e-to-b
A=ordoe2e-pk-a.txt; B=ordoe2e-pk-b.txt; C=ordoe2e-pk-c.txt; D=ordoe2e-pk-d.bin
trap 'mv_unrotate; a shell rm -rf "$DIR" >/dev/null 2>&1' EXIT

a shell "rm -rf $DIR; mkdir -p $W/$TA $W/$TB"
a shell "printf 'a-%s' $$ > $W/$A; printf 'b-%s' $$ > $W/$B; printf 'c-%s' $$ > $W/$C; dd if=/dev/urandom of=$W/$D bs=1k count=200 2>/dev/null"
SA=$(mv_sum $W/$A); SB=$(mv_sum $W/$B); SC=$(mv_sum $W/$C); SD=$(mv_sum $W/$D)
check_or_abort "the test files are in place" test -n "$SA" -a -n "$SB" -a -n "$SC" -a -n "$SD"
is_sum() { [ "$(mv_sum "$1")" = "$2" ]; }
count() { a shell "ls $1 | wc -l" | tr -d '\r'; }
# pick_folder NAME: in the picker, enters the folder NAME (one tap on its row) and takes it with the bar's Select button.
pick_folder() { ui tap "$1" >/dev/null; sleep 1; ui tap action_open >/dev/null; sleep 2; guard; }

launch
mv_open "$W"
check_or_abort "the work folder opens" ui see $A

# 1. Selection bar, More > Copy to…: two files into the first folder.
check_or_abort "two files are selected" mv_select $A $B
mv_more "Kopieren nach…|Copy to…"
check_or_abort "Copy to… opens the destination picker" ui wait action_open 8
check "the picker starts in the folder the files are in" ui see $TA
pick_folder $TA
check "Copy to: $A is in the folder with its content" eventually 20 is_sum $W/$TA/$A "$SA"
check "Copy to: $B is in the folder with its content" eventually 20 is_sum $W/$TA/$B "$SB"
check "Copy to: the originals stay" test "$(is_sum $W/$A "$SA" && is_sum $W/$B "$SB" && echo y)" = y
check "Copy to: nothing else was created" test "$(count $W/$TA)" = 2 -a "$(count $W/$TB)" = 0
check "Copy to: no dialog is left" mv_no_dialog

# 2. Back out of the picker: nothing may happen.
mv_open "$W"
check_or_abort "$A is selected" mv_select $A
mv_more "Verschieben nach…|Move to…"
check_or_abort "Move to… opens the destination picker" ui wait action_open 8
ui tap $TB >/dev/null; sleep 1 # one folder deep: back out from there
# Back in the picker goes up one folder at a time: the close button first, else Back until the list is in front.
if ui has "Schließen|Close"; then ui tap "Schließen|Close" >/dev/null; sleep 1; fi
for _ in 1 2 3 4 5 6 7 8; do mv_in_picker || break; back; sleep 1; guard; done
check "backing out of the picker returns to the list" eventually 5 eval '! ui has action_open'
check "backing out moved nothing" test "$(is_sum $W/$A "$SA" && echo y)" = y -a "$(count $W/$TB)" = 0
mv_open "$W"
check "no paste offer or job is left behind by the back-out" test "$(ui has action_paste && echo y)" != y

# 3. Row menu: the button has a name for TalkBack; Move to… and rotation with the picker open.
mv_open "$W"
check_or_abort "the row is listed" ui see $C
check "the row menu button has a content description" test -n "$(ui texts | awk -F'|' '$2 == "menuButton" && $3 != "" { print "y"; exit }')"
check_or_abort "the row menu opens" mv_row_menu $C
ui tap "Verschieben nach…|Move to…" >/dev/null; sleep 1.5
check_or_abort "Move to… (row menu) opens the picker" ui wait action_open 8
mv_rotate
check "the picker is still open after rotation" eventually 8 ui has action_open
E2E_FAST=0 ui tap $TB >/dev/null; sleep 1
E2E_FAST=0 ui tap action_open >/dev/null; sleep 2; guard
mv_unrotate
check "Move to after rotation: the file arrives with its content" eventually 20 is_sum $W/$TB/$C "$SC"
check "Move to after rotation: the file is gone from the source" eventually 10 eval '! mv_exists $W/$C'
check "Move to after rotation: nothing else changed" test "$(count $W/$TB)" = 1

# 4. Row menu, Copy to…, with a double tap on Select.
mv_open "$W"
check_or_abort "the big file is listed" ui see $D
check_or_abort "the row menu opens" mv_row_menu $D
ui tap "Kopieren nach…|Copy to…" >/dev/null; sleep 1.5
check_or_abort "Copy to… (row menu) opens the picker" ui wait action_open 8
ui tap $TA >/dev/null; sleep 1
ui tap action_open >/dev/null
E2E_FAST=0 ui tap action_open >/dev/null 2>&1
sleep 3; guard
check "Copy to (row menu): the copy has the content" eventually 20 is_sum $W/$TA/$D "$SD"
check "Copy to (row menu): the original stays" is_sum $W/$D "$SD"
check "a double tap on Select made one copy only" test "$(count $W/$TA)" = 3 -a "$(a shell "ls -a $W/$TA | grep -c 'part\|(1)'" | tr -d '\r')" = 0
check "no dialog after the double tap" mv_no_dialog

finish
