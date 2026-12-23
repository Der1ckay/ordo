#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=2400
# --write: the "View and sort" menu of the file list against a prepared folder whose real order is known from the files
# on disk (sizes and modification times set with head and touch, checked with stat before anything is compared): sort by
# name, type, size and last modified, ascending and descending, with folders first on and off (the order on screen is
# read row by row and compared with the expected one); list and grid, the three item sizes (a row is at least as high as
# its minimum, Large is higher than Small, a grid row holds more small than large items, the order in the grid is the
# order of the list); the "Only for this folder" switch: everything is set on that folder only (a second folder and the
# global settings stay as they were), it survives a restart of the app, and switching it off brings the folder back to
# the global order. The global sort and view settings are never touched: every change is made with "Only for this
# folder" on. WRITES: creates /storage/emulated/0/ordo-e2e-sort and ordo-e2e-sort-b and removes them at the end.
. "$(dirname "$0")/lib.sh" "$@"
export E2E_FAST=0
DIR=/storage/emulated/0/ordo-e2e-sort
DIRB=/storage/emulated/0/ordo-e2e-sort-b
trap 'a shell "rm -rf $DIR $DIRB"' EXIT
ONLY="Nur für diesen Ordner|Only for this folder"
ASC="Aufsteigend|Ascending"; DESC="Absteigend|Descending"
FIRST="Ordner zuerst|Folders first"
LIST="Liste|List"; GRID="Raster|Grid"
SMALL="Klein|Small"; MEDIUM="Mittel|Medium"; LARGE="Groß|Large"
BY_NAME="Name"; BY_TYPE="Typ|Type"; BY_SIZE="Größe|Size"; BY_TIME="Zuletzt geändert|Last modified"
SORT_DIALOG="Ansicht und Sortierung|View and sort options"

# Folder: bdir ddir (folders), alpha.txt 300 B, bravo.png 100 B, charlie.dat 200 B, delta.TXT 50 B, echo 400 B (no
# extension). Times (2020-01-DD): charlie 01, delta 02, bravo 03, alpha 04, echo 05, ddir 06, bdir 07.
mkfile() { a shell "head -c $2 /dev/zero > '$1/$3' && touch -t $4 '$1/$3'"; }
a shell "rm -rf '$DIR' '$DIRB'; mkdir -p '$DIR/bdir' '$DIR/ddir' '$DIRB/dir1'"
mkfile "$DIR" 300 alpha.txt 202001040000; mkfile "$DIR" 100 bravo.png 202001030000
mkfile "$DIR" 200 charlie.dat 202001010000; mkfile "$DIR" 50 delta.TXT 202001020000; mkfile "$DIR" 400 echo 202001050000
a shell "touch -t 202001070000 '$DIR/bdir'; touch -t 202001060000 '$DIR/ddir'"
mkfile "$DIRB" 10 a.txt 202001030000; mkfile "$DIRB" 10 m.txt 202001010000; mkfile "$DIRB" 10 z.txt 202001020000
sizes() { a shell "cd '$DIR' && stat -c '%n %s' alpha.txt bravo.png charlie.dat delta.TXT echo" | tr -d '\r' | tr '\n' ' '; }
mtimes() { a shell "cd '$DIR' && stat -c '%n %Y' charlie.dat delta.TXT bravo.png alpha.txt echo ddir bdir" | tr -d '\r' | awk '{ print $2 }' | tr '\n' ' '; }
check_or_abort "the prepared sizes are on disk" test "$(sizes)" = "alpha.txt 300 bravo.png 100 charlie.dat 200 delta.TXT 50 echo 400 "
t=$(mtimes); check_or_abort "the prepared times are on disk, in the order charlie < delta < bravo < alpha < echo < ddir < bdir" \
    eval 'set -- $t; [ $# = 7 ] && [ $1 -lt $2 ] && [ $2 -lt $3 ] && [ $3 -lt $4 ] && [ $4 -lt $5 ] && [ $5 -lt $6 ] && [ $6 -lt $7 ]'

not() { ! "$@"; }
nl() { printf '%s\n' "$@"; }
# Expected orders (one name per line).
NAME_ASC_DF=$(nl bdir ddir alpha.txt bravo.png charlie.dat delta.TXT echo)
NAME_DESC_DF=$(nl ddir bdir echo delta.TXT charlie.dat bravo.png alpha.txt)
NAME_ASC=$(nl alpha.txt bdir bravo.png charlie.dat ddir delta.TXT echo)
NAME_DESC=$(nl echo delta.TXT ddir charlie.dat bravo.png bdir alpha.txt)
TYPE_ASC_DF=$(nl bdir ddir echo charlie.dat bravo.png alpha.txt delta.TXT)
TYPE_DESC_DF=$(nl ddir bdir delta.TXT alpha.txt bravo.png charlie.dat echo)
SIZE_ASC_FILES=$(nl delta.TXT bravo.png charlie.dat alpha.txt echo)
SIZE_DESC_FILES=$(nl echo alpha.txt charlie.dat bravo.png delta.TXT)
TIME_ASC_DF=$(nl ddir bdir charlie.dat delta.TXT bravo.png alpha.txt echo)
TIME_DESC_DF=$(nl bdir ddir echo alpha.txt bravo.png delta.TXT charlie.dat)
TIME_ASC=$(nl charlie.dat delta.TXT bravo.png alpha.txt echo ddir bdir)
TIME_DESC=$(nl bdir ddir echo alpha.txt bravo.png delta.TXT charlie.dat)

menu_open() {
    ui has "$SORT_DIALOG" && return 0
    ui tap action_view_sort >/dev/null && ui wait "$SORT_DIALOG" 5 >/dev/null
}
# pick LABEL: a radio choice is applied immediately; close the dialog before checking the file list.
pick() { menu_open && scroll_to "$1" 6 && ui tap "$1" >/dev/null || return 1; sleep 1; back; }
# set_check LABEL on|off: a switch is tapped only when it is not yet in that state.
set_check() {
    local is=off
    menu_open && scroll_to "$1" 6 || return 1
    ui checked "$1" && is=on
    if [ "$is" != "$2" ]; then ui tap "$1" >/dev/null; fi
    sleep 1
    back
}
checked_now() { menu_open && scroll_to "$1" 6 && ui checked "$1"; local r=$?; back; return $r; }
# arrange KEY asc|desc DF-on|off: the sort menu set to that.
arrange() {
    pick "$1" || return 1
    if [ "$2" = asc ]; then pick "$ASC" || return 1; else pick "$DESC" || return 1; fi
    set_check "$FIRST" "$3"
}
order_is() { local want=$1 got; got=$(list_order); [ "$got" = "$want" ]; }
# files_are WANT: the last five rows (the files) are in that order and the first two are the folders, in either order.
files_are() {
    local got; got=$(list_order)
    [ "$(tail -5 <<<"$got")" = "$1" ] && [ "$(head -2 <<<"$got" | LC_ALL=C sort | tr '\n' ' ')" = "bdir ddir " ]
}
sorted_as() { eventually 10 order_is "$2" && pass "$1" || fail "$1 (saw: $(list_order | tr '\n' ' '))"; }
# shape: "rows-in-first-row row-height" of the open folder.
# The columns are the distinct left edges (x1) of the itemLayout nodes in the first row, not nameText nodes with the
# same y1: names of one and two lines start at different heights in a grid.
shape() {
    ui bounds itemLayout | awk '
        NF >= 4 { y[NR] = $2; x[NR] = $1; h[NR] = $4 - $2; if (min == "" || $2 < min) min = $2 }
        END {
            for (i in y) if (y[i] - min < 10 && !(x[i] in seen)) { seen[x[i]] = 1; n++; if (hh == "") hh = h[i] }
            print n + 0, hh + 0
        }'
}
dens=$(a shell wm density | grep -oE '[0-9]+' | tail -1)

launch
open_dir "$DIRB"
check_or_abort "the second folder opens" ui wait nameText 10
guard
orderB=$(list_order); shapeB=$(shape)
check_or_abort "the second folder lists its four entries" test "$(wc -l <<<"$orderB")" = 4
open_dir "$DIR"
check_or_abort "the sort folder opens" ui wait nameText 10
check "'View and sort' has the entries of the menu" eval 'menu_open && scroll_to "$ONLY" 6 && ui has "$BY_TIME"'
back
# A leftover from an aborted run: the folder's own setting off, so base_order is the global one.
set_check "$ONLY" off
base_order=$(list_order); base_shape=$(shape)
check_or_abort "the folder shows its seven entries with the global settings" test "$(wc -l <<<"$base_order")" = 7
check "'Only for this folder' is off" not checked_now "$ONLY"

# --- the folder's own setting on; start from a known state ---
check_or_abort "'Only for this folder' can be switched on" set_check "$ONLY" on
check "'Only for this folder' shows as on" checked_now "$ONLY"
pick "$LIST"; pick "$MEDIUM"
check "List is selected" checked_now "$LIST"
check "Medium is selected" checked_now "$MEDIUM"

# --- sorting, each against the order the files have on disk ---
arrange "$BY_NAME" asc on;  sorted_as "name, ascending, folders first" "$NAME_ASC_DF"
check "Name is selected" checked_now "$BY_NAME"
arrange "$BY_NAME" desc on; sorted_as "name, descending, folders first" "$NAME_DESC_DF"
arrange "$BY_NAME" desc off; sorted_as "name, descending, folders not first" "$NAME_DESC"
arrange "$BY_NAME" asc off; sorted_as "name, ascending, folders not first" "$NAME_ASC"
check "'Folders first' shows as off" not checked_now "$FIRST"
arrange "$BY_TYPE" asc on;  sorted_as "type, ascending, folders first" "$TYPE_ASC_DF"
arrange "$BY_TYPE" desc on; sorted_as "type, descending, folders first" "$TYPE_DESC_DF"
arrange "$BY_SIZE" asc on
eventually 10 files_are "$SIZE_ASC_FILES" && pass "size, ascending, folders first (folders on top, files by size)" \
    || fail "size, ascending, folders first (saw: $(list_order | tr '\n' ' '))"
arrange "$BY_SIZE" desc on
eventually 10 files_are "$SIZE_DESC_FILES" && pass "size, descending, folders first (folders on top, files by size)" \
    || fail "size, descending, folders first (saw: $(list_order | tr '\n' ' '))"
arrange "$BY_TIME" asc on;  sorted_as "last modified, ascending, folders first" "$TIME_ASC_DF"
arrange "$BY_TIME" desc on; sorted_as "last modified, descending, folders first" "$TIME_DESC_DF"
arrange "$BY_TIME" asc off; sorted_as "last modified, ascending, folders not first" "$TIME_ASC"
arrange "$BY_TIME" desc off; sorted_as "last modified, descending, folders not first" "$TIME_DESC"
check "the files on disk did not change by being sorted" test "$(sizes)" = "alpha.txt 300 bravo.png 100 charlie.dat 200 delta.TXT 50 echo 400 "

# --- back in the middle of the menu ---
arrange "$BY_NAME" asc on
menu_open; back
check "Back closes the menu" eventually 5 eval '! ui has "$BY_TIME"'
check "Back in the menu changed nothing" order_is "$NAME_ASC_DF"

# --- list and grid, item sizes ---
pick "$LIST"; pick "$SMALL"
shape_s=$(shape); read -r _ hs <<<"$shape_s"
pick "$LARGE"
shape_l=$(shape); read -r _ hl <<<"$shape_l"
min_s=$((55 * dens / 160 - 1)); min_l=$((89 * dens / 160 - 1))
check "list, Small: a row is at least 55 dp high (${hs}px at $dens dpi)" test "$hs" -ge "$min_s"
check "list, Large: a row is at least 89 dp high (${hl}px at $dens dpi)" test "$hl" -ge "$min_l"
check "list: Large rows are higher than Small rows" test "$hl" -gt "$hs"
check "list, Large: one entry per row" eval 'set -- $shape_l; [ "$1" = 1 ]'
check "list: the order is still the name order" order_is "$NAME_ASC_DF"
pick "$GRID"; pick "$SMALL"
check "Grid is selected" checked_now "$GRID"
gs=$(shape); read -r ns _ <<<"$gs"
check "grid, Small: the order of the rows is the order of the list" eventually 10 order_is "$NAME_ASC_DF"
pick "$MEDIUM"
gm=$(shape); read -r nm _ <<<"$gm"
pick "$LARGE"
gl=$(shape); read -r nl_ _ <<<"$gl"
check "grid: Small holds more items in a row than Large ($ns > $nl_)" test "$ns" -gt "$nl_"
check "grid: Medium holds no more items in a row than Small and no fewer than Large ($ns, $nm, $nl_)" \
    eval '[ "$nm" -le "$ns" ] && [ "$nm" -ge "$nl_" ]'
check "grid: the sort still works (descending)" eval 'arrange "$BY_NAME" desc on && order_is "$NAME_DESC_DF"'
pick "$MEDIUM"; pick "$LIST"

# --- the setting belongs to this folder ---
arrange "$BY_TIME" desc on; pick "$GRID"; pick "$LARGE"
open_dir "$DIRB"
check_or_abort "the second folder opens again" ui wait nameText 10
check "the second folder is not touched: same order" test "$(list_order)" = "$orderB"
check "the second folder is not touched: same shape" test "$(shape)" = "$shapeB"
check "the second folder's own switch is off" not checked_now "$ONLY"
open_dir "$DIR"
check_or_abort "the sort folder opens again after a restart" ui wait nameText 10
check "after a restart the folder keeps its own order" eventually 10 order_is "$TIME_DESC_DF"
check "after a restart the folder keeps its own view (Grid, Large)" eval 'checked_now "$GRID" && checked_now "$LARGE"'
check "after a restart the switch is still on" checked_now "$ONLY"

# --- off: back to the global settings ---
check_or_abort "'Only for this folder' can be switched off" set_check "$ONLY" off
check "the switch shows as off" not checked_now "$ONLY"
check "the folder shows the global order again" eventually 10 order_is "$base_order"
check "the folder shows the global view again" eventually 10 test "$(shape)" = "$base_shape"
open_dir "$DIRB"
check "the second folder still shows what it showed at the start" eval 'ui wait nameText 10 && [ "$(list_order)" = "$orderB" ]'

finish
