#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# Ordo's entry points for other apps stay away from Ordo's own private folder, and a normal file still works:
#   - "Save as" refuses a source in Ordo's data folder and every file:// URI from another app (it takes only content://
#     URIs with a read grant; share-open-with.sh covers the granted case);
#   - a file picker started with a start folder in Ordo's data folder opens the default folder instead, while a
#     start folder on shared storage is honoured;
#   - "open file" takes the type from the file, not from the caller (a picture named as an Android package still
#     opens as a picture, no install question).
# The file provider is not exported, so the adb shell cannot call it: its checks (one encoded segment, no `.` or `..`,
# no private folder for another app) are unit-tested (FileProviderConfinementTest, AppPrivateStorageTest).
# Usage: e2e/provider-confinement.sh <serial>
. "$(dirname "$0")/lib.sh" "$1"
DIR=/storage/emulated/0/ordo-e2e-provider
PRIVATE=/data/data/$PKG
LOCAL=$(mktemp -d)
clean_up() { a shell "rm -rf $DIR"; rm -rf "$LOCAL"; }
trap clean_up EXIT
wake; grant
python3 - "$LOCAL/pick-me.png" <<'PY'
import struct, sys, zlib
def chunk(kind, data):
    body = kind + data
    return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF)
row = b"\x00" + b"\x20\x40\x80" * 64
png = (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 64, 64, 8, 2, 0, 0, 0))
       + chunk(b"IDAT", zlib.compress(row * 64)) + chunk(b"IEND", b""))
open(sys.argv[1], "wb").write(png)
PY
echo "note" > "$LOCAL/note.txt"
a shell "rm -rf $DIR; mkdir -p $DIR"
a push "$LOCAL/pick-me.png" "$DIR/pick-me.png" >/dev/null
a push "$LOCAL/note.txt" "$DIR/note.txt" >/dev/null
a shell am force-stop "$PKG"

SAVE_AS=$PKG/me.zhanghai.android.files.viewer.saveas.SaveAsActivity
save_as() {
    a shell am start -W -n "$SAVE_AS" -a android.intent.action.SEND -t "'*/*'" --eu android.intent.extra.STREAM "$1" >/dev/null 2>&1
}
settled_away() { sleep 4; ! on filelist.FileListActivity && ! on viewer.saveas.SaveAsActivity; }

save_as "file://$PRIVATE/files/ordo-e2e-secret"
check "Save as refuses a file in Ordo's data folder" settled_away
a shell am force-stop "$PKG"
save_as "file://$PRIVATE/shared_prefs/ordo-e2e-secret"
check "Save as refuses another file in Ordo's data folder" settled_away
a shell am force-stop "$PKG"
save_as "file://$PRIVATE/../../../data/data/$PKG/files/ordo-e2e-secret"
check "Save as refuses a path that steps back into Ordo's data folder" settled_away
a shell am force-stop "$PKG"
save_as "file:///proc/self/maps"
check "Save as refuses /proc/self/maps" settled_away
a shell am force-stop "$PKG"
# The form Ordo itself makes: the file URI, encoded once into one segment, which the URI then encodes again.
enc() { python3 -c 'import sys, urllib.parse; print(urllib.parse.quote(urllib.parse.quote(sys.argv[1], safe=""), safe=""))' "$1"; }
save_as "content://$PKG.file_provider/$(enc "file://$PRIVATE/shared_prefs/ordo-e2e-secret")"
check "Save as refuses Ordo's own provider URI for a private file" settled_away
a shell am force-stop "$PKG"
save_as "content://$PKG.file_provider/$(enc "sftp://user@example.invalid/secret.txt")"
check "Save as refuses Ordo's own provider URI for a saved server" settled_away
a shell am force-stop "$PKG"
# Ordo's provider URIs are never a source from another app, not even for a file that is not private.
save_as "content://$PKG.file_provider/$(enc "file://$DIR/note.txt")"
check "Save as refuses Ordo's own provider URI for a file on shared storage" settled_away
a shell am force-stop "$PKG"
save_as "content://$PKG.file_provider/$(enc "file://$PRIVATE/cache/open_cache/ordo-e2e/a.txt")"
check "Save as refuses Ordo's own provider URI for a file in the open cache" settled_away
a shell am force-stop "$PKG"
save_as "content://$PKG.vault/anything"
check "Save as refuses Ordo's vault provider" settled_away
a shell am force-stop "$PKG"
# From another app Save as takes only a content:// URI with a read grant (SaveAsActivity); a file:// is refused, also
# on shared storage. The shell cannot grant a content URI, so the positive case (picker offered for a granted content
# URI) is not testable here; the share-open-with.sh suite covers it with the real system share sheet.
save_as "file://$DIR/note.txt"
check "Save as refuses a file:// URI from another app, also on shared storage" settled_away
a shell am force-stop "$PKG"

pick_at() {
    a shell am start -W -a android.intent.action.GET_CONTENT -c android.intent.category.OPENABLE -t "'*/*'" \
        -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" \
        --es "$PKG.extra.PATH_URI" "file://$1" >/dev/null 2>&1
}
picker_open() {
    wait_on filelist.FileListActivity 6 && ui see "Datei wählen|Select a file" >/dev/null 2>&1 && return 0
    # Evidence for a failure: where the app is and whether it crashed (nothing in the app closes a picker that was
    # started without a result).
    echo "    top: $(top); crash log: $(a shell logcat -d -b crash -t 20 2>/dev/null | grep -m3 -E 'FATAL|Exception' | tr '\n' ' ')" >&2
    return 1
}
pick_at "$DIR"
check_or_abort "the picker opens on a start folder on shared storage" picker_open
check "the start folder on shared storage is shown" ui see pick-me.png
a shell am force-stop "$PKG"
pick_at "$PRIVATE"
check_or_abort "the picker opens when the start folder is Ordo's data folder" picker_open
sleep 1
not_private() { ! ui has shared_prefs && ! ui has "code_cache"; }
check "the picker does not start inside Ordo's data folder" not_private
a shell am force-stop "$PKG"

# Every other way another app can start the list: a view of a folder, and no action at all.
view_at() {
    a shell am start -W -a android.intent.action.VIEW -t inode/directory \
        -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" \
        --es "$PKG.extra.PATH_URI" "file://$1" >/dev/null 2>&1
}
bare_at() {
    a shell am start -W -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" \
        --es "$PKG.extra.PATH_URI" "file://$1" >/dev/null 2>&1
}
list_open() { wait_on filelist.FileListActivity 6; }
for start in "$PRIVATE" /proc/self; do
    view_at "$start"
    check_or_abort "a view of $start opens the list" list_open
    sleep 1
    not_private_or_proc() { ! ui has shared_prefs && ! ui has "code_cache" && ! ui has cmdline; }
    check "a view of $start does not open inside it" not_private_or_proc
    a shell am force-stop "$PKG"
    bare_at "$start"
    check_or_abort "an intent without action for $start opens the list" list_open
    sleep 1
    check "an intent without action for $start does not open inside it" not_private_or_proc
    a shell am force-stop "$PKG"
done
pick_at /proc/self
check_or_abort "the picker opens when the start folder is /proc/self" picker_open
sleep 1
check "the picker does not start inside /proc/self" not_private_or_proc
a shell am force-stop "$PKG"

# A forged stamp does not make a start Ordo's own, and the shortcut trampoline is not reachable for the shell.
forged_view_at() {
    a shell am start -W -a android.intent.action.VIEW -t inode/directory \
        -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" \
        --es "$PKG.extra.PATH_URI" "file://$1" --es me.zhanghai.android.files.extra.OWN_START forged >/dev/null 2>&1
}
forged_view_at "$PRIVATE"
check_or_abort "a view with a forged stamp opens the list" list_open
sleep 1
check "a view with a forged stamp does not open inside Ordo's data folder" not_private_or_proc
a shell am force-stop "$PKG"
launch_out=$(a shell am start -W -n "$PKG/me.zhanghai.android.files.filelist.FileListLaunchActivity" \
    --es "$PKG.extra.PATH_URI" "file://$DIR" 2>&1)
refused() { echo "$launch_out" | grep -qi "not exported\|Permission Denial"; }
check "the shortcut trampoline refuses a start from the shell" refused
a shell am force-stop "$PKG"

open_file() {
    a shell am start -W -n "$PKG/me.zhanghai.android.files.filelist.OpenFileActivity" \
        -a me.zhanghai.android.files.intent.action.OPEN_FILE -t "$2" --es "$PKG.extra.PATH_URI" "file://$1" >/dev/null 2>&1
}
open_file "$DIR/pick-me.png" image/png
check "a picture on shared storage opens in the picture viewer" eventually 8 on viewer.image.ImageViewerActivity
a shell am force-stop "$PKG"
open_file "$DIR/pick-me.png" application/vnd.android.package-archive
check "a picture named as an Android package still opens in the picture viewer" eventually 8 on viewer.image.ImageViewerActivity
no_install_question() { ! ui has "APK-Datei|Android package"; }
check "no install question is asked for it" no_install_question
a shell am force-stop "$PKG"
finish
