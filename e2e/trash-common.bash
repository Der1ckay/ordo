# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# Shared by the trash suites (trash-empty, trash-retention, delete-permanent-list). Source it after lib.sh. Not a suite.
# The trash is global: "Empty trash" and the retention purge act on every entry of the device, not only the test's own.
# So a suite that needs either first moves the entries of other days aside (hold_foreign_trash), makes its own
# entries as plain files, and in its EXIT trap removes its own and puts the others back (restore_foreign_trash).
# Entries are made on disk exactly as the app writes them (info/<id>.info with path and deletedAt, files/<id>), which
# is what the app reads; the app judges age by "deletedAt" in the info file, never by a file's time (Trash.isExpired).
TRASH=/storage/emulated/0/.OrdoTrash
HOLD_NAME=ordo-e2e-trashhold
TRASH_ROOTS='/storage/emulated/0 /storage/[0-9A-Fa-f]*-*'
SETTINGS=me.zhanghai.android.files.settings.SettingsActivity
T_ENABLED="Gelöschtes in den Papierkorb|Move deleted files to trash"
T_OFFER="„Endgültig löschen“ anbieten|Offer “Delete permanently”"
T_RETENTION="Papierkorb automatisch leeren|Empty trash automatically"
R7="Nach 7 Tagen|After 7 days"
R30="Nach 30 Tagen|After 30 days"
R90="Nach 90 Tagen|After 90 days"
R0="Nie|Never"
CANCEL="Abbrechen|Cancel"
OVERFLOW="Weitere Optionen|More options"

# Every entry of every volume out of the trash folder, into <volume>/ordo-e2e-trashhold. False when one stays.
hold_foreign_trash() {
    restore_foreign_trash || return 1
    a shell "for r in $TRASH_ROOTS; do
        t=\$r/.OrdoTrash; h=\$r/$HOLD_NAME
        [ -d \$t/info ] || [ -d \$t/files ] || continue
        mkdir -p \$h || exit 1
        for d in info files; do [ -d \$t/\$d ] && { mv \$t/\$d \$h/\$d || exit 1; }; done
    done"
}
# Puts the held entries back; merges when the app has made new ones meanwhile. Idempotent: also heals a killed run.
restore_foreign_trash() {
    a shell "for r in $TRASH_ROOTS; do
        t=\$r/.OrdoTrash; h=\$r/$HOLD_NAME
        [ -d \$h ] || continue
        for d in info files; do
            [ -d \$h/\$d ] || continue
            mkdir -p \$t/\$d
            if rmdir \$t/\$d 2>/dev/null; then mv \$h/\$d \$t/\$d
            else find \$h/\$d -mindepth 1 -maxdepth 1 -exec mv {} \$t/\$d/ \\; ; rmdir \$h/\$d; fi
        done
        rmdir \$h
        [ ! -e \$h ] || exit 1
    done"
}
held_count() { a shell "ls -A /storage/emulated/0/$HOLD_NAME/info 2>/dev/null | wc -l" | tr -d '\r '; }

# mk_entry REL NAME AGE_SECONDS [dir]: one trash entry whose original path is /storage/emulated/0/REL/NAME; prints its id.
# A "dir" entry is a folder with two files, one in a sub folder.
mk_entry() {
    local rel=$1 name=$2 age=$3 kind=${4:-file} now id
    now=$(a shell date +%s | tr -d '\r')
    id="$(((now - age) * 1000))-e2e$(printf %s "$name" | md5sum | cut -c1-8)"
    a shell "mkdir -p $TRASH/info $TRASH/files; [ -e $TRASH/.nomedia ] || touch $TRASH/.nomedia"
    if [ "$kind" = dir ]; then
        a shell "mkdir -p $TRASH/files/$id/sub && echo top > $TRASH/files/$id/top.txt && echo inner > $TRASH/files/$id/sub/inner.bin"
    else
        a shell "echo ordo-e2e-trash $name > $TRASH/files/$id"
    fi
    a shell "printf 'path=/storage/emulated/0/%s/%s\\ndeletedAt=%s\\n' '$rel' '$name' '$(((now - age) * 1000))' > $TRASH/info/$id.info"
    echo "$id"
}
entry_alive() { a shell "[ -e $TRASH/files/$1 ] && [ -f $TRASH/info/$1.info ]"; }
# Neither the file nor its info is left: a half-deleted entry is not "gone".
entry_gone() { a shell "[ ! -e $TRASH/files/$1 ] && [ ! -e $TRASH/info/$1.info ]"; }
entries_alive() { local id; for id in "$@"; do entry_alive "$id" || return 1; done; }
entries_gone() { local id; for id in "$@"; do entry_gone "$id" || return 1; done; }
# Nothing but the (held-aside) others was in the trash, so with the own entries gone both folders are empty.
trash_is_empty() { a shell "[ -z \"\$(ls -A $TRASH/info 2>/dev/null)\" ] && [ -z \"\$(ls -A $TRASH/files 2>/dev/null)\" ]"; }

open_trash() {
    ui tap menuButton >/dev/null 2>&1; sleep 1
    local _
    for _ in 1 2 3 4 5 6 7 8; do
        ui has "Papierkorb|Trash" titleText && break
        scroll_in up titleText || break
    done
    ui tap "Papierkorb|Trash" titleText >/dev/null
    wait_on trash.TrashActivity 6
}
# The text of the dialog in front ("message" is the dialog's own text view).
dialog_message() { ui texts | awk -F'|' '$2 == "message" { print $1; exit }'; }
no_dialog() { ! ui has button1; }

# Rotation: put back by restore_rotation, which every suite's EXIT trap calls.
OLD_ROT=$(a shell settings get system user_rotation | tr -d '\r')
OLD_AUTO=$(a shell settings get system accelerometer_rotation | tr -d '\r')
restore_rotation() {
    a shell settings put system user_rotation "${OLD_ROT:-0}" >/dev/null 2>&1
    a shell settings put system accelerometer_rotation "${OLD_AUTO:-1}" >/dev/null 2>&1
}
rotate_away() {
    local other=1; [ "${OLD_ROT:-0}" = 1 ] && other=0
    a shell settings put system accelerometer_rotation 0
    a shell settings put system user_rotation "$other"
    sleep 2 # deliberate: the rotation and the recreated screen are the thing under test
}
rotate_back() { restore_rotation; sleep 2; }

# double_tap TARGET [ID]: two taps on the same spot at once, as a careless thumb does.
double_tap() {
    local x1 y1 x2 y2
    read -r x1 y1 x2 y2 < <(ui bounds "$@" | head -1)
    [ -n "${y2:-}" ] || return 1
    a shell "input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2)) & input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2)); wait"
}

open_trash_settings() {
    a shell am start -W -n "$PKG/$SETTINGS" >/dev/null; sleep 1
    scroll_to "Papierkorb|Trash" && ui tap "Papierkorb|Trash" >/dev/null; sleep 1
    ui has "$T_ENABLED"
}
# set_trash_switch TITLE on|off: taps only when the switch is in the other state; true when it ends as asked.
set_trash_switch() {
    open_trash_settings || return 1
    if ui checked "$1"; then [ "$2" = on ] || ui tap "$1" >/dev/null
    else [ "$2" = off ] || ui tap "$1" >/dev/null; fi
    sleep 1
    if [ "$2" = on ]; then ui checked "$1"; else ! ui checked "$1"; fi
}
# set_retention LABEL: the visual choice of "Empty trash automatically".
set_retention() {
    open_trash_settings || return 1
    ui tap "$T_RETENTION" >/dev/null
    ui wait choice_root 6 >/dev/null || return 1
    scroll_choice "$1" || { back; return 1; }
    ui tap "$1" choice_root >/dev/null 2>&1 || ui tap "$1" choice_label >/dev/null || { back; return 1; }
    ui waitgone choice_root 8 >/dev/null || return 1
    ui summary "$T_RETENTION" "$1"
}
# The label that the retention row shows now (settings page open), or nothing.
current_retention() {
    local r
    for r in "$R7" "$R30" "$R90" "$R0"; do
        ui summary "$T_RETENTION" "$r" && { echo "$r"; return 0; }
    done
    return 1
}
