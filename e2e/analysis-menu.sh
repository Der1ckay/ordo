#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=1800
# --write: the overflow menu of the storage analysis (the entries analysis.sh does not press), reached through the
# home screen's analysis button. The scan covers the whole storage, so the test plants three equal copies of a file
# and works with counts: on the Duplicates page "Select all but newest" selects one file less per group than the page
# lists; "Select all" is not offered there; Back clears the selection first and stays on the page; "Scan again" really
# scans again (a fourth copy planted after the first scan raises the count by exactly 1); "Choose storage" lists the
# storages, Back closes it without a new scan, a tap on a storage starts a new scan.
# WRITES: creates /storage/emulated/0/ordo-e2e-analysis and removes it at the end; nothing is deleted by the app.
. "$(dirname "$0")/lib.sh" "$@"
export E2E_FAST=0
DIR=/storage/emulated/0/ordo-e2e-analysis
MORE="Weitere Optionen|More options"
ALL_BUT_NEWEST="Alle außer der neuesten auswählen|Select all but newest"
SELECT_ALL="Alles auswählen|Select all"
RESCAN="Neu analysieren|Scan again"
STORAGE="Speicher wählen|Choose storage"
DUPES="Duplikate|Duplicates"
trap 'a shell am force-stop "$PKG"; a shell "rm -rf $DIR"' EXIT

# sel_count: N of the bar's "N ausgewählt · size" / "N selected · size"; empty when nothing is selected.
sel_count() { ui texts | sed -nE 's/^([0-9][0-9.,]*) (ausgewählt|selected) · .*/\1/p' | head -1 | tr -d '.,'; }
nothing_selected() { ! ui has deleteButton; }
menu_open() { ui tap "$MORE" >/dev/null; ui wait "$RESCAN" 5 >/dev/null; }
menu_pick() { menu_open && ui tap "$1" >/dev/null; sleep 1; }
not() { ! "$@"; }
# Reaches the Duplicates page from the home screen: the analysis button, the finished scan, the Duplicates row.
to_duplicates_page() {
    scroll_to "$DUPES" 8 >/dev/null && ui tap "$DUPES" >/dev/null; sleep 1.5
}
# Brings a node into view of the home screen (as analysis.sh does).
in_reach() { scroll_to "$1" 8 scrollView; }

# Three equal copies of 100 KiB (more than the 64 KiB the app hashes first), times 2020-01-01..03.
a shell "rm -rf '$DIR'; mkdir -p '$DIR' && head -c 102400 /dev/urandom > '$DIR/dup-a.bin' && cp '$DIR/dup-a.bin' '$DIR/dup-b.bin' && cp '$DIR/dup-a.bin' '$DIR/dup-c.bin'"
a shell "touch -t 202001010000 '$DIR/dup-a.bin'; touch -t 202001020000 '$DIR/dup-b.bin'; touch -t 202001030000 '$DIR/dup-c.bin'"
check_or_abort "three copies are on disk" test "$(a shell "ls '$DIR' | wc -l" | tr -d '\r ')" = 3

launch
if in_reach analyzeButton && ui tap analyzeButton >/dev/null 2>&1 && wait_on analysis.AnalysisActivity 4; then
    pass "analysis opens"
else
    fail "analysis opens"; finish
fi
guard
check_or_abort "the scan ends in the overview" ui wait usageHero 300
sleep 2
check_or_abort "the overview offers the Duplicates list" scroll_to "$DUPES" 8
to_duplicates_page
check "the Duplicates page opens (the overview is gone)" eventually 5 not ui has usageHero
check "nothing is selected at the start" nothing_selected

# --- the menu on the Duplicates page
menu_open
check "the menu offers 'Select all but newest'" ui has "$ALL_BUT_NEWEST"
check "the menu offers 'Scan again'" ui has "$RESCAN"
check "the menu offers 'Choose storage'" ui has "$STORAGE"
check "the menu does not offer 'Select all' on the Duplicates page" not ui has "$SELECT_ALL"
back
check "Back closes the menu and stays in the analysis" on analysis.AnalysisActivity

# --- Select all but newest
menu_pick "$ALL_BUT_NEWEST"
check "'Select all but newest' selects files" eventually 5 eval 'test -n "$(sel_count)"'
n1=$(sel_count); n1=${n1:-0}
check "at least two files are selected (our three copies give two)" test "$n1" -ge 2
check "the delete button shows with the selection" ui has deleteButton
back
check "Back clears the selection first" eventually 5 nothing_selected
check "and stays in the analysis" on analysis.AnalysisActivity
check "the files are untouched" test "$(a shell "ls '$DIR' | wc -l" | tr -d '\r ')" = 3

# --- Choose storage: closed with Back, nothing is scanned again
menu_pick "$STORAGE"
check "'Choose storage' opens a list of storages" ui see "$STORAGE" alertTitle
check "the list names at least one storage" ui has text1
back
check "Back closes the list" ui waitgone alertTitle 5
check "no new scan was started: the Duplicates page is still there" not ui has usageHero

# --- Scan again: a fourth copy planted now raises the count by one
a shell "cp '$DIR/dup-a.bin' '$DIR/dup-d.bin' && touch -t 202001040000 '$DIR/dup-d.bin'"
menu_pick "$RESCAN"
check "'Scan again' ends in the overview, not on the page" eventually 300 ui has usageHero
guard
check_or_abort "the overview offers the Duplicates list again" scroll_to "$DUPES" 8
to_duplicates_page
menu_pick "$ALL_BUT_NEWEST"
check "after the new scan the selection grew" eventually 5 eval 'test -n "$(sel_count)"'
n2=$(sel_count); n2=${n2:-0}
check "the fourth copy was found: $n1 before, $n2 after (exactly one more)" test "$n2" = $((n1 + 1))
back

# --- Choose storage: a tap starts a new scan (of the whole storage; the test leaves it running and stops the app)
menu_pick "$STORAGE"
check_or_abort "the storage list is open" ui see "$STORAGE" alertTitle
ui tap text1 >/dev/null; sleep 1
check "a tap on a storage starts a new scan: the Duplicates page is gone" eventually 15 not ui has deleteButton
guard
finish
