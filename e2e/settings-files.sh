#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=900
# --write: every row of Settings > Files & view, pressed and checked by its effect, each value put back at the end:
# "Show home screen at startup" off opens the file list instead of the home screen on the next start, on brings the home
# screen back; "Display long file name" and "Open Android package" offer all their options, each one shows in the
# summary and one survives a restart; "Archive file name encoding" opens its list and Back changes nothing; "Default
# folder" opens the folder picker and Back changes nothing; "Root access mode" opens its menu with the three modes and
# Back changes nothing (no mode is chosen: a root mode would change how every file job runs); the switches "Show
# thumbnail for PDF documents" (only where the row exists) and "Read remote files for thumbnail" flip, survive a
# restart and are flipped back. No file is touched.
. "$(dirname "$0")/lib.sh" "$@"
export E2E_FAST=0

SETTINGS=me.zhanghai.android.files.settings.SettingsActivity
HOME_ACTIVITY=me.zhanghai.android.files.home.HomeActivity
FILES="Dateien & Ansicht|Files & view"
HOME_ROW="Beim Start Startseite zeigen|Show home screen at startup"
ELLIPSIZE="Langen Dateinamen anzeigen|Display long file name"
ELL_OPTS=("Den Anfang kürzen|Ellipsize the beginning" "Die Mitte kürzen|Ellipsize the middle" "Das Ende kürzen|Ellipsize the end" "Laufschrift|Marquee")
APK="Öffnen einer APK-Datei|Open Android package"
APK_OPTS=("Installieren|Install" "Inhalt anzeigen|View contents" "Nachfragen|Ask what to do")
ENCODING="Zeichenkodierung des Dateinamens im Archiv|Archive file name encoding"
DEFAULT_DIR="Startordner|Default folder"
ROOT="Root Zugriffsmodus|Root access mode"
ROOT_OPTS=("Nur normaler Zugriff|Normal access only" "Automatisch|Automatic" "Nur Root-Zugriff|Root access only")
PDF="Miniaturansicht für PDF-Dateien anzeigen|Show thumbnail for PDF documents"
REMOTE="Remote-Dateien für Miniaturansichten lesen|Read remote files for thumbnail"
home0=; ell0=; apk0=; remote0=; pdf0=

not() { ! "$@"; }
open_page() {
    a shell am force-stop "$PKG"
    a shell am start -W -n "$PKG/$SETTINGS" >/dev/null
    sleep 2; guard
    scroll_to "$FILES" 8 >/dev/null
    ui tap "$FILES" >/dev/null
    ui wait "$HOME_ROW" 8 >/dev/null || return 1
    guard
}
row() { scroll_to "$1" 8 >/dev/null; }
open_choice() { row "$1" && ui tap "$1" >/dev/null && ui wait choice_root 6 >/dev/null; }
selected_entry() {
    local entry
    for entry in "$@"; do
        scroll_choice "$entry" || continue
        ui checked "$entry" && { echo "$entry"; return 0; }
    done
    return 1
}
choose_and_wait() {
    scroll_choice "$1" || { ui has choice_root && back; return 1; }
    ui tap "$1" choice_root >/dev/null 2>&1 || ui tap "$1" choice_label >/dev/null || { ui has choice_root && back; return 1; }
    ui waitgone choice_root 8 >/dev/null
}
# current TITLE OPTION...: the option that is ticked in the dialog of TITLE (the dialog is closed again).
current() {
    local title=$1 got; shift
    open_choice "$title" || return 1
    got=$(selected_entry "$@"); local r=$?
    back
    echo "$got"; return $r
}
# summary_of TITLE: the summary line under that preference's title.
summary_of() {
    ui texts | awk -F'|' -v want="$1" 'BEGIN { n = split(want, w, "\\|") }
        $2 ~ /title$/ { found = 0; for (i = 1; i <= n; i++) if ($1 == w[i]) found = 1; next }
        found && $2 ~ /summary$/ { print $1; exit }'
}
sw_on() { row "$1" && ui checked "$1"; }
# sw_set TITLE on|off: tapped only when it is not yet in that state.
sw_set() {
    local is=off
    sw_on "$1" && is=on
    [ "$is" = "$2" ] || { ui tap "$1" >/dev/null; sleep 1; }
}
restore() {
    open_page 2>/dev/null || return
    [ -n "$home0" ] && sw_set "$HOME_ROW" "$home0"
    [ -n "$remote0" ] && sw_set "$REMOTE" "$remote0"
    [ -n "$pdf0" ] && sw_set "$PDF" "$pdf0"
    [ -n "$ell0" ] && open_choice "$ELLIPSIZE" && choose_and_wait "$ell0"
    [ -n "$apk0" ] && open_choice "$APK" && choose_and_wait "$apk0"
}
trap 'restore; a shell am force-stop "$PKG"' EXIT

launch
check_or_abort "Files & view opens" open_page
for title in "$HOME_ROW" "$DEFAULT_DIR" "$ELLIPSIZE" "$APK" "$ENCODING" "$ROOT" "$REMOTE"; do
    check "the page shows: $title" row "$title"
done
home0=off; sw_on "$HOME_ROW" && home0=on
remote0=off; sw_on "$REMOTE" && remote0=on
ell0=$(current "$ELLIPSIZE" "${ELL_OPTS[@]}"); check "the ellipsize setting has a selected option" test -n "$ell0"
apk0=$(current "$APK" "${APK_OPTS[@]}"); check "the APK setting has a selected option" test -n "$apk0"
if row "$PDF"; then pdf0=off; sw_on "$PDF" && pdf0=on; fi

# --- the choices
for opt in "${ELL_OPTS[@]}"; do
    check "ellipsize: ${opt%%|*} can be chosen" eval 'open_choice "$ELLIPSIZE" && choose_and_wait "$opt"'
    check "ellipsize: the summary shows ${opt%%|*}" ui summary "$ELLIPSIZE" "$opt"
done
check "ellipsize: the choice survives a restart" eval 'open_page && ui summary "$ELLIPSIZE" "${ELL_OPTS[3]}"'
check "ellipsize: the last choice is still ticked" test "$(current "$ELLIPSIZE" "${ELL_OPTS[@]}")" = "${ELL_OPTS[3]}"
check "ellipsize: back to the original" eval 'open_choice "$ELLIPSIZE" && choose_and_wait "$ell0"'
for opt in "${APK_OPTS[@]}"; do
    check "APK: ${opt%%|*} can be chosen" eval 'open_choice "$APK" && choose_and_wait "$opt"'
    check "APK: the summary shows ${opt%%|*}" ui summary "$APK" "$opt"
done
check "APK: the choice survives a restart" eval 'open_page && ui summary "$APK" "${APK_OPTS[2]}"'
check "APK: back to the original" eval 'open_choice "$APK" && choose_and_wait "$apk0"'

# --- the switches
for sw in "$REMOTE" "$PDF"; do
    row "$sw" || { echo "SKIP $sw (not on this Android version)"; continue; }
    was=off; sw_on "$sw" && was=on
    other=on; [ "$was" = on ] && other=off
    ui tap "$sw" >/dev/null; sleep 1
    check "$sw: a tap flips it" test "$(sw_on "$sw" && echo on || echo off)" = "$other"
    open_page
    check "$sw: the new state survives a restart" test "$(sw_on "$sw" && echo on || echo off)" = "$other"
    ui tap "$sw" >/dev/null; sleep 1
    check "$sw: a second tap flips it back" test "$(sw_on "$sw" && echo on || echo off)" = "$was"
done

# --- dialogs that are closed without a choice
row "$ENCODING"; enc_before=$(summary_of "$ENCODING")
ui tap "$ENCODING" >/dev/null
check "the encoding row opens a list" ui see alertTitle
back
check "Back closes the encoding list" ui waitgone alertTitle 5
check "the encoding is as before ($enc_before)" test "$(summary_of "$ENCODING")" = "$enc_before"
row "$DEFAULT_DIR"; dir_before=$(summary_of "$DEFAULT_DIR")
ui tap "$DEFAULT_DIR" >/dev/null
check "the default-folder row opens the folder picker" eventually 6 on filelist.FileListActivity
guard
back
check "Back from the picker returns to the settings" eventually 6 on settings.SettingsActivity
row "$DEFAULT_DIR"
check "the default folder is as before ($dir_before)" test "$(summary_of "$DEFAULT_DIR")" = "$dir_before"
row "$ROOT"; root_before=$(summary_of "$ROOT")
ui tap "$ROOT" >/dev/null; sleep 1
for opt in "${ROOT_OPTS[@]}"; do
    check "the root menu offers ${opt%%|*}" ui see "$opt"
done
back
check "Back closes the root menu" eventually 5 not ui has "${ROOT_OPTS[0]}"
check "the root mode is as before ($root_before)" test "$(summary_of "$ROOT")" = "$root_before"

# --- Show home screen at startup: the effect on the next start
check_or_abort "Show home screen is on for the test" eval 'sw_set "$HOME_ROW" on; sw_on "$HOME_ROW"'
sw_set "$HOME_ROW" off
check "the switch is off" not sw_on "$HOME_ROW"
a shell am force-stop "$PKG"
a shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10208000 -n "$PKG/$HOME_ACTIVITY" >/dev/null 2>&1
check "with the switch off the app starts in the file list" eventually 8 on filelist.FileListActivity
guard
open_page
sw_set "$HOME_ROW" on
check "the switch is on again" sw_on "$HOME_ROW"
a shell am force-stop "$PKG"
a shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10208000 -n "$PKG/$HOME_ACTIVITY" >/dev/null 2>&1
check "with the switch on the app starts on the home screen" eventually 8 on home.HomeActivity
guard
finish
