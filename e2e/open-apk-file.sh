#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# --write: tapping an .apk in the file list opens OpenApkDialog; view contents is chosen and install is cancelled
# in the system screen when offered. Creates /storage/emulated/0/ordo-e2e-apkopen with a copy of $PKG's base APK.
. "$(dirname "$0")/lib.sh" "$@"
REL=ordo-e2e-apkopen
DIR=/storage/emulated/0/$REL
APK=ordoe2e-base.apk
LIST=me.zhanghai.android.files.filelist.FileListActivity
VIEW="Anzeigen|View"
INSTALL="Installieren|Install"
CANCEL="Abbrechen|Cancel"
OLD_ROT=$(a shell settings get system user_rotation | tr -d '\r')
OLD_AUTO=$(a shell settings get system accelerometer_rotation | tr -d '\r')
trap 'a shell settings put system user_rotation "${OLD_ROT:-0}" >/dev/null 2>&1
    a shell settings put system accelerometer_rotation "${OLD_AUTO:-1}" >/dev/null 2>&1
    a shell "rm -rf $DIR"' EXIT

apk_src() { a shell pm path "$PKG" 2>/dev/null | head -1 | cut -d: -f2 | tr -d '\r'; }
src=$(apk_src)
[ -n "$src" ] || { echo "ABORT: pm path for $PKG failed"; exit 1; }
a shell "rm -rf $DIR; mkdir -p $DIR && cp '$src' '$DIR/$APK'"
check_or_abort "the test APK is on disk" a shell "test -s '$DIR/$APK'"
sum=$(a shell "md5sum '$DIR/$APK'" | awk '{print $1}')

open_dir() {
    a shell am start -W -a android.intent.action.VIEW -d "file://$DIR" -t inode/directory \
        -n "$PKG/$LIST" >/dev/null
    ui wait "$APK" 8 >/dev/null
}

# The message is a full sentence ("Diese Datei ist eine APK-Datei. Möchten Sie …"): the dialog is known by the message
# view and its buttons, not by the exact words.
apk_dialog() {
    ui has message message && ui has "$VIEW" button2 && ui has "$INSTALL" button1 && ui has "$CANCEL" button3
}

cancel_installer() {
    local t end=$((SECONDS + 8))
    until [[ $(top) != "$PKG"/* ]]; do
        [ $SECONDS -ge "$end" ] && return 1; sleep 0.3
    done
    # Google's installer (v2, A15) can need more than one Back before Ordo is in front again.
    for t in 1 2 3; do a shell input keyevent BACK; sleep 1; [[ $(top) == "$PKG"/* ]] && break; done
    guard
}

launch
check_or_abort "the folder with the APK opens" open_dir; guard
ui tap "$APK" nameText >/dev/null
check_or_abort "tapping the APK asks what to do" apk_dialog; guard

a shell settings put system accelerometer_rotation 0; a shell settings put system user_rotation 1; sleep 2
check "rotation keeps OpenApkDialog" apk_dialog
a shell settings put system user_rotation "${OLD_ROT:-0}"; sleep 1

ui tap "$VIEW" button2 >/dev/null
# The APK as last breadcrumb is the open archive; its META-INF folder can sit below a landscape phone's fold (A15).
check_or_abort "view contents opens the APK archive" eventually 8 eval 'ui texts | grep -qE "^$APK\|text\||^(META-INF|AndroidManifest)"'
back; sleep 1; guard
check "view contents did not replace the APK bytes" test "$sum" = "$(a shell "md5sum '$DIR/$APK'" | awk '{print $1}')"

ui tap "$APK" nameText >/dev/null
check_or_abort "the dialog comes back for a second open" apk_dialog; guard
ui tap "$INSTALL" button1 >/dev/null
cancel_installer || echo "SKIP install system screen (stayed in Ordo)"
check "cancelled install keeps the APK on disk" a shell "test -s '$DIR/$APK'"

open_dir; guard
ui tap "$APK" nameText >/dev/null
apk_dialog || { fail "dialog for install retry"; finish; }
ui tap "$INSTALL" button1 >/dev/null; ui tap "$INSTALL" button1 >/dev/null 2>&1
cancel_installer || true
check "the APK is unchanged after a double tap on install" test "$sum" = "$(a shell "md5sum '$DIR/$APK'" | awk '{print $1}')"

open_dir; guard
ui tap "$APK" nameText >/dev/null
apk_dialog || { fail "dialog for cancel test"; finish; }
ui tap "$CANCEL" button3 >/dev/null
check "cancel closes back to the file list" eventually 5 eval 'ui waitgone message 5'
check "cancel leaves the list folder" ui has "$APK" nameText

finish