#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=900
# Move onto an existing name: the name clash dialog with Replace, Skip, Cancel and keep both (a new name typed into the
# dialog's name field), and a folder that meets a folder (Merge). Every answer is judged by checksums on disk.
# Careless path: rotate while the dialog is open, then answer it.
# WRITES: creates /storage/emulated/0/ordo-e2e-move-conflict and removes it at the end; the display rotation is put back.
. "$(dirname "$0")/lib.sh" "$@"
DIR=/storage/emulated/0/ordo-e2e-move-conflict
SRC=$DIR/src
DST=$DIR/dst
R=ordoe2e-cf-replace.txt; S=ordoe2e-cf-skip.txt; K=ordoe2e-cf-keep.txt; X=ordoe2e-cf-cancel.txt; T=ordoe2e-cf-turn.txt
FD=ordoe2e-cf-dir
trap 'mv_unrotate; a shell rm -rf "$DIR" >/dev/null 2>&1' EXIT

a shell "rm -rf $DIR; mkdir -p $SRC $DST $SRC/$FD $DST/$FD"
for f in $R $S $K $X $T; do
    a shell "printf 'NEW-%s-$f' $$ > $SRC/$f; printf 'OLD-%s-$f' $$ > $DST/$f"
done
a shell "printf 'new-x-%s' $$ > $SRC/$FD/x.txt; printf 'new-y-%s' $$ > $SRC/$FD/y.txt; printf 'old-x-%s' $$ > $DST/$FD/x.txt; printf 'old-z-%s' $$ > $DST/$FD/z.txt"
declare -A NEW OLD
for f in $R $S $K $X $T; do NEW[$f]=$(mv_sum $SRC/$f); OLD[$f]=$(mv_sum $DST/$f); done
check_or_abort "new and old content differ for every pair" test "$(for f in $R $S $K $X $T; do [ -n "${NEW[$f]}" ] && [ "${NEW[$f]}" != "${OLD[$f]}" ] && echo y; done | wc -l)" = 5
NX=$(mv_sum $SRC/$FD/x.txt); NY=$(mv_sum $SRC/$FD/y.txt); OX=$(mv_sum $DST/$FD/x.txt); OZ=$(mv_sum $DST/$FD/z.txt)
is_sum() { [ "$(mv_sum "$1")" = "$2" ]; }
# paste_conflict NAME: cuts NAME in the source folder, pastes in the destination folder and waits for exactly its
# name clash dialog. A dialog about anything else is closed with Back (not answered) and ends the run.
paste_conflict() {
    mv_open "$SRC"
    check_or_abort "$1 is listed in the source" ui see "$1"
    check_or_abort "$1 is selected" mv_select "$1"
    mv_pick move
    mv_open "$DST"
    check_or_abort "the paste offer is there for $1" mv_paste_bar move 1
    ui tap action_paste >/dev/null; sleep 2; guard
    if mv_conflict "$1"; then pass "the name clash dialog asks about $1"; else
        fail "the dialog is not the name clash for $1 (title '$(mv_dialog_title)')"; back; echo "ABORT: unexpected dialog"; finish
    fi
}

launch

# 1. Replace: the target gets the source's content, the source is gone.
paste_conflict $R
check "the dialog offers Replace, Skip and Cancel" test "$(ui texts | grep -cE '^(Ersetzen|Replace)\|button1\||^(Überspringen|Skip)\|button2\||^(Abbrechen|Cancel)\|button3\|')" = 3
ui tap "Ersetzen|Replace" button1 >/dev/null; sleep 2; guard
check "Replace: the target has the new content" eventually 20 is_sum $DST/$R "${NEW[$R]}"
check "Replace: the source is gone" eventually 10 eval '! mv_exists $SRC/$R'
check "Replace: no dialog left" mv_no_dialog

# 2. Skip: both stay as they were.
paste_conflict $S
ui tap "Überspringen|Skip" button2 >/dev/null; sleep 2; guard
check "Skip: the target keeps the old content" is_sum $DST/$S "${OLD[$S]}"
check "Skip: the source stays with its content" is_sum $SRC/$S "${NEW[$S]}"
check "Skip: no dialog left" mv_no_dialog

# 3. Cancel: the same, the job ends.
paste_conflict $X
ui tap "Abbrechen|Cancel" button3 >/dev/null; sleep 2; guard
check "Cancel: the target keeps the old content" is_sum $DST/$X "${OLD[$X]}"
check "Cancel: the source stays with its content" is_sum $SRC/$X "${NEW[$X]}"
check "Cancel: no dialog left" mv_no_dialog

# 4. Keep both: a new name for the moved file; the old target stays.
paste_conflict $K
mv_keep_both
check "the confirming button now says Rename" ui see "Umbenennen|Rename" button1
ui tap "Umbenennen|Rename" button1 >/dev/null; sleep 2; guard
check "Keep both: the moved file has the new name and its content" eventually 20 is_sum "$DST/keep-$K" "${NEW[$K]}"
check "Keep both: the old target is untouched" is_sum $DST/$K "${OLD[$K]}"
check "Keep both: the source is gone" eventually 10 eval '! mv_exists $SRC/$K'
check "Keep both: nothing else appeared" test "$(a shell "ls $DST | grep -c $K" | tr -d '\r')" = 2

# 5. Rotate while the dialog is open: it stays, nothing has changed on disk, and its answer still works.
paste_conflict $T
mv_rotate
check "the dialog survives rotation, still for $T" eventually 8 mv_conflict $T
check "while it is open the disk is unchanged" test "$(is_sum $DST/$T "${OLD[$T]}" && is_sum $SRC/$T "${NEW[$T]}" && echo y)" = y
E2E_FAST=0 ui tap "Ersetzen|Replace" button1 >/dev/null; sleep 2; guard
mv_unrotate
check "after rotation Replace works: the target has the new content" eventually 20 is_sum $DST/$T "${NEW[$T]}"
check "after rotation Replace works: the source is gone" eventually 10 eval '! mv_exists $SRC/$T'

# 6. Folder onto folder: Merge. Files without a clash move, the clashing x.txt is answered with Skip.
mv_open "$SRC"
check_or_abort "the folder is listed" ui see $FD
check_or_abort "the folder is selected" mv_select $FD
mv_pick move
mv_open "$DST"
check_or_abort "the paste offer is there for the folder" mv_paste_bar move 1
ui tap action_paste >/dev/null; sleep 2; guard
MERGED=0; SKIPPED=0
for _ in 1 2 3 4; do
    mv_no_dialog && break
    if mv_conflict $FD; then ui tap "Zusammenführen|Merge" button1 >/dev/null; MERGED=1
    elif mv_conflict x.txt; then ui tap "Überspringen|Skip" button2 >/dev/null; SKIPPED=1
    else fail "folder merge: an unexpected dialog '$(mv_dialog_title)'"; back; break; fi
    sleep 2; guard
done
check "the Merge dialog was shown for the folder" test $MERGED = 1
check "the name clash of x.txt was asked and skipped" test $SKIPPED = 1
check "Merge: y.txt arrived" eventually 20 is_sum $DST/$FD/y.txt "$NY"
check "Merge: x.txt (skipped) keeps its old content" is_sum $DST/$FD/x.txt "$OX"
check "Merge: z.txt (only at the target) is untouched" is_sum $DST/$FD/z.txt "$OZ"
check "Merge: the skipped x.txt stays at the source with its content" is_sum $SRC/$FD/x.txt "$NX"
check "Merge: y.txt is gone from the source" test "$(mv_exists $SRC/$FD/y.txt && echo y)" != y
check "Merge: no dialog left" mv_no_dialog

finish
