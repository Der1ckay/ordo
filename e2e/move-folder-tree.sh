#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=600
# Move a folder with subfolders (cut and paste, then Move to… with the picker): every file arrives with its
# checksum, an empty subfolder too, nothing stays behind. A folder moved into itself or into its own child must be
# refused: the tree stays whole and no nested copy appears.
# WRITES: creates /storage/emulated/0/ordo-e2e-move-tree and removes it at the end.
. "$(dirname "$0")/lib.sh" "$@"
DIR=/storage/emulated/0/ordo-e2e-move-tree
W=$DIR/work
T=ordoe2e-tree; TG=ordoe2e-target; D2=ordoe2e-dest2
trap 'mv_unrotate; a shell rm -rf "$DIR" >/dev/null 2>&1' EXIT

a shell "rm -rf $DIR; mkdir -p $W/$T/sub1/deep $W/$T/empty $W/$T/sub2 $W/$TG/$D2"
a shell "printf 'top-%s' $$ > $W/$T/top.txt; printf 'one-%s' $$ > $W/$T/sub1/one.txt; dd if=/dev/urandom of=$W/$T/sub1/deep/deep.bin bs=1k count=400 2>/dev/null; printf 'two-%s' $$ > $W/$T/sub2/two.txt"
BEFORE=$(mv_tree $W/$T)
check_or_abort "the test tree is in place (4 files, 5 folders)" test "$(grep -c '^\./\|^\.$' <<<"$BEFORE")" = 5
check_or_abort "the manifest has 4 checksums" test "$(grep -c '^[0-9a-f]\{32\}' <<<"$BEFORE")" = 4
# refused WHAT: the open dialog is the refusal of a folder into itself; it is closed with Cancel, never answered with Skip/Replace.
refused() {
    local t; ui wait alertTitle 8 >/dev/null 2>&1; t=$(mv_dialog_title)
    case "$t" in
        "Cannot move a folder into itself"|"Es ist nicht möglich, einen Ordner in sich selbst zu verschieben") pass "$1: refused with '$t'" ;;
        *) fail "$1: the dialog is not the refusal (title '$t')" ;;
    esac
    ui tap "Abbrechen|Cancel" >/dev/null 2>&1 || back
    sleep 1; guard
}

launch

# 1. Cut and paste the whole folder into another folder.
mv_open "$W"
check_or_abort "the work folder opens" ui see $T
check_or_abort "the tree folder is selected" mv_select $T
mv_pick move
mv_open "$W/$TG"
check_or_abort "the paste bar offers Move here" mv_paste_bar move 1
ui tap action_paste >/dev/null; sleep 3; guard
check "the folder is at the destination" eventually 20 eval '[ "$(mv_tree $W/$TG/$T)" = "$BEFORE" ]'
check "the whole tree is identical (folders, empty folder, checksums)" test "$(mv_tree $W/$TG/$T)" = "$BEFORE"
check "nothing of it stays at the source" eventually 10 eval '! mv_exists $W/$T'
check "no dialog after the folder move" mv_no_dialog

# 2. Into itself: the paste bar is carried into the moved folder.
mv_open "$W/$TG"
check_or_abort "the moved folder is listed" ui see $T
check_or_abort "the folder is selected" mv_select $T
mv_pick move
mv_open "$W/$TG/$T"
check_or_abort "the paste bar is offered inside the folder" mv_paste_bar move 1
ui tap action_paste >/dev/null; sleep 2; guard
refused "move into itself"
check "into itself: the tree is unchanged" test "$(mv_tree $W/$TG/$T)" = "$BEFORE"
check "into itself: no nested copy was made" test "$(a shell "find $W/$TG -name $T | wc -l" | tr -d '\r')" = 1
check "into itself: the dialog is gone" mv_no_dialog

# 3. Into its own child (two levels down).
mv_open "$W/$TG"
check_or_abort "the folder is selected again" mv_select $T
mv_pick move
mv_open "$W/$TG/$T/sub1/deep"
check_or_abort "the paste bar is offered in the grandchild" mv_paste_bar move 1
ui tap action_paste >/dev/null; sleep 2; guard
refused "move into its own child"
check "into its child: the tree is unchanged" test "$(mv_tree $W/$TG/$T)" = "$BEFORE"
check "into its child: no nested copy was made" test "$(a shell "find $W/$TG -name $T | wc -l" | tr -d '\r')" = 1
check "into its child: the dialog is gone" mv_no_dialog

# 4. Move to… with the picker, into a sibling folder.
mv_open "$W/$TG"
check_or_abort "the folder is selected for Move to" mv_select $T
mv_more "Verschieben nach…|Move to…"
check_or_abort "the picker opens" ui wait action_open 8
ui tap $D2 >/dev/null; sleep 1
ui tap action_open >/dev/null; sleep 3; guard
check "Move to: the tree arrives identical" eventually 20 eval '[ "$(mv_tree $W/$TG/$D2/$T)" = "$BEFORE" ]'
check "Move to: nothing stays at the old place" eventually 10 eval '! mv_exists $W/$TG/$T'
check "Move to: no dialog" mv_no_dialog

finish
