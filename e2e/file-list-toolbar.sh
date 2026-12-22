#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=1200
# --write: the overflow menu of the file list (the entries no other suite presses), each checked by its effect:
# "Show hidden files" shows and hides a dot file and survives a restart, "Refresh" brings in a file created from the
# outside, "Select all" selects every row (the count in the bar), "Go to" opens a typed folder and Cancel changes
# nothing, "Go up" shows the parent with the folder in it, "Copy path" puts the folder's path on the clipboard (pasted
# into the search field), "Add bookmark" puts the folder into the drawer and into Settings > Bookmark folders, where it
# is removed again, "New window" opens the folder in a second window and Back returns to the first.
# Not pressed on purpose: "Create shortcut" (the launcher's own dialog), "Open in terminal" and "Share" (other apps).
# WRITES: creates /storage/emulated/0/ordoe2etoolbar and removes it at the end; the "show hidden files" setting and
# the bookmark are put back.
. "$(dirname "$0")/lib.sh" "$@"
export E2E_FAST=0
# No "-" in the typed paths: the Tab S9 Ultra's keyboard typed it as a space (15.12.2026).
DIR=/storage/emulated/0/ordoe2etoolbar
NAME=ordoe2etoolbar
SETTINGS=me.zhanghai.android.files.settings.SettingsActivity
MORE="Weitere Optionen|More options"
HIDDEN="Versteckte Dateien anzeigen|Show hidden files"
REFRESH="Aktualisieren|Refresh"
SELECT_ALL="Alles auswählen|Select all"
GO_TO="Gehe zu|Go to"
GO_UP="Gehe hoch|Go up"
COPY_PATH="Pfad kopieren|Copy path"
BOOKMARK="Lesezeichen hinzufügen|Add bookmark"
NEW_WINDOW="Neues Fenster|New window"
hidden0=
trap 'a shell "rm -rf $DIR"; a shell am force-stop "$PKG"' EXIT

not() { ! "$@"; }
bar_menu() { ui tap "$MORE" >/dev/null; sleep 0.7; }
bar_pick() { bar_menu; ui wait "$1" 5 >/dev/null && ui tap "$1" >/dev/null; sleep 1; }
hidden_is_on() { bar_menu; ui wait "$HIDDEN" 5 >/dev/null; ui checked "$HIDDEN"; local r=$?; back; return $r; }
# set_hidden on|off: the menu entry is tapped only when it is not yet in that state.
set_hidden() {
    local is=off
    hidden_is_on && is=on
    [ "$is" = "$1" ] || bar_pick "$HIDDEN"
    sleep 1
}
# bookmark_in_settings: the folder shows in the bookmark list of the settings (opened from scratch).
open_bookmarks() {
    a shell am start -W -n "$PKG/$SETTINGS" >/dev/null; sleep 1.5
    scroll_to "Speicher & Ordner|Storage & folders" 6 >/dev/null; ui tap "Speicher & Ordner|Storage & folders" >/dev/null
    ui wait "Lesezeichenordner|Bookmark folders" 6 >/dev/null || return 1
    ui tap "Lesezeichenordner|Bookmark folders" >/dev/null; sleep 1
}
# remove_bookmarks: every bookmark of the test folder (also leftovers of an aborted run) removed; fails if one stays.
remove_bookmarks() {
    local i
    for i in 1 2 3; do
        ui has "$NAME" nameText || return 0
        ui tap "$NAME" nameText >/dev/null; sleep 1
        ui tap button3 >/dev/null; sleep 1
    done
    ! ui has "$NAME" nameText
}

a shell "rm -rf '$DIR'; mkdir -p '$DIR/sub' && echo inner > '$DIR/sub/inner.txt' && echo v > '$DIR/visible.txt' && echo o > '$DIR/other.txt' && echo h > '$DIR/.hidden.txt'"
check_or_abort "the test files are on disk" test "$(a shell "ls -A '$DIR' | wc -l" | tr -d '\r ')" = 4

launch
open_dir "$DIR"
check_or_abort "the test folder opens" ui wait visible.txt 8
guard
hidden_is_on && hidden0=on || hidden0=off

# --- Show hidden files
set_hidden off
check "hidden files off: the dot file is not listed" not ui has .hidden.txt nameText
set_hidden on
check "Show hidden files: the dot file is listed" ui see .hidden.txt nameText
check "the entry shows as ticked" hidden_is_on
open_dir "$DIR"
check "after a restart the dot file is still listed" ui see .hidden.txt nameText
set_hidden off
check "switched off again: the dot file is gone" eventually 8 not ui has .hidden.txt nameText
check "the visible files stay" eval 'ui has visible.txt nameText && ui has other.txt nameText'

# --- Refresh
a shell "echo late > '$DIR/late.txt'"
bar_pick "$REFRESH"
check "Refresh lists a file that was created from the outside" ui see late.txt nameText
check "Refresh stays in the folder" on filelist.FileListActivity

# --- Select all
bar_pick "$SELECT_ALL"
check "Select all selects every row (4 of 4: sub, late, visible, other)" ui see "4 ausgewählt|4 selected"
back
check "Back ends the selection" eventually 5 not ui has "4 ausgewählt|4 selected"
check "and stays in the folder" ui has visible.txt nameText

# --- Go to
bar_pick "$GO_TO"
check_or_abort "'Go to' opens a dialog with the path" ui wait nameEdit 6
check "the field holds the current folder" test "$(edit_text nameEdit)" = "$DIR"
clear_field; check "the typed path is in the field" type_name "$DIR/nonexistent"
ime_off
ui tap button2 >/dev/null
check "Cancel closes the dialog" ui waitgone nameEdit 5
check "Cancel stays in the folder" ui has visible.txt nameText
bar_pick "$GO_TO"
ui wait nameEdit 6 >/dev/null
clear_field; check "the typed subfolder path is in the field" type_name "$DIR/sub"
ime_off
ui tap button1 >/dev/null
check "OK opens the typed folder" ui see inner.txt nameText
check "the folder opened is the subfolder" not ui has visible.txt nameText

# --- Go up
bar_pick "$GO_UP"
check "Go up shows the parent folder with the subfolder in it" ui see sub nameText
check "and the files of the parent" ui has visible.txt nameText

# --- Copy path (read back through the search field)
bar_pick "$COPY_PATH"
ui tap action_search >/dev/null; ui wait search_src_text 5 >/dev/null
a shell input keyevent KEYCODE_PASTE; sleep 1
check "Copy path put the folder's path on the clipboard" eval '[[ "$(edit_text search_src_text)" == *"$NAME" ]]'
for _ in 1 2 3; do ui has search_src_text || break; back; done
check "the search is closed again" not ui has search_src_text

# --- Add bookmark: toast, drawer, settings, remove
open_bookmarks
check_or_abort "the bookmark list opens" ui has "Lesezeichenordner|Bookmark folders"
check_or_abort "no bookmark of the test folder before the test" remove_bookmarks
back; back
open_dir "$DIR"
ui wait visible.txt 8 >/dev/null
bar_pick "$BOOKMARK"
# The toast is not in the accessibility tree: the drawer and the settings list prove the effect.
if ui has "Navigationsmenü öffnen|Open navigation drawer"; then
    ui tap "Navigationsmenü öffnen|Open navigation drawer" >/dev/null; sleep 1
    check "the bookmark is in the drawer" eval 'scroll_to "$NAME" 8'
    back
else
    echo "SKIP drawer (persistent drawer layout: no menu button)"
fi
open_bookmarks
check "the bookmark is in Settings > Bookmark folders" ui see "$NAME" nameText
ui tap "$NAME" nameText >/dev/null; sleep 1
check "its dialog shows the path" ui has pathText
ui tap button3 >/dev/null; sleep 1
check "Remove takes the bookmark away" eventually 6 not ui has "$NAME" nameText
back; back

# --- New window
open_dir "$DIR"
ui wait visible.txt 8 >/dev/null
bar_pick "$NEW_WINDOW"
sleep 2; guard
check "'New window' shows the folder (in a window of its own)" eval 'on filelist.FileListActivity && ui has visible.txt nameText'
back
check "Back leaves the second window and shows the folder of the first" eventually 6 eval 'on filelist.FileListActivity && ui has visible.txt nameText'

# --- put the setting back
[ "$hidden0" = on ] && set_hidden on
finish
