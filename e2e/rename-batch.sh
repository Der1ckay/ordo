#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=1800
# --write: renaming several files at once (selection bar > More > Rename with more than one item selected,
# BatchRenameDialogFragment), every option and the careless ways, each checked on disk (name and content of every file
# and folder). The numbers follow the order on screen; the pattern with "{n}" in the middle, twice, and without it (the
# number is appended after a space); the extension is kept (a folder has none, .tar.gz stays whole); the default
# pattern; the preview and the title; 105 files get three digits; empty or blank pattern, "/" in it, a name that
# exists (unselected, as another selected file's name, differing only in case) and a name over 255 bytes are refused in
# the dialog and nothing changes; after a refusal the pattern can be corrected and goes through; Cancel and Back change
# nothing; the typed pattern survives a rotation; OK hit twice at the same instant renames once, no error.
# WRITES: creates /storage/emulated/0/ordo-e2e-batch and removes it at the end; rotation is put back.
. "$(dirname "$0")/lib.sh" "$@"
export E2E_FAST=0 # a dialog moves with the keyboard: no remembered tap spots
DIR=/storage/emulated/0/ordo-e2e-batch
S=$DIR/work
INVALID_ERR="Ungültiger Dateiname|Invalid file name"
EXISTS_ERR="Eine Datei mit diesem Namen existiert bereits|A file with this name already exists"
trap 'rot_restore; a shell "rm -rf $DIR"' EXIT

# Every file holds its own name; a folder holds "inner", which holds the folder's name. A rename that mixes two
# files up shows in the content, not only in the names.
SNAP='cd "$S" && for f in *; do if [ -d "$f" ]; then printf "%s/\t%s\n" "$f" "$(cat "$f/inner")"; else printf "%s\t%s\n" "$f" "$(cat "$f")"; fi; done'
tree_state() { a shell "S='$S'; $SNAP" | tr -d '\r' | LC_ALL=C sort; }
state_is() { [ "$(tree_state)" = "$1" ]; }
f_is() { [ "$(a shell "cat '$S/$1'" | tr -d '\r')" = "$2" ]; }
seed() {
    local n
    for n; do
        if [[ $n == */ ]]; then a shell "mkdir -p '$S/${n%/}' && printf '%s' '${n%/}' > '$S/${n%/}/inner'"
        else a shell "printf '%s' '$n' > '$S/$n'"; fi
    done
}
# begin NAME...: a fresh folder with those entries (NAME/ is a folder), opened cold; $order is the list as shown.
begin() {
    a shell "rm -rf '$S'; mkdir -p '$S'"; seed "$@"
    before=$(tree_state)
    open_dir "$S"; ui wait nameText 10 >/dev/null || return 1
    order=$(list_order)
}
# pick NAME...: the first by long press, the others by tap; $sel is those names in list order. Each row is scrolled to
# first: a landscape phone shows about three rows.
pick() {
    local n
    sel=$(printf '%s\n' "$order" | grep -xFf <(printf '%s\n' "$@"))
    find_row "$1" && ui longtap "$1" nameText >/dev/null; sleep 1
    # find_row's swipe may start on the bar and move nothing: free_row, which swipes above it, has the last word.
    for n in "${@:2}"; do find_row "$n"; free_row "$n" && ui tap "$n" nameText >/dev/null; done
}
# The list runs on behind the selection bar: on a landscape phone a row's middle can sit on the bar, and the tap hit
# Move there (A15, 16.12.2026). free_row NAME pushes the list up, swiping only above the bar, until it is clear of it.
above_bar() {
    local top y
    top=$(ui bounds selectionBar | awk '{ print $2; exit }')
    y=$(ui bounds "$1" nameText | awk '{ print int(($2 + $4) / 2); exit }')
    [ -n "$y" ] && [ "$y" -lt "${top:-99999}" ]
}
free_row() {
    local _ x1 y1 x2 y2 top
    for _ in 1 2 3 4; do
        above_bar "$1" && return 0
        read -r x1 y1 x2 y2 < <(ui scrollbounds recyclerView); [ -n "${y2:-}" ] || return 1
        top=$(ui bounds selectionBar | awk '{ print $2; exit }')
        [ -n "$top" ] && [ "$top" -lt "$y2" ] && y2=$top
        a shell input swipe $(((x1 + x2) / 2)) $((y1 + (y2 - y1) * 3 / 4)) $(((x1 + x2) / 2)) $((y1 + (y2 - y1) / 4)) 400
        sleep 0.5
    done
    above_bar "$1"
}
pick_all() {
    sel=$order
    ui longtap nameText >/dev/null; sleep 1
    ui tap selectionMoreButton >/dev/null
    more_entry "Alles auswählen|Select all" || return 1
    ui tap "Alles auswählen|Select all" >/dev/null; sleep 1
}
open_batch() {
    ui tap selectionMoreButton >/dev/null
    more_entry "Umbenennen|Rename" || return 1
    ui tap "Umbenennen|Rename" >/dev/null
    ui wait patternEdit 6 >/dev/null || return 1
    sleep 1 # deliberate: the keyboard comes up with the dialog
    ime_off
}
ok_tap() { ime_off; ui tap button1 >/dev/null; }
cancel_tap() { ime_off; ui tap button2 >/dev/null; }
dialog_up() { ui has patternEdit; }
# expect PATTERN: what the folder has to look like once $sel went through PATTERN: the new names of the selected
# entries plus every entry that was not selected, unchanged ("name<TAB>content").
expect() {
    local dirs=() n
    for n in $(a shell "cd '$S' && ls -p | grep / | tr -d /" | tr -d '\r'); do dirs+=("$n"); done
    {
        printf '%s\n' "$sel" | batch_expect "$1" "${dirs[@]}"
        printf '%s\n' "$before" | awk -F'\t' 'NR == FNR { s[$0] = 1; next } !(($1 ~ /\/$/ ? substr($1, 1, length($1) - 1) : $1) in s)' \
            <(printf '%s\n' "$sel") -
    } | LC_ALL=C sort
}
# stays: the dialog is still open and nothing on disk changed.
stays() { dialog_up && state_is "$before"; }
# the error line under the pattern, then stays.
refused() { ui see "$1" && stays; }
no_error_dialog() { ! job_error; }

check_or_abort "the test folder can be made" a shell "mkdir -p '$S'"
rot_save
launch

# --- 1. the pattern with {n}: numbers in list order, extensions kept, folder without one; umlauts and emoji in a name ---
check_or_abort "the first folder opens" begin a.txt b.png noext e.dir/ 'Ünï-😀.txt'
guard
check_or_abort "five entries are listed" test "$(wc -l <<<"$order")" = 5
pick a.txt b.png noext e.dir 'Ünï-😀.txt'
check_or_abort "Rename opens the batch dialog" open_batch
check "the title counts the items" ui see "5 Elemente umbenennen|Rename 5 items"
p=$(edit_text patternEdit)
check "the pattern starts as the default" eval '[ "$p" = "Datei_{n}" ] || [ "$p" = "File_{n}" ]'
type_text 'Foto_{n}'
exp=$(expect 'Foto_{n}')
first=$(head -1 <<<"$sel")
first_new=$(grep -m1 $'^Foto_01' <<<"$exp" | cut -f1); first_new=${first_new%/}
check "the preview shows the first entry's new name" eval 'ui texts | grep -qF "$first → $first_new"'
ok_tap
check "the dialog closes" ui waitgone patternEdit 5
check "every entry has its number in list order, extension kept, content kept, folder without extension" \
    eventually 30 state_is "$exp"

# --- 2. without {n} the number is appended after a space ---
check_or_abort "the second folder opens" begin a.txt b.png c.md
pick a.txt b.png c.md; check_or_abort "Rename opens (no placeholder)" open_batch
type_text Urlaub
exp=$(expect Urlaub)
check "the preview appends the number" eval 'ui texts | grep -qE "→ Urlaub 01"'
ok_tap
check "without {n} the number is appended after a space" eventually 30 state_is "$exp"
check "the name has the space: Urlaub 01.*" eval 'a shell "ls \"$S\"" | tr -d "\r" | grep -q "^Urlaub 01\."'

# --- 3. {n} twice ---
check_or_abort "the third folder opens" begin a.txt b.png
pick a.txt b.png; check_or_abort "Rename opens ({n} twice)" open_batch
type_text 'x_{n}_y_{n}'
exp=$(expect 'x_{n}_y_{n}')
ok_tap
check "every {n} is replaced" eventually 30 state_is "$exp"

# --- 4. the default pattern, as offered ---
check_or_abort "the fourth folder opens" begin a.txt b.png c.md
pick a.txt b.png c.md; check_or_abort "Rename opens (default)" open_batch
p=$(edit_text patternEdit)
exp=$(expect "$p")
ok_tap
check "OK on the default pattern numbers the files" eventually 30 state_is "$exp"

# --- 5. double extensions stay whole ---
check_or_abort "the double-extension folder opens" begin d.tar.gz e.tar.xz f.txt
pick d.tar.gz e.tar.xz f.txt; check_or_abort "Rename opens (double extension)" open_batch
type_text 'Bak_{n}'
exp=$(expect 'Bak_{n}')
ok_tap
check ".tar.gz and .tar.xz stay whole, as the single rename treats them" eventually 30 state_is "$exp"

# --- 6. refused: empty, blank, "/", Back, Cancel ---
check_or_abort "the refusal folder opens" begin a.txt b.png
pick a.txt b.png; check_or_abort "Rename opens (refusals)" open_batch
clear_field; ok_tap; sleep 1.5
check "an empty pattern keeps the dialog open and changes nothing" stays
clear_field; type_text '%s%s%s'; ok_tap; sleep 1.5
check "a blank pattern keeps the dialog open and changes nothing" stays
clear_field; type_text 'a/{n}'; ok_tap
check "a pattern with a slash is refused in the dialog" refused "$INVALID_ERR"
cancel_tap
check "Cancel closes the dialog" ui waitgone patternEdit 5
check "nothing was renamed" state_is "$before"
pick a.txt b.png; check_or_abort "Rename opens again (Back)" open_batch
type_text 'zz_{n}'
for _ in 1 2 3; do dialog_up || break; back; done
check "Back closes the dialog" ui waitgone patternEdit 5
sleep 1.5
check "Back renamed nothing" state_is "$before"

# --- 7. a name that exists: unselected; then the pattern is corrected ---
check_or_abort "the collision folder opens" begin p.txt q.txt Neu_01.txt
pick p.txt q.txt; check_or_abort "Rename opens (collision)" open_batch
type_text 'Neu_{n}'; ok_tap
check "a target that is another file is refused in the dialog" refused "$EXISTS_ERR"
check "the unselected file kept its content" f_is Neu_01.txt Neu_01.txt
exp=$(expect 'Neu2_{n}')
clear_field; type_text 'Neu2_{n}'; ok_tap
check "after the refusal a corrected pattern goes through" eventually 30 state_is "$exp"

# --- 8. a name that is another selected file's old name ---
check_or_abort "the swap folder opens" begin g_02.txt g_03.txt g_04.txt
pick g_02.txt g_03.txt g_04.txt; check_or_abort "Rename opens (swap)" open_batch
type_text 'g_{n}'
exp=$(expect 'g_{n}')
conflict=0; allnames=$(a shell "ls '$S'" | tr -d '\r')
while IFS=$'\t' read -r new old; do
    [ "${new%/}" != "$old" ] && grep -qxF "${new%/}" <<<"$allnames" && conflict=1
done <<<"$exp"
ok_tap
if [ $conflict = 1 ]; then
    check "a target that is another selected file's name is refused (the renames run side by side)" refused "$EXISTS_ERR"
    cancel_tap
else
    echo "NOTE the list order made no collision this time (identity or free names): the pattern is applied"
    check "no collision: the numbers are applied" eventually 30 state_is "$exp"
fi

# --- 9. a name that differs only in case from an unselected file ---
a shell "echo probe > '$DIR/ci-probe'"
ci=0; a shell "test -e '$DIR/CI-PROBE'" && ci=1
a shell "rm -f '$DIR/ci-probe'"
if [ $ci = 1 ]; then
    check_or_abort "the case folder opens" begin case_01.txt z1.txt z2.txt
    pick z1.txt z2.txt; check_or_abort "Rename opens (case)" open_batch
    type_text 'CASE_{n}'; ok_tap
    check "a name that differs only in case from an existing file is refused in the dialog" refused "$EXISTS_ERR"
    close_job_errors
    check "the refused case-only name overwrote or renamed no file" state_is "$before"
    dialog_up && cancel_tap
else
    echo "SKIP case-only collision (this card is case-sensitive)"
fi

# --- 10. names of 255 and of 256 bytes ---
check_or_abort "the long-name folder opens" begin x1.txt x2.txt
pick x1.txt x2.txt; check_or_abort "Rename opens (255 bytes)" open_batch
P249=$(printf 'p%.0s' $(seq 249))
type_text "$P249{n}"
exp=$(expect "$P249{n}")
ok_tap
check "names of 255 bytes are renamed, content kept" eventually 30 state_is "$exp"
check_or_abort "the long-name folder opens again" begin y1.txt y2.txt
pick y1.txt y2.txt; check_or_abort "Rename opens (256 bytes)" open_batch
type_text "$(printf 'n%.0s' $(seq 250)){n}"; ok_tap
sleep 3 # deliberate: the jobs of names that are too long fail and show their errors
if job_error; then
    fail "names of 256 bytes are refused in the dialog (the jobs failed instead)"; close_job_errors
else
    check "names of 256 bytes are refused in the dialog" dialog_up
fi
check "the two files kept name and content" state_is "$before"
dialog_up && cancel_tap

# --- 11. the typed pattern survives a rotation ---
check_or_abort "the rotation folder opens" begin r1.txt r2.txt
pick r1.txt r2.txt; check_or_abort "Rename opens (rotation)" open_batch
type_text 'Rot_{n}'
read -r w0 _ < <(screen_size)
rotate_other
read -r w1 _ < <(screen_size)
check "the screen rotated" test "$w0" != "$w1"
ime_off
check "the dialog is still open after the rotation" ui see patternEdit
check "the typed pattern survived the rotation" test "$(edit_text patternEdit)" = 'Rot_{n}'
check "the preview follows the pattern after the rotation" eval 'ui texts | grep -qF "→ Rot_01"'
rotate_back
ime_off
check "the typed pattern survived rotating back" test "$(edit_text patternEdit)" = 'Rot_{n}'
exp=$(expect 'Rot_{n}')
ok_tap
check "the files are renamed after the rotation" eventually 30 state_is "$exp"

# --- 12. OK at the same instant twice ---
check_or_abort "the double-tap folder opens" begin d1.txt d2.txt
pick d1.txt d2.txt; check_or_abort "Rename opens (double tap)" open_batch
type_text 'Dbl_{n}'; ime_off
exp=$(expect 'Dbl_{n}')
double_tap button1
sleep 3 # deliberate: a second round of jobs would fail and show its errors by now
check "a double tap on Rename renamed the files once" state_is "$exp"
check "a double tap on Rename shows no error" no_error_dialog
close_job_errors

# --- 13. 105 files: three digits ---
check_or_abort "the many-files folder is made" a shell "rm -rf '$S'; mkdir -p '$S'; cd '$S' && for i in \$(seq 1 105); do n=f\$(printf %03d \$i).txt; printf '%s' \$n > \$n; done"
open_dir "$S"
check_or_abort "the many-files folder opens" ui wait nameText 10
check_or_abort "all entries are selected" pick_all
check_or_abort "Rename opens (105)" open_batch
check "the title counts 105" ui see "105 Elemente umbenennen|Rename 105 items"
type_text 'm_{n}'; ok_tap
want_names=$(printf 'm_%03d.txt\n' $(seq 1 105))
want_content=$(printf 'f%03d.txt\n' $(seq 1 105))
check "105 files are named m_001.txt … m_105.txt" \
    eventually 90 eval '[ "$(a shell "ls \"$S\"" | tr -d "\r")" = "$want_names" ]'
check "no content was lost or doubled: every old name is still the content of one file" \
    eval '[ "$(a shell "cd \"$S\" && for f in *; do cat \$f; echo; done" | tr -d "\r" | LC_ALL=C sort)" = "$want_content" ]'

finish
