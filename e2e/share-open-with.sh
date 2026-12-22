#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=1200
# What a user does with a file and another app, after the file provider was confined (FileProvider, SaveAsActivity,
# OpenFileActivity, the text editor's allowlist, archive entries shared as a copy). WRITES: creates
# /storage/emulated/0/ordo-e2e-share (a binary file, a ZIP with one binary entry, a text file, a picture) and the
# saved copies Download/ordo-e2e-share-plain.dat and Download/ordo-e2e-share-entry.dat; on a debuggable build also
# files/ordo-e2e-secret.txt in Ordo's data folder. Everything is removed on any exit.
#   1. Share a file from the list (select, the selection bar's Share button) to Ordo's own "Save as" as the receiving app, take the
#      picker's default (Download), compare the MD5 of the saved copy with the original.
#   2. The same for an entry inside a ZIP (open the ZIP in the list, select the entry, Share): the saved copy must
#      match the entry.
#   3. "Open with" on a .txt file, choose "Text editor": it opens, a word is typed, Save, the file on disk has it.
#   4. OpenFileActivity (its documented OPEN_FILE entry) with a file on shared storage opens the right viewer; with a
#      file in Ordo's data folder (also via "..") no viewer opens.
#   5. WebDAV: SKIP, no server in this harness.
# The system's share and "Open with" sheets are tapped (E2E_TAP_ANY=1) by label only, and only the sheet this test
# opened itself.
. "$(dirname "$0")/lib.sh" "$@"
DIR=/storage/emulated/0/ordo-e2e-share
DL=/storage/emulated/0/Download
PLAIN=ordo-e2e-share-plain.dat
ENTRY=ordo-e2e-share-entry.dat
NOTE=ordo-e2e-share-note.txt
WORD=ordoE2EshareEdited
SECRET=ordo-e2e-secret.txt
tmp=$(mktemp -d)
clean_up() {
    a shell am force-stop "$PKG"
    a shell "rm -rf $DIR $DL/$PLAIN $DL/$ENTRY"
    a shell run-as "$PKG" rm -f "files/$SECRET" >/dev/null 2>&1
    [ -n "${OTHER_OFF:-}" ] && a shell pm enable "$OTHER_OFF" >/dev/null 2>&1
    rm -rf "$tmp"
}
trap clean_up EXIT
wake; grant
# A second Ordo on the device (the store build beside Ordo Dev) puts the same German entries into the sheet, and One UI
# may show only one of them: the other copy is switched off for this suite and on again at the end.
OTHER=com.beko2210.ordo
if [ "$PKG" != "$OTHER" ] && a shell pm path "$OTHER" 2>/dev/null | grep -q package: \
    && a shell pm disable-user --user 0 "$OTHER" 2>/dev/null | grep -q disabled; then
    OTHER_OFF=$OTHER
fi
a shell "rm -rf $DIR $DL/$PLAIN $DL/$ENTRY; mkdir -p $DIR"

# Built here and pushed (a() gives adb no stdin). Random bytes: a text-like copy could hide a broken transfer.
python3 - "$tmp" <<'PY'
import os, struct, sys, zlib, zipfile
d = sys.argv[1]
open(f"{d}/ordo-e2e-share-plain.dat", "wb").write(os.urandom(70000))
entry = os.urandom(50000)
open(f"{d}/ordo-e2e-share-entry.dat", "wb").write(entry)
with zipfile.ZipFile(f"{d}/ordo-e2e-share.zip", "w", zipfile.ZIP_DEFLATED) as z:
    z.writestr("ordo-e2e-share-entry.dat", entry)
open(f"{d}/ordo-e2e-share-note.txt", "w").write("ordo-e2e-share note\n")
def chunk(kind, data):
    body = kind + data
    return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF)
row = b"\x00" + b"\x20\x40\x80" * 64
open(f"{d}/ordo-e2e-share-pic.png", "wb").write(
    b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 64, 64, 8, 2, 0, 0, 0))
    + chunk(b"IDAT", zlib.compress(row * 64)) + chunk(b"IEND", b""))
PY
for f in ordo-e2e-share-plain.dat ordo-e2e-share.zip ordo-e2e-share-note.txt ordo-e2e-share-pic.png; do
    a push "$tmp/$f" "$DIR/$f" >/dev/null
done
[ "$(a shell "wc -c < $DIR/$PLAIN" | tr -d '\r')" = 70000 ] || { echo "ABORT: the test files did not arrive"; exit 1; }
local_md5() { md5sum "$tmp/$1" | cut -d' ' -f1; }
device_md5() { a shell "md5sum $1 2>/dev/null" | tr -d '\r' | cut -d' ' -f1; }
want_plain=$(local_md5 $PLAIN)
want_entry=$(local_md5 $ENTRY)
note_before=$(device_md5 "$DIR/$NOTE")

pui() { E2E_TAP_ANY=1 ui "$@"; }
open_dir() {
    a shell am force-stop "$PKG"
    a shell am start -W -a android.intent.action.VIEW -t inode/directory \
        -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" \
        --es "$PKG.extra.PATH_URI" "file://$DIR" >/dev/null
    ui wait "$PLAIN" 10 >/dev/null
}
sheet_open() { top | grep -qiE "chooser|resolver"; }
# The row's own menu button: the one whose centre lies inside the row of the file name.
row_menu() {
    local y1 y2 bx1 by1 bx2 by2
    read -r _ y1 _ y2 < <(ui bounds "$1" nameText | head -1)
    [ -n "${y2:-}" ] || return 1
    while read -r bx1 by1 bx2 by2; do
        if [ $(((by1 + by2) / 2)) -ge "$y1" ] && [ $(((by1 + by2) / 2)) -le "$y2" ]; then
            a shell input tap $(((bx1 + bx2) / 2)) $(((by1 + by2) / 2)); sleep 1
            return 0
        fi
    done < <(ui bounds menuButton)
    return 1
}
# Select one file, then the selection bar's own Share button (More lists only Compress, Rename, Copy to, Move to,
# Vault, Select all).
share_selected() {
    ui longtap "$1" >/dev/null; sleep 1.5; guard
    ui tap selectionShareButton >/dev/null
}
# Pick a target on the system sheet by its label (the first match, or the last with "last"); the sheet may have to be
# scrolled. One UI's sheet lists a few apps and puts the rest behind "More".
sheet_pick() {
    local i b x1 y1 x2 y2
    read -r W H < <(screen_size)
    for i in $(seq 1 16); do
        if E2E_SEE=3 ui see "$1" && b=$(ui bounds "$1") && [ -n "$b" ]; then
            if [ "${2:-}" = last ]; then b=$(tail -n 1 <<<"$b"); else b=$(head -n 1 <<<"$b"); fi
            read -r x1 y1 x2 y2 <<<"$b"
            a shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2)); sleep 0.5
            return 0
        fi
        [ "$i" = 3 ] && { pui tap "Mehr|More" >/dev/null 2>&1; sleep 1.5; continue; }
        # Android 16's sheet (intentresolver) shows the apps in one sideways row that ends with More: slide it along.
        if [ "$i" -lt 3 ] && ! ui has "Mehr|More" && read -r x1 y1 x2 y2 < <(ui bounds text1 | tail -n 1) && [ -n "${y2:-}" ]; then
            a shell input swipe $((W * 9 / 10)) $(((y1 + y2) / 2)) $((W / 10)) $(((y1 + y2) / 2)) 500; sleep 1; continue
        fi
        # The fixed swipe does not move the sheet on a landscape phone: every other try swipes inside its scroller.
        # Portrait keeps the fixed swipe only: there the deepest scroller is not the sheet (A15 portrait, 1.1.2 farm).
        if [ "$W" -gt "$H" ] && [ $((i % 2)) = 0 ] && scroll_in up >/dev/null 2>&1; then sleep 0.3; continue; fi
        a shell input swipe $((W / 2)) $((H * 4 / 5)) $((W / 2)) $((H / 2)) 400; sleep 0.8
    done
    return 1
}
# pick_own LABEL REOPEN...: like sheet_pick, but the entry must open this Ordo ($PKG). A second copy on the device (the
# store build next to Ordo Dev) offers the same entries under the same German names (Tab S9 Ultra, farm 1.1.1: its
# "Save as" opened and asked for all-files access). Then Back leaves that copy, REOPEN opens the sheet again and the
# last entry of that name is taken instead of the first.
pick_own() {
    local label=$1 which t=""; shift
    for which in first last; do
        if [ "$which" = last ]; then
            echo "INFO \"$label\" opened $t, another copy of Ordo: Back, then the other entry of that name"
            for _ in 1 2 3 4; do case "$(top)" in "$PKG"/*) break ;; esac; a shell input keyevent KEYCODE_BACK; sleep 1; done
            "$@" && eventually 15 sheet_open || return 1
        fi
        sheet_pick "$label" "$which" || return 1
        # The chooser starts the target before it closes: the next activity in front is the one the entry opened.
        eventually 8 eval 't=$(top); [ -n "$t" ] && ! grep -qiE "chooser|resolver" <<<"$t"' || return 1
        case "$t" in "$PKG"/*) return 0 ;; esac
    done
    return 1
}
share_plain() { open_dir && share_selected "$PLAIN"; }
share_entry() { open_dir; ui tap ordo-e2e-share.zip >/dev/null; eventually 10 eval 'ui has "$ENTRY"' && share_selected "$ENTRY"; }
open_note_with() { open_dir; row_menu "$NOTE" && ui tap "Öffnen mit|Open with"; }
# The receiving side: Ordo's "Save as" opens its folder picker (create mode, Download, same name) and Save writes it.
save_as_default() {
    check_or_abort "$1: Save as receives it and opens the folder picker" eventually 12 eval 'ui has action_create'
    guard
    ui tap action_create >/dev/null
}

launch
open_dir
check_or_abort "the test folder is listed" ui has "$PLAIN"

# 1. A normal file, shared from the list.
share_selected "$PLAIN"
check_or_abort "1: the share sheet opens" eventually 10 sheet_open
check_or_abort "1: the sheet offers Ordo's Save as" pick_own "Speichern als|Save as" share_plain
save_as_default "1"
check "1: the saved copy has the original's MD5" eventually 25 eval '[ "$(device_md5 "$DL/$PLAIN")" = "$want_plain" ]'
a shell "rm -f $DL/$PLAIN"

# 2. An entry inside a ZIP: the share goes through a copy in the open cache.
open_dir
ui tap ordo-e2e-share.zip >/dev/null
check_or_abort "2: the ZIP opens in the list and shows its entry" eventually 10 eval 'ui has "$ENTRY"'
share_selected "$ENTRY"
check_or_abort "2: the share sheet opens for the entry" eventually 15 sheet_open
check_or_abort "2: the sheet offers Ordo's Save as" pick_own "Speichern als|Save as" share_entry
save_as_default "2"
check "2: the saved copy has the entry's MD5" eventually 25 eval '[ "$(device_md5 "$DL/$ENTRY")" = "$want_entry" ]'
a shell "rm -f $DL/$ENTRY"

# 3. "Open with" on a text file, the text editor, edit, save.
open_dir
check_or_abort "3: the row's menu opens" row_menu "$NOTE"
check_or_abort "3: the menu offers Open with" ui tap "Öffnen mit|Open with"
check_or_abort "3: the sheet opens" eventually 10 sheet_open
check_or_abort "3: the sheet offers Ordo's Text editor" pick_own "Textbearbeitung|Text editor" open_note_with
check_or_abort "3: the text editor opens" wait_on viewer.text.TextEditorActivity 10
guard
check_or_abort "3: the editor shows its text field" ui wait textEdit 8
ui tap textEdit >/dev/null; sleep 1
a shell input text "$WORD"; sleep 1
a shell input keyevent 111; sleep 1 # the keyboard away (Escape)
guard
check "3: the editor marks the text as changed" ui has "*$NOTE"
ui tap action_save >/dev/null
check "3: the file on disk has the typed word" eventually 10 eval 'a shell "cat $DIR/$NOTE" | grep -q "$WORD"'
check "3: the file on disk changed" eval '[ "$(device_md5 "$DIR/$NOTE")" != "$note_before" ]'
a shell am force-stop "$PKG"

# 4. OpenFileActivity (documented OPEN_FILE entry), as a shortcut or another app calls it.
open_file() {
    a shell am start -W -n "$PKG/me.zhanghai.android.files.filelist.OpenFileActivity" \
        -a me.zhanghai.android.files.intent.action.OPEN_FILE -t "$2" --es "$PKG.extra.PATH_URI" "file://$1" >/dev/null 2>&1
}
open_file "$DIR/ordo-e2e-share-pic.png" image/png
check "4: a picture on shared storage opens in the picture viewer" eventually 8 on viewer.image.ImageViewerActivity
a shell am force-stop "$PKG"
open_file "$DIR/$NOTE" text/plain
check "4: a text file on shared storage opens in the text editor" eventually 8 on viewer.text.TextEditorActivity
a shell am force-stop "$PKG"
no_viewer() { sleep 4; ! on viewer.text.TextEditorActivity && ! on viewer.image.ImageViewerActivity && ! ui has textEdit; }
if is_debuggable && a shell "run-as $PKG sh -c 'echo ordo-e2e-secret > files/$SECRET'" >/dev/null 2>&1 &&
    a shell run-as "$PKG" ls "files/$SECRET" >/dev/null 2>&1; then
    open_file "/data/data/$PKG/files/$SECRET" text/plain
    check "4: a file in Ordo's data folder opens no viewer" no_viewer
    a shell am force-stop "$PKG"
    open_file "/storage/emulated/0/../../../data/data/$PKG/files/$SECRET" text/plain
    check "4: a path that steps back into Ordo's data folder opens no viewer" no_viewer
    a shell am force-stop "$PKG"
    open_file "/data/user/0/$PKG/files/$SECRET" text/plain
    check "4: the other name of Ordo's data folder opens no viewer" no_viewer
    a shell am force-stop "$PKG"
else
    echo "SKIP the private-folder refusal (run-as is not available: not a debuggable build)"
fi

# 5.
echo "SKIP WebDAV (no WebDAV server in this harness)"
finish
