#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: timeout=240
# --write: the file-row overflow icon has a TalkBack label and remains usable in list and grid layouts. Creates one
# text file in /storage/emulated/0/ordo-e2e-row-overflow, opens each menu by its UI id, and proves its bytes never
# change. The folder is removed on EXIT.
. "$(dirname "$0")/lib.sh" "$@"
REL=ordo-e2e-row-overflow
DIR=/storage/emulated/0/$REL
TMP=$(mktemp)
trap 'a shell "rm -rf $DIR" >/dev/null 2>&1; rm -f "$TMP"' EXIT
printf '%s\n' ordo-e2e-row-overflow > "$TMP"
a shell "rm -rf $DIR; mkdir -p $DIR"
a push "$TMP" "$DIR/row.txt" >/dev/null
sum=$(a shell "md5sum $DIR/row.txt" | awk '{print $1}')
unchanged() { [ "$(a shell "md5sum $DIR/row.txt" | awk '{print $1}')" = "$sum" ]; }
open_folder() {
    a shell am start -W -a android.intent.action.VIEW -d "file://$DIR" -t inode/directory \
        -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" >/dev/null
    wait_on filelist.FileListActivity 6 && ui wait row.txt 8
}
choose_view() {
    ui tap action_view_sort >/dev/null
    ui tap "$1" >/dev/null
    ui wait row.txt 5
}

launch
check_or_abort "the one-file folder opens" open_folder; guard
check_or_abort "list view is selected" choose_view "Liste|List"
check "the list-row overflow button has the TalkBack label" ui has "Weitere Optionen|More options" menuButton
ui tap menuButton >/dev/null
# On a landscape phone the menu shows its first four entries (A15, 15.12.2026); Properties is scrolled to.
menu_has_properties() { ui see "Kopieren|Copy" && scroll_to "Eigenschaften|Properties" 6; }
check_or_abort "the labelled list-row overflow opens its actions" menu_has_properties
back
check "opening and closing the list-row menu leaves the file byte-for-byte" unchanged

check_or_abort "grid view is selected" choose_view "Raster|Grid"
# Large grid tiles keep the explicit overflow button visible even on narrow phones.
ui tap action_view_sort >/dev/null
ui tap "Groß|Large" >/dev/null
check_or_abort "the large grid tile is visible" ui see row.txt nameText
check "the grid-tile overflow button has the TalkBack label" ui has "Weitere Optionen|More options" menuButton
ui tap menuButton >/dev/null
check_or_abort "the labelled grid-tile overflow opens its actions" menu_has_properties
back
check "opening and closing the grid menu leaves the file byte-for-byte" unchanged

# Leave this test folder in list view; the per-path choice disappears with the folder in the EXIT trap.
check_or_abort "the test folder returns to list view" choose_view "Liste|List"
check "the test file still exists with its original bytes" unchanged
finish
