#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# --write: global default, one-folder override, persistence, rename and the /storage prune window; resets colours and removes its own folders.
. "$(dirname "$0")/lib.sh" "$@"
export E2E_FAST=0
DIR=/sdcard/ordo-e2e-foldercolor
SETTINGS=me.zhanghai.android.files.settings.SettingsActivity
TITLE="Ordnerfarbe|Folder colour"
BLUE="Ordnerfarbe: Blau|Folder colour: Blue"
RED="Ordnerfarbe: Rot|Folder colour: Red"
THEME="Ordnerfarbe: Designfarbe|Folder colour: Theme colour"
DEFAULT="Ordnerfarbe: Standard|Folder colour: Default"
created=0
changed=0
vol_id=
vol_uuid=
card=

open_list() {
    a shell am start -W -a android.intent.action.VIEW -d "file://$DIR" -t inode/directory \
        -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" >/dev/null
    ui see b nameText
}
open_storage() {
    a shell am start -W -a android.intent.action.VIEW -d "file:///storage" -t inode/directory \
        -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" >/dev/null
    ui see nameText
}
open_card() {
    a shell am start -W -a android.intent.action.VIEW -d "file:///storage/$vol_uuid" -t inode/directory \
        -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" >/dev/null
    scroll_to ordo-e2e-foldercolor-card
}
# Colour one folder on a mounted public card and eject it. The caller then lists /storage and waits out the prune.
# No card, or an unmount the shell refuses: skip, and say how to do the same steps by hand.
prepare_absent_volume() {
    local line gone _
    # Ejecting a card disturbs everything else on a farm device: only on request.
    [ "${E2E_EJECT_CARD:-0}" = 1 ] || { echo "SKIP absent volume (set E2E_EJECT_CARD=1 to let the test eject the card)"; return 0; }
    line=$(a shell sm list-volumes public 2>/dev/null | tr -d '\r' |
        awk '$2 == "mounted" && $3 ~ /^[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}$/ { print $1, $3; exit }')
    if [ -z "$line" ]; then
        echo "SKIP absent volume (no mounted public card). By hand: colour a folder on the card, eject it, open /storage, wait 30 seconds, insert the card; the colour is still there."
        return 0
    fi
    read -r vol_id vol_uuid <<<"$line"
    card=/storage/$vol_uuid/ordo-e2e-foldercolor-card
    if a shell "test -e '$card'"; then
        echo "SKIP absent volume ($card already exists)"
        vol_id=; vol_uuid=; card=
        return 0
    fi
    if ! a shell "mkdir -p '$card'"; then
        echo "SKIP absent volume (cannot create $card)"
        vol_id=; vol_uuid=; card=
        return 0
    fi
    if ! open_card >/dev/null 2>&1 || ! folder_menu ordo-e2e-foldercolor-card >/dev/null 2>&1 || ! ui tap "$RED" >/dev/null 2>&1; then
        echo "SKIP absent volume (card folder could not be coloured)"
        a shell "rm -rf '$card'" >/dev/null 2>&1 || true
        vol_id=; vol_uuid=; card=
        return 0
    fi
    check "card folder reports red before eject" row_color ordo-e2e-foldercolor-card Rot Red
    if ! a shell sm unmount "$vol_id" >/dev/null 2>&1; then
        echo "SKIP eject (sm unmount refused). By hand: colour a folder on the card, eject it, open /storage, wait 30 seconds, insert the card; the colour is still there."
        a shell "rm -rf '$card'" >/dev/null 2>&1 || true
        vol_id=; vol_uuid=; card=
        return 0
    fi
    gone=0
    for _ in $(seq 1 15); do a shell "test ! -d '/storage/$vol_uuid'" && gone=1 && break; sleep 1; done
    if [ "$gone" != 1 ]; then
        echo "SKIP eject (volume stayed mounted). By hand: colour a folder on the card, eject it, open /storage, wait 30 seconds, insert the card; the colour is still there."
        a shell "rm -rf '$card'" >/dev/null 2>&1 || true
        vol_id=; vol_uuid=; card=
    fi
}
open_appearance() {
    a shell am start -W -n "$PKG/$SETTINGS" >/dev/null
    ui tap "Aussehen|Appearance" >/dev/null || return 1
    scroll_to "$TITLE"
}
choose_global() {
    scroll_to "$1" && ui tap "$1" >/dev/null && ui checked "$1"
}
folder_menu() {
    ui longtap "$1" nameText >/dev/null || return 1
    ui tap selectionMoreButton >/dev/null || return 1
    more_entry "$TITLE" && ui tap "$TITLE" >/dev/null || return 1
    ui see "$DEFAULT"
}
row_color() { ui see "$1, Ordnerfarbe: $2|$1, Folder colour: $3" nameText; }
cleanup() {
    if [ -n "$vol_id" ]; then
        a shell sm mount "$vol_id" >/dev/null 2>&1 || true
        local _
        for _ in $(seq 1 15); do
            [ -z "$vol_uuid" ] || a shell "test -d '/storage/$vol_uuid'" && break
            sleep 1
        done
    fi
    if [ -n "$card" ]; then a shell "rm -rf '$card'" >/dev/null 2>&1 || true; fi
    vol_id=
    card=
    # Only the directory this run created; refuse to remove someone else's pre-existing folder.
    if [ "$created" = 1 ]; then
        open_list >/dev/null 2>&1
        for name in renamed-a a b; do
            if ui has "$name" nameText; then
                folder_menu "$name" >/dev/null 2>&1 && ui tap "$DEFAULT" >/dev/null 2>&1
            fi
        done
        a shell "rm -rf '$DIR'"
    fi
    if [ "$changed" = 1 ]; then
        open_appearance >/dev/null 2>&1 && choose_global "$THEME" >/dev/null 2>&1
    fi
}
trap cleanup EXIT

if a shell "test -e '$DIR'"; then echo "ABORT: $DIR already exists"; exit 2; fi
a shell "mkdir -p '$DIR/a' '$DIR/b'" || exit 1
created=1
launch
check_or_abort "test folder opens" open_list
check_or_abort "appearance opens with folder colour" open_appearance
changed=1
check_or_abort "global blue is checked" choose_global "$BLUE"
back; back
check_or_abort "back returns to the folder list" ui see b nameText
check "a immediately uses global blue" row_color a Blau Blue
check "b immediately uses global blue" row_color b Blau Blue
check_or_abort "folder colour survives reopening settings" open_appearance
scroll_to "$BLUE"
check "global blue remains checked" ui checked "$BLUE"
back; back
check_or_abort "a has the colour action" folder_menu a
check "a starts with Default selected" ui checked "$DEFAULT"
check_or_abort "red swatch is reachable" ui tap "$RED"
check "a reports its own red" row_color a Rot Red
check "b keeps global blue" row_color b Blau Blue
check_or_abort "reopening a's picker works" folder_menu a
check "a's red is selected" ui checked "$RED"
back; back # cancel picker, then clear the selection

ui longtap a nameText >/dev/null
ui tap selectionMoreButton >/dev/null
check_or_abort "rename is reachable" more_entry "Umbenennen|Rename"
ui tap "Umbenennen|Rename" >/dev/null
check_or_abort "Ordo rename dialog opened" ui see nameEdit
# The existing rename dialog selects the complete folder name.
a shell input text renamed-a
# In landscape on a phone the keyboard lies over the dialog's buttons: the tap on OK typed a letter instead (A15).
a shell dumpsys input_method | grep -q "mInputShown=true" && a shell input keyevent 111; sleep 0.5
ui tap button1 >/dev/null
check_or_abort "renamed folder appears" ui see renamed-a nameText
check "red follows the rename" row_color renamed-a Rot Red
check "b is still blue" row_color b Blau Blue

# A cold start also proves persistence rather than only an in-memory update.
launch
check_or_abort "folder list reopens after process restart" open_list
check "own red survives process restart" row_color renamed-a Rot Red
check "default blue survives process restart" row_color b Blau Blue
# Listing /storage must not drop a colour. With a public card, the volume is out for this whole window.
prepare_absent_volume
if open_storage; then
    # deliberate: FolderColors.prune runs 30s after this listing; a shorter wait would finish before it can delete anything
    sleep 35
    check_or_abort "test folder reopens after the prune window" open_list
    check "red survives listing /storage" row_color renamed-a Rot Red
else
    # A phone without root cannot list /storage (A15: "Root isn't available"): nothing is listed, nothing is pruned.
    echo "SKIP listing /storage (this device cannot read it)"
    check_or_abort "test folder reopens" open_list
fi
if [ -n "$vol_id" ]; then
    if a shell sm mount "$vol_id" >/dev/null 2>&1; then
        back_ok=0
        for _ in $(seq 1 20); do a shell "test -d '/storage/$vol_uuid'" && back_ok=1 && break; sleep 1; done
        if [ "$back_ok" != 1 ]; then
            fail "card came back mounted"
        elif ! open_card >/dev/null 2>&1; then
            fail "card folder reopens after mount"
        else
            check "red on the card survives eject and a listing of /storage" row_color ordo-e2e-foldercolor-card Rot Red
        fi
        # Still unmounted: leave vol_id so the exit trap mounts the card again.
        if [ "$back_ok" = 1 ]; then
            a shell "rm -rf '$card'" >/dev/null 2>&1 || true
            vol_id=
            card=
        fi
    else
        fail "card remount"
    fi
fi
check_or_abort "renamed folder can be reset" folder_menu renamed-a
ui tap "$DEFAULT" >/dev/null
check "reset folder follows global blue" row_color renamed-a Blau Blue
check_or_abort "global setting can be reset" open_appearance
check "theme colour is checked again" choose_global "$THEME"
back; back
check "reset folder reports theme colour" row_color renamed-a Designfarbe "Theme colour"
check "b reports theme colour" row_color b Designfarbe "Theme colour"
cleanup
created=0
changed=0
trap - EXIT
finish
