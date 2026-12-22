#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once
# Regression (0.18.1): a quick-access folder (Pictures), then a subfolder, then back left the list for the home screen.
# Back walks up to the folder the tile opened, and only back there returns home.
# WRITES: creates /sdcard/Pictures/ordo-e2e-back (with one subfolder) and removes only that at the end; switches home's
# quick access on while the test runs when it was off.
. "$(dirname "$0")/lib.sh" "$@"
DIR=/sdcard/Pictures/ordo-e2e-back
SUB=ordo-e2e-sub
trap 'a shell rm -rf "$DIR" >/dev/null' EXIT
# The Pictures tile is hidden while the folder is empty: the test folder keeps it on screen.
a shell mkdir -p "$DIR/$SUB"
# The tile also needs the standard folder Pictures switched on (Settings > Storage & folders > Standard folders); it was
# off on the A15 (16.12.2026). On for the test, put back at the end, through the same settings rows a user taps.
PICS="Bilder|Pictures"
std_list() {
    a shell am force-stop "$PKG"
    a shell am start -W -n "$PKG/me.zhanghai.android.files.settings.SettingsActivity" >/dev/null; guard
    ui wait "Aussehen|Appearance" 8 >/dev/null && scroll_to "Speicher & Ordner|Storage & folders" &&
        ui tap "Speicher & Ordner|Storage & folders" >/dev/null &&
        { ui wait "Standardordner|Standard folders" 8 >/dev/null || scroll_to "Standardordner|Standard folders"; } &&
        ui tap "Standardordner|Standard folders" >/dev/null &&
        wait_on settings.StandardDirectoryListActivity 6 && scroll_to "$PICS"
}
pics_was=on
wake
if std_list && ! ui checked "$PICS"; then pics_was=off; ui tap "$PICS" >/dev/null; sleep 1; fi
launch
# tap_in LIST TARGET: tap the TARGET text that lies inside LIST ("Bilder" is also a category card).
tap_in() {
    local l t x1 y1 x2 y2
    read -r _ l _ t < <(ui bounds "$1" | head -1) || return 1
    read -r x1 y1 x2 y2 < <(ui bounds "$2" nameText | awk -v l="$l" -v t="$t" '$2 >= l && $4 <= t' | head -1)
    [ -n "${y2:-}" ] && a shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2))
}
# The list's header can be on screen while its tiles are still below the edge (rc1b, A15 portrait): scroll on
# until the tile itself lies inside the list, then tap it.
tap_tile() {
    local i
    for i in 1 2 3 4 5 6 7 8; do
        tap_in quickAccessList "Bilder|Pictures" && return 0
        scroll_in up scrollView || return 1
    done
    return 1
}
# Quick access is a setting of its own (home's More menu) and was off on the A15 (15.12.2026): on for the test, put
# back at the end.
QUICK="Schnellzugriff anzeigen|Show quick access"
more() { guard; ui tap moreButton >/dev/null 2>&1; sleep 1; }
quick_was=shown
more; ui checked "$QUICK" || quick_was=hidden; back 1
if [ "$quick_was" = hidden ]; then more; ui tap "$QUICK" title >/dev/null; sleep 1.5; fi # deliberate: written, then read
# The page's own scroller: without it the deepest one is the sideways recent-files row.
check_or_abort "the Pictures tile is on the home screen" scroll_to quickAccessList 8 scrollView
check_or_abort "the Pictures tile opens the file list" eval 'tap_tile && wait_on filelist.FileListActivity 6'
guard
check_or_abort "the test folder is listed in Pictures" ui see ordo-e2e-back nameText
ui tap ordo-e2e-back nameText >/dev/null
check_or_abort "the subfolder opens" ui see "$SUB" nameText
ui tap "$SUB" nameText >/dev/null
sleep 1.5; guard
back
check "back from the subfolder stays in the file list" on filelist.FileListActivity
check "back from the subfolder shows its parent" ui see "$SUB" nameText
back
check "back from the test folder shows Pictures" ui see ordo-e2e-back nameText
back 2
check "back on Pictures, where the tile opened, returns home" on home.HomeActivity
if [ "$quick_was" = hidden ]; then more; ui tap "$QUICK" title >/dev/null; sleep 1.5; fi # deliberate: as above
if [ "$pics_was" = off ] && std_list; then ui tap "$PICS" >/dev/null; sleep 1; fi
finish
