#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# --write: Settings › Trash › "Offer “Delete permanently”" (issue #245). Creates /storage/emulated/0/ordo-e2e-offer
# with one text file and one picture. With the switch off, the delete question of the file list and of the image
# viewer shows "Move to trash" and no "Delete permanently"; with it on again (the default) the file list shows both.
# No question is ever answered: each is closed with Back, and both files must still be there at the end. Leaves the
# switch on and removes the folder.
. "$(dirname "$0")/lib.sh" "$@"
REL=ordo-e2e-offer
DIR=/storage/emulated/0/$REL
SETTINGS=me.zhanghai.android.files.settings.SettingsActivity
VIEWER=me.zhanghai.android.files.viewer.image.ImageViewerActivity
OFFER="„Endgültig löschen“ anbieten|Offer “Delete permanently”"
TRASH="In den Papierkorb|Move to trash"
PERMANENT="Endgültig löschen|Delete permanently"
PNG=$(mktemp)
no_permanent() { ! ui has "$PERMANENT"; }
# set_offer on|off: opens Settings › Trash and taps the switch only if it is in the other state.
set_offer() {
    a shell am start -W -n "$PKG/$SETTINGS" >/dev/null; sleep 1
    scroll_to "Papierkorb|Trash" && ui tap "Papierkorb|Trash" >/dev/null; sleep 1
    ui has "$OFFER" || return 1
    if ui checked "$OFFER"; then [ "$1" = on ] || ui tap "$OFFER" >/dev/null
    else [ "$1" = off ] || ui tap "$OFFER" >/dev/null; fi
    sleep 1
    if [ "$1" = on ]; then ui checked "$OFFER"; else ! ui checked "$OFFER"; fi
}
open_folder_question() {
    a shell am start -W -a android.intent.action.VIEW -d "file://$DIR" -t inode/directory \
        -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" >/dev/null
    ui wait a.txt 8 >/dev/null || return 1
    ui longtap a.txt >/dev/null; sleep 1
    ui tap selectionDeleteButton >/dev/null; sleep 1
    ui has "$TRASH" button1
}
trap 'set_offer on >/dev/null 2>&1; a shell "rm -rf $DIR"; rm -f "$PNG"' EXIT

a shell "rm -rf $DIR; mkdir -p $DIR && echo ordo-e2e-offer > $DIR/a.txt"
printf '%s' 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==' \
    | base64 -d > "$PNG"
a push "$PNG" "$DIR/a.png" >/dev/null
launch
check_or_abort "the switch is in the trash settings and turns off" set_offer off; guard

check_or_abort "off: the file list asks to move to the trash" open_folder_question; guard
check "off: the file list offers no permanent delete" no_permanent
back; back

a shell am force-stop "$PKG"
a shell am start -W -a android.intent.action.VIEW -d "file://$DIR/a.png" -t image/png -n "$PKG/$VIEWER" >/dev/null
sleep 2; guard
check_or_abort "the picture opens" ui wait a.png 8
ui tap "Weitere Optionen|More options" >/dev/null; sleep 1
ui tap "Löschen|Delete" >/dev/null; sleep 1
check "off: the image viewer asks to move to the trash" ui has "$TRASH" button1
check "off: the image viewer offers no permanent delete" no_permanent
back; back

launch
check_or_abort "the switch turns on again" set_offer on; guard
check_or_abort "on: the file list asks to move to the trash" open_folder_question; guard
check "on: the file list offers the permanent delete beside it" ui has "$PERMANENT" button3
back; back

check "no question was answered: both files are still there" a shell "[ -f $DIR/a.txt ] && [ -f $DIR/a.png ]"
finish
