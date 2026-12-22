#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=900
# --write: the rows of the settings pages that no other suite presses, each value put back at the end.
# Appearance: "Black night mode" and "File list animation" flip, survive a restart and are flipped back; "Language"
# opens its list and Back changes nothing. Storage & folders: "Storage" opens the storage list, "Standard folders" opens
# its list, "Bookmark folders" opens its list, Back returns each time. Ordo Music (reached through the music app's side menu)
# Settings: "Colours from the cover" flips and its summary changes with it, "Visual effects" offers its three levels
# (each shows in the summary, one survives a restart), "Additional music folders" opens its dialog and OK closes it
# without a change, "Ordo Music's icon colour" opens the Built-in apps page. No file is touched.
. "$(dirname "$0")/lib.sh" "$@"
export E2E_FAST=0

SETTINGS=me.zhanghai.android.files.settings.SettingsActivity
APPEARANCE="Aussehen|Appearance"
STORAGE_PAGE="Speicher & Ordner|Storage & folders"
BLACK="Schwarzer Nachtmodus|Black night mode"
ANIM="Dateiliste animieren|File list animation"
LANGUAGE="Sprache|Language"
STORAGES="Speicher|Storage"
STANDARD="Standardordner|Standard folders"
BOOKMARKS="Lesezeichenordner|Bookmark folders"
COVER="Farben aus dem Cover|Colours from the cover"
COVER_ON="Player und Mini-Player nehmen die Farbe des laufenden Covers an|The player and mini player take the colour of the cover that plays"
COVER_OFF="Der Player nutzt die unten gewählte Akzentfarbe|The player uses the accent colour chosen below"
EFFECTS="Visuelle Effekte|Visual effects"
EFFECT_OPTS=("Maximal (etwas mehr Akku)|Maximal (a little more battery)" "Ausgewogen|Balanced" "Sparsam (schont den Akku)|Saver (easy on the battery)")
MUSIC_FOLDERS="Zusätzliche Musikordner|Additional music folders"
MUSIC_FOLDERS_ADD="Ordner hinzufügen|ORDNER HINZUFÜGEN|Add folder|ADD FOLDER"
ICON_COLORS="Icon-Farbe von Ordo Musik|Ordo Music’s icon colour"
BUILT_IN="Eingebaute Apps|Built-in apps"
black0=; anim0=; cover0=; effects0=

not() { ! "$@"; }
summary_of() {
    ui texts | awk -F'|' -v want="$1" 'BEGIN { n = split(want, w, "\\|") }
        $2 ~ /title$/ { found = 0; for (i = 1; i <= n; i++) if ($1 == w[i]) found = 1; next }
        found && $2 ~ /summary$/ { print $1; exit }'
}
# The page keeps its scroll position between steps: look downwards, then back up from where it stands.
row() {
    local i
    scroll_to "$1" 8 >/dev/null && return 0
    for i in 1 2 3 4 5 6 7 8; do scroll_in down || break; done
    scroll_to "$1" 8 >/dev/null
}
sw_on() { row "$1" && ui checked "$1"; }
sw_set() {
    local is=off
    sw_on "$1" && is=on
    [ "$is" = "$2" ] || { ui tap "$1" >/dev/null; sleep 1; }
}
open_overview() {
    a shell am force-stop "$PKG"
    a shell am start -W -n "$PKG/$SETTINGS" >/dev/null
    sleep 2; guard
    ui wait "$APPEARANCE" 8 >/dev/null
}
open_page() { open_overview && row "$1" && ui tap "$1" >/dev/null && ui wait "$2" 8 >/dev/null; guard; }
# open_music: the Ordo Music settings, through the music app's side menu (it has no row in the overview).
open_music() {
    a shell am force-stop "$PKG"
    a shell am start -W -n "$PKG/me.zhanghai.android.files.viewer.audio.MusicLauncherActivity" >/dev/null
    sleep 2; guard
    ui wait "Navigationsmenü öffnen|Open navigation drawer" 8 >/dev/null || return 1
    # A tablet keeps the menu open beside the library (persistent drawer): there the button would close it.
    ui has "Einstellungen|Settings" titleText || { ui tap "Navigationsmenü öffnen|Open navigation drawer" >/dev/null; sleep 1; }
    scroll_to "Einstellungen|Settings" 6 titleText >/dev/null && ui tap "Einstellungen|Settings" titleText >/dev/null || return 1
    ui wait "$COVER" 8 >/dev/null
    guard
}
# flip TITLE: the switch flips with a tap, survives a restart (reopened with $3 = a command), flips back.
flip() {
    local title=$1 reopen=$2 was=off other=on
    sw_on "$title" && was=on
    [ "$was" = on ] && other=off
    ui tap "$title" >/dev/null; sleep 1
    check "$title: a tap flips it" test "$(sw_on "$title" && echo on || echo off)" = "$other"
    "$reopen"
    check "$title: the new state survives a restart" test "$(sw_on "$title" && echo on || echo off)" = "$other"
    ui tap "$title" >/dev/null; sleep 1
    check "$title: a second tap flips it back" test "$(sw_on "$title" && echo on || echo off)" = "$was"
}
reopen_appearance() { open_page "$APPEARANCE" "$BLACK"; }
reopen_music() { open_music; }
restore() {
    [ -n "$black0" ] && { reopen_appearance; sw_set "$BLACK" "$black0"; [ -n "$anim0" ] && sw_set "$ANIM" "$anim0"; }
    if [ -n "$cover0" ]; then
        reopen_music; sw_set "$COVER" "$cover0"
        if [ -n "$effects0" ]; then
            row "$EFFECTS" && ui tap "$EFFECTS" >/dev/null; sleep 1; ui tap "$effects0" >/dev/null; sleep 1
        fi
    fi
}
trap 'restore; a shell am force-stop "$PKG"' EXIT

launch
# --- Appearance
check_or_abort "Appearance opens" open_page "$APPEARANCE" "$BLACK"
black0=off; sw_on "$BLACK" && black0=on
anim0=off; sw_on "$ANIM" && anim0=on
flip "$BLACK" reopen_appearance
flip "$ANIM" reopen_appearance
lang_before=$(summary_of "$LANGUAGE")
row "$LANGUAGE" && ui tap "$LANGUAGE" >/dev/null
sleep 1.5
if [ "$(a shell getprop ro.build.version.sdk | tr -d '\r')" -ge 33 ]; then
    # Android 13+: the row opens the system's per-app language page. Only that is asserted, then straight back.
    check "the language row leaves Ordo for the system's language page" not on settings.SettingsActivity
    back
    check "Back returns to Ordo's settings" eventually 6 on settings.SettingsActivity
else
    check "the language row opens a list" ui see "alertTitle|choice_root"
    back
    check "Back closes the language list" ui waitgone "alertTitle|choice_root" 5
fi
check "the language is as before ($lang_before)" test "$(summary_of "$LANGUAGE")" = "$lang_before"
guard

# --- Storage & folders
check_or_abort "Storage & folders opens" open_page "$STORAGE_PAGE" "$BOOKMARKS"
row "$STORAGES"; ui tap "$STORAGES" >/dev/null
check "the storage row opens the storage list" eventually 6 on storage.StorageListActivity
guard; back
check "Back returns to the page" eventually 6 on settings.SettingsActivity
row "$STANDARD"; ui tap "$STANDARD" >/dev/null
check "the standard-folders row opens its list" eventually 6 on settings.StandardDirectoryListActivity
guard; back
check "Back returns to the page" eventually 6 on settings.SettingsActivity
row "$BOOKMARKS"; ui tap "$BOOKMARKS" >/dev/null
check "the bookmark row opens its list" eventually 6 on settings.BookmarkDirectoryListActivity
guard; back
check "Back returns to the page" eventually 6 on settings.SettingsActivity

# --- Ordo Music
check_or_abort "the Ordo Music page opens through the search" open_music
cover0=off; sw_on "$COVER" && cover0=on
effects0=$(summary_of "$EFFECTS")
check "the effects row shows a level" test -n "$effects0"
check "the cover-colours summary matches its state" ui summary "$COVER" "$([ "$cover0" = on ] && echo "$COVER_ON" || echo "$COVER_OFF")"
flip "$COVER" reopen_music
check "the cover-colours summary follows the switch" ui summary "$COVER" "$([ "$cover0" = on ] && echo "$COVER_ON" || echo "$COVER_OFF")"
for opt in "${EFFECT_OPTS[@]}"; do
    row "$EFFECTS"; ui tap "$EFFECTS" >/dev/null; ui wait "$opt" 5 >/dev/null
    check "effects: ${opt%%|*} is offered" ui has "$opt"
    ui tap "$opt" >/dev/null; sleep 1
    check "effects: the summary shows ${opt%%|*}" ui summary "$EFFECTS" "$opt"
done
reopen_music
check "effects: the last level survives a restart" ui summary "$EFFECTS" "${EFFECT_OPTS[2]}"
row "$MUSIC_FOLDERS"; folders_before=$(summary_of "$MUSIC_FOLDERS")
ui tap "$MUSIC_FOLDERS" >/dev/null
check "the music-folders row opens its dialog" ui see "$MUSIC_FOLDERS_ADD"
ui tap "OK" >/dev/null
check "OK closes the dialog" ui waitgone "$MUSIC_FOLDERS_ADD" 5
check "the music folders are as before" test "$(summary_of "$MUSIC_FOLDERS")" = "$folders_before"
row "$ICON_COLORS"; ui tap "$ICON_COLORS" >/dev/null
check "the icon-colour row opens the Built-in apps page" eventually 6 eval 'on settings.SettingsActivity && ui has "$BUILT_IN"'
back
check "Back returns to the Ordo Music page (its scroll position is kept)" eventually 6 row "$COVER"
finish
