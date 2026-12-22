#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=900
# --write: the two search options of the file list's menu, which only show while the search is open: "Search in file
# contents" (a word that stands only inside a file finds nothing by name and finds the file with the option on) and
# "Regular expression" (a pattern with a dot finds nothing as plain text and finds the file as a pattern); both entries
# are hidden again once the search is closed, and the settings are put back. Typing and the live filter as such are in
# the Maestro flow 27. WRITES: creates /storage/emulated/0/ordo-e2e-search and removes it at the end.
. "$(dirname "$0")/lib.sh" "$@"
export E2E_FAST=0
DIR=/storage/emulated/0/ordo-e2e-search
MORE="Weitere Optionen|More options"
CONTENT="Im Dateiinhalt suchen|Search in file contents"
REGEX="Regulärer Ausdruck|Regular expression"
content0=; regex0=
trap 'a shell "rm -rf $DIR"; a shell am force-stop "$PKG"' EXIT

not() { ! "$@"; }
# The keyboard is taken away first: with it up, the first Back closes it instead of the menu.
menu_open() {
    local i
    for i in 1 2 3; do
        # Not ime_off: its Back can collapse the search. The menu key first: with hits listed, "More options" also
        # names each row's own menu button, and a tap opened a file's menu (Tab S9, 17.12.2026).
        a shell input keyevent KEYCODE_MENU
        ui wait "$CONTENT" 3 >/dev/null 2>&1 && return 0
        ui has "$CONTENT" || { ui has "Umbenennen|Rename" && back; }
        ui tap "$MORE" >/dev/null 2>&1
        ui wait "$CONTENT" 3 >/dev/null 2>&1 && return 0
        sleep 1
    done
    echo "menu_open: the search menu did not open; the screen:" >&2; ui texts | head -25 | sed 's/^/  /' >&2
    return 1
}
menu_close() { ui has "$CONTENT" && back; return 0; }
# opt_is LABEL: the entry is ticked (the menu is opened and closed again).
opt_is() { menu_open && ui checked "$1"; local r=$?; menu_close; return $r; }
# opt_set LABEL on|off
opt_set() {
    local is=off
    opt_is "$1" && is=on
    if [ "$is" != "$2" ]; then menu_open && ui tap "$1" >/dev/null; sleep 1; fi
}
# search_for QUERY: the field holds QUERY (typed into an empty field), the search waits out its debounce and loads.
search_for() {
    ui has search_src_text || { ui tap action_search >/dev/null; ui wait search_src_text 5 >/dev/null || return 1; }
    clear_field; type_name "$1" search_src_text || return 1
    sleep 3 # deliberate: the search waits for the end of typing (debounce) and then loads
}
# The toolbar's own collapse button closes the search; Back is the fallback.
close_search() {
    local i
    for i in 1 2 3; do
        ui has search_src_text || return 0
        ui tap "Minimieren|Collapse" >/dev/null 2>&1 || back
        sleep 1
    done
    ! ui has search_src_text
}

a shell "rm -rf '$DIR'; mkdir -p '$DIR' && echo zzneedleqq > '$DIR/alpha.txt' && echo nothing > '$DIR/beta.txt' && echo x > '$DIR/gamma.log'"
check_or_abort "the test files are on disk" test "$(a shell "ls '$DIR' | wc -l" | tr -d '\r ')" = 3

launch
open_dir "$DIR"
check_or_abort "the test folder opens" ui wait alpha.txt 8
guard
ui tap action_search >/dev/null; ui wait search_src_text 5 >/dev/null
check "the options are in the menu while the search is open" eval 'menu_open && ui has "$REGEX"'
menu_close
content0=off; opt_is "$CONTENT" && content0=on
regex0=off; opt_is "$REGEX" && regex0=on

# --- contents: a word that is only inside a file
opt_set "$CONTENT" off; opt_set "$REGEX" off
search_for zzneedleqq
check "by name alone the word inside a file finds nothing" not ui has alpha.txt nameText
opt_set "$CONTENT" on
check "the entry shows as ticked" opt_is "$CONTENT"
check "with the contents option the file holding the word is found" ui see alpha.txt nameText
check "a file without the word is not" not ui has beta.txt nameText
opt_set "$CONTENT" off
check "switched off again, the file is gone from the hits" eventually 10 not ui has alpha.txt nameText

# --- regular expression: the dot stands for any letter
search_for 'alp.a'
check "as plain text 'alp.a' finds nothing" not ui has alpha.txt nameText
opt_set "$REGEX" on
check "the entry shows as ticked" opt_is "$REGEX"
check "as a pattern 'alp.a' finds alpha.txt" ui see alpha.txt nameText
check "and not beta.txt" not ui has beta.txt nameText
opt_set "$REGEX" off

# --- the entries belong to the search
close_search
check "the search is closed and the folder lists everything again" ui see beta.txt nameText
check "the two search options are not in the menu of the closed search" eval 'ui tap "$MORE" >/dev/null; sleep 0.7; ! ui has "$CONTENT" && ! ui has "$REGEX"'
back

# --- the settings as they were
ui tap action_search >/dev/null; ui wait search_src_text 5 >/dev/null
opt_set "$CONTENT" "$content0"; opt_set "$REGEX" "$regex0"
check "the contents option is as it was" test "$(opt_is "$CONTENT" && echo on || echo off)" = "$content0"
check "the regular-expression option is as it was" test "$(opt_is "$REGEX" && echo on || echo off)" = "$regex0"
close_search
finish
