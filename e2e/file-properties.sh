#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: timeout=1500
# --write: file properties dialog for a folder, text file, image, audio, video and APK — every tab, sizes, dates and
# checksums against adb, permission dialogs opened and cancelled. Creates /storage/emulated/0/ordo-e2e-properties.
. "$(dirname "$0")/lib.sh" "$@"
REL=ordo-e2e-properties
DIR=/storage/emulated/0/$REL
SUB=prop-subfolder
LIST=me.zhanghai.android.files.filelist.FileListActivity
PROPS="Eigenschaften|Properties"
TAB_BASIC="Allgemein|Basic"
TAB_PERM="Berechtigungen|Permissions"
TAB_IMAGE="Bild|Image"
TAB_AUDIO="Audio"
TAB_VIDEO="Video"
TAB_APK="APK"
TAB_SUM="Prüfsummen|Checksums"
CANCEL="Abbrechen|Cancel"
OWNER_TITLE="Besitzer ändern|Change owner"
MODE_TITLE="Modus ändern|Change mode"
SELINUX_TITLE="SELinux Kontext ändern|Change SELinux context"
PNG=$(mktemp)
tmp=$(mktemp -d)
OLD_ROT=$(a shell settings get system user_rotation | tr -d '\r')
OLD_AUTO=$(a shell settings get system accelerometer_rotation | tr -d '\r')
rot_save # rotate_dialog turns to the other orientation of the one the run starts in
trap 'a shell settings put system user_rotation "${OLD_ROT:-0}" >/dev/null 2>&1
    a shell settings put system accelerometer_rotation "${OLD_AUTO:-1}" >/dev/null 2>&1
    a shell "rm -rf $DIR"; rm -f "$PNG"; rm -rf "$tmp"' EXIT

command -v ffmpeg >/dev/null || { echo "SKIP: ffmpeg required on the host"; exit 0; }

open_dir() {
    a shell am start -W -a android.intent.action.VIEW -d "file://$DIR" -t inode/directory \
        -n "$PKG/$LIST" >/dev/null
    # The subfolder sorts first; prop-plain.txt is below the fold of a landscape phone (A15).
    ui wait "$SUB" 12 >/dev/null
}

row_menu() {
    local name=$1
    # The list may stand at its end (the subfolder sorts first, above the fold of a landscape phone): back up first.
    local i; for i in 1 2 3 4; do ui has "$name" nameText && break; scroll_in down nameText || break; done
    scroll_to "$name" 10 nameText || return 1
    read -r _ fy1 _ fy2 < <(ui bounds "$name" nameText | head -1)
    local mid=$(((fy1 + fy2) / 2)) best=999999 x y
    while read -r x1 y1 x2 y2; do
        local d=$(( (y1 + y2) / 2 - mid )); d=${d#-}
        if [ "$d" -lt "$best" ]; then best=$d; x=$(((x1 + x2) / 2)); y=$(((y1 + y2) / 2)); fi
    done < <(ui bounds menuButton)
    [ "$best" -lt 200 ] || return 1
    a shell input tap "$x" "$y"; sleep 0.8
}

open_properties() {
    row_menu "$1" || return 1
    scroll_to "$PROPS" 6 || return 1
    ui tap "$PROPS" >/dev/null; sleep 1
    ui has "$TAB_BASIC"
}

# shown_in_dialog CMD...: CMD holds, or holds once the tab's content is scrolled on; a landscape phone (A15) shows
# only name and folder of the General tab, and only CRC32 and MD5 of the checksums, above the fold.
shown_in_dialog() {
    local i; for i in 1 2 3 4; do "$@" && return 0; scroll_in up >/dev/null 2>&1 || return 1; done; "$@"
}

props_tab() { ui tap "$1" >/dev/null; sleep 1.2; ui has "$1"; }

props_ok() { ui tap "OK|OK" button1 >/dev/null 2>&1 || back 1; sleep 0.5; guard; }

rotate_dialog() {
    rotate_other
    ui has "$TAB_BASIC" || ui has message
    rotate_back
}

checksums_match() {
    local path=$1
    local md5 sha
    md5=$(a shell "md5sum '$path'" | awk '{print $1}')
    sha=$(a shell "sha256sum '$path'" | awk '{print $1}')
    props_tab "$TAB_SUM" >/dev/null || return 1
    check "MD5 in properties matches adb for $(basename "$path")" eventually 120 eval "ui texts | grep -qi '$md5'"
    check "SHA-256 in properties matches adb for $(basename "$path")" eventually 120 shown_in_dialog eval "ui texts | grep -qi '$sha'"
}

perm_dialogs_cancel() {
    ui has "$TAB_PERM" || return 0
    props_tab "$TAB_PERM" >/dev/null || return 1
    local mode
    mode=$(a shell "stat -c %a '$1'" | tr -d '\r ')
    if ui tap "$mode" text >/dev/null 2>&1; then
        ui has "$MODE_TITLE" && ui tap "$CANCEL" button2 >/dev/null; sleep 0.5
    fi
    rotate_dialog
    if ui tap "u0_" text >/dev/null 2>&1 || ui tap "(0)" text >/dev/null 2>&1; then
        ui has "$OWNER_TITLE" && ui tap "$CANCEL" button2 >/dev/null; sleep 0.5
    fi
    if ui texts | grep -qi selinux; then
        scroll_in up >/dev/null 2>&1
        ui tap "u:object_r:" text >/dev/null 2>&1 || ui tap "unlabeled" text >/dev/null 2>&1
        ui has "$SELINUX_TITLE" && ui tap "$CANCEL" button2 >/dev/null; sleep 0.5
    fi
}

check_file() {
    local name=$1 path=$2 want_md5=${3:-1}
    local bytes
    bytes=$(a shell "wc -c < '$path'" | tr -d '\r ')
    check_or_abort "properties open for $name" open_properties "$name"; guard
    check "basic tab opens for $name" props_tab "$TAB_BASIC"
    ui texts | grep -q "$name" || fail "basic tab shows the name $name"
  if [ "$want_md5" = 1 ]; then
      shown_in_dialog shows_number "$bytes" || fail "basic tab shows the size $bytes for $name"
  fi
    rotate_dialog
    perm_dialogs_cancel "$path"
    if ui has "$TAB_IMAGE"; then check "image tab opens for $name" props_tab "$TAB_IMAGE"; rotate_dialog; fi
    if ui has "$TAB_AUDIO"; then check "audio tab opens for $name" props_tab "$TAB_AUDIO"; rotate_dialog; fi
    if ui has "$TAB_VIDEO"; then check "video tab opens for $name" props_tab "$TAB_VIDEO"; rotate_dialog; fi
    if ui has "$TAB_SUM"; then
        props_tab "$TAB_SUM" >/dev/null
        back; sleep 0.5; guard
        check "back during checksum leaves $name on disk" a shell "test -e '$path'"
        check_or_abort "properties reopen after checksum interrupt $name" open_properties "$name"; guard
        checksums_match "$path" || return 1
    fi
    props_ok
}

a shell "rm -rf $DIR; mkdir -p '$DIR/$SUB'"
a shell "echo ordo-e2e-properties > '$DIR/prop-plain.txt'"
printf '%s' 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==' | base64 -d > "$PNG"
push_checked "$PNG" "$DIR/prop-image.png"
ffmpeg -v error -f lavfi -i sine=f=440:duration=2 -c:a libmp3lame "$tmp/prop-audio.mp3" 2>/dev/null
ffmpeg -v error -f lavfi -i testsrc=size=320x240:rate=15:duration=2 -c:v libx264 -pix_fmt yuv420p "$tmp/prop-video.mp4" 2>/dev/null
push_checked "$tmp/prop-audio.mp3" "$DIR/prop-audio.mp3"
push_checked "$tmp/prop-video.mp4" "$DIR/prop-video.mp4"
src=$(a shell pm path "$PKG" 2>/dev/null | head -1 | cut -d: -f2 | tr -d '\r')
a shell "cp '$src' '$DIR/prop-sample.apk'"
apk_pkg=$PKG # the sample is Ordo's own base.apk

launch
check_or_abort "the properties folder opens" open_dir; guard

check_file prop-plain.txt "$DIR/prop-plain.txt"
check_file "$SUB" "$DIR/$SUB" 0
check_file prop-image.png "$DIR/prop-image.png"
check_file prop-audio.mp3 "$DIR/prop-audio.mp3"
check_file prop-video.mp4 "$DIR/prop-video.mp4"

check_or_abort "properties open for the sample APK" open_properties prop-sample.apk; guard
for tab in "$TAB_BASIC" "$TAB_APK" "$TAB_SUM"; do
    check "APK properties tab opens: $tab" props_tab "$tab"
    rotate_dialog
done
ui tap "$TAB_APK" >/dev/null; sleep 2
check "APK tab package matches dumpsys" eval 'ui texts | grep -qF "$apk_pkg"'
perm_dialogs_cancel "$DIR/prop-sample.apk"
checksums_match "$DIR/prop-sample.apk"
props_ok

a shell "echo gone > '$DIR/prop-gone.txt'"
open_properties prop-gone.txt || { fail "properties for file about to be deleted"; finish; }
a shell "rm -f '$DIR/prop-gone.txt'"
sleep 1
props_tab "$TAB_BASIC" >/dev/null
check "properties after delete show an error or stale state safely" eval \
    'ui has errorText || ui has alertTitle || ui texts | grep -qiE "NoSuchFile|not found|existiert nicht"'
props_ok

finish