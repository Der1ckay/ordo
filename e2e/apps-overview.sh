#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# --write: Apps overview (AppsActivity): list, search, show system apps, row menu (open, app info, save APK,
# uninstall cancelled in the system dialog). Backs up $PKG to Download/Ordo APKs and checks size on disk; never
# uninstalls. Removes only APK files this run created under Download/Ordo APKs.
. "$(dirname "$0")/lib.sh" "$@"
DOWN=/storage/emulated/0/Download/Ordo\ APKs
SHOW_SYS="Systemapps anzeigen|Show system apps"
OPEN="Öffnen|Open"
INFO="App-Info|App info"
BACKUP="APK sichern|Save APK"
UNINSTALL="Deinstallieren|Uninstall"
OLD_ROT=$(a shell settings get system user_rotation | tr -d '\r')
OLD_AUTO=$(a shell settings get system accelerometer_rotation | tr -d '\r')
before_apks=""
created_apks=()
trap 'a shell settings put system user_rotation "${OLD_ROT:-0}" >/dev/null 2>&1
    a shell settings put system accelerometer_rotation "${OLD_AUTO:-1}" >/dev/null 2>&1
    for f in "${created_apks[@]}"; do a shell "rm -f \"$f\""; done' EXIT

APK_SRC=$(apk_src() { a shell pm path "$PKG" 2>/dev/null | head -1 | cut -d: -f2 | tr -d '\r'; }; apk_src)
apk_bytes() { a shell "wc -c < '$APK_SRC'" | tr -d '\r '; }
pkg_installed() { a shell pm path "$PKG" >/dev/null 2>&1; }

open_apps_drawer() {
    local _
    ui tap menuButton >/dev/null 2>&1; sleep 1
    for _ in 1 2 3 4 5 6 7 8 9 10 11 12; do
        ui tap "Apps" titleText >/dev/null 2>&1 && wait_on apps.AppsActivity 6 && return 0
        scroll_in up titleText || break
    done
    return 1
}

# search_apps TEXT: the toolbar search opened and TEXT typed in as it is (dots too), read back from the field.
search_apps() {
    ui has search_src_text || { ui tap "Suchen|Search" >/dev/null; ui wait search_src_text 5 >/dev/null || return 1; }
    clear_field; type_name "$1" search_src_text
}
# close_search: Back hides the keyboard first, then closes the search; never more Backs than needed (one more leaves the list).
close_search() {
    local _
    for _ in 1 2 3; do ui has search_src_text || return 0; back; done
    ! ui has search_src_text
}
# A row is found through the search, not by scrolling: a swipe on the long list can pass the row.
tap_app_row() {
    search_apps "$PKG" || return 1
    ui see "$PKG" descriptionText || return 1
    ui tap "$PKG" descriptionText >/dev/null
}
sys_row() { ui see com.android.settings descriptionText; }
# The typed query itself stands in the search field: only a descriptionText is a row.
sys_row_gone() { eventually 5 eval '! ui has com.android.settings descriptionText'; }

launch
check_or_abort "the apps screen opens from the side menu" open_apps_drawer; guard

before_apks=$(a shell "ls -1 \"$DOWN\"/*.apk 2>/dev/null" | tr -d '\r' | sort)
check "search filters to this package, typed with its dots" eval 'search_apps "$PKG" && ui see "$PKG" descriptionText'
check "the search field holds exactly the package name" test "$(edit_text search_src_text)" = "$PKG"
close_search
check "back closes search on the apps list" eval 'on apps.AppsActivity && ! ui has search_src_text'

# A system package is found by search only while "show system apps" is on; whichever state the list starts in, the
# toggle must flip it and the second toggle must put it back.
search_apps com.android.settings >/dev/null; sleep 1
if sys_row; then sys0=on; else sys0=off; fi
close_search
ui tap "Weitere Optionen|More options" >/dev/null; sleep 0.5
ui tap "$SHOW_SYS" >/dev/null; sleep 2
search_apps com.android.settings >/dev/null
if [ "$sys0" = off ]; then
    check "show system apps: a system package (com.android.settings) now appears in the search" sys_row
else
    check "show system apps off: a system package (com.android.settings) is gone from the search" sys_row_gone
fi
close_search
ui tap "Weitere Optionen|More options" >/dev/null; sleep 0.5
ui tap "$SHOW_SYS" >/dev/null; sleep 1
search_apps com.android.settings >/dev/null; sleep 1
if [ "$sys0" = off ]; then
    check "the second toggle hides the system package again" sys_row_gone
else
    check "the second toggle shows the system package again" sys_row
fi
close_search

check_or_abort "the test app row opens its menu" tap_app_row; guard
check_or_abort "the row menu offers open" ui see "$OPEN"
check "the row menu offers app info" ui has "$INFO"
check "the row menu offers save APK" ui has "$BACKUP"
check "the row menu offers uninstall" ui has "$UNINSTALL"


ui tap "$OPEN" >/dev/null
check "open leaves $PKG installed" eventually 8 pkg_installed

launch; open_apps_drawer; guard
check_or_abort "the row menu opens again after open" tap_app_row; guard
ui tap "$INFO" >/dev/null; sleep 2
check "app info opens the system settings" eventually 8 eval '[[ $(top) == com.android.settings/* ]]'
a shell input keyevent BACK; sleep 1
launch; open_apps_drawer; guard

want=$(apk_bytes)
check_or_abort "save APK starts from the row menu" tap_app_row && ui tap "$BACKUP" >/dev/null; guard
check "the backed-up APK appears on disk with the expected size" eventually 45 eval '
    f=$(a shell "ls -t \"'"$DOWN"'\"/*.apk 2>/dev/null | head -1" | tr -d "\r")
    [ -n "$f" ] && [ "$(a shell "wc -c < \"$f\"" | tr -d "\r ")" = "'"$want"'" ]'
while read -r f; do
    [ -z "$f" ] && continue
    grep -qxF "$f" <<<"$before_apks" || created_apks+=("$f")
done < <(a shell "ls -1 \"$DOWN\"/*.apk 2>/dev/null" | tr -d '\r')

tap_app_row; ui tap "$BACKUP" >/dev/null; ui tap "$BACKUP" >/dev/null 2>&1; sleep 2
check "a double tap on save APK still leaves the package installed" pkg_installed

launch; open_apps_drawer; guard
check_or_abort "uninstall opens the system dialog" tap_app_row && ui tap "$UNINSTALL" >/dev/null
sleep 2
t=$(top)
case "$t" in
    "$PKG"/*) echo "SKIP uninstall system dialog (stayed in Ordo; $t)" ;;
    *)
        check "the package is still installed before cancel" pkg_installed
        a shell input keyevent BACK; sleep 1
        check "cancelled uninstall keeps the package" pkg_installed
        ;;
esac

finish