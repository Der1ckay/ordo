#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=600
# Extract into a folder without space, WRITES: /storage/emulated/0/ordo-e2e-extractfull holds ordo-full.zip (a stored
# ZIP made on the host with 512 KiB of random bytes) and an empty folder ordo-out. The storage is filled up to the last few
# KB (only on an emulator or with E2E_FILL_DISK=1, else SKIP; the fill is removed again in every case), the ZIP is
# extracted into ordo-out, the fill is removed, and the job's error dialog is closed with Cancel/Skip. Expected: no cut-off
# file under the real name in ordo-out, the ZIP unchanged, no crash, and extracting the same ZIP again into out works with
# the MD5 of the original.
. "$(dirname "$0")/lib.sh" "$@"
DIR=/storage/emulated/0/ordo-e2e-extractfull
FILL=/data/local/tmp/ordo-e2e-fill-extract
if ! is_emulator && [ "${E2E_FILL_DISK:-}" != 1 ]; then
    echo "SKIP extract into a full storage (fills the storage: only on an emulator or with E2E_FILL_DISK=1)"
    exit 0
fi
tmp=$(mktemp -d)
unfill() { a shell "rm -f $FILL $FILL.2 $FILL.3"; }
trap 'unfill; a shell am force-stop "$PKG"; a shell "rm -rf $DIR"; rm -rf "$tmp"' EXIT

dmd5() { a shell "md5sum $1" 2>/dev/null | tr -d '\r' | cut -d' ' -f1; }
free_kb() { a shell df -k /storage/emulated/0 | tail -1 | awk '{ print $4 }' | tr -d '\r'; }
head -c 524288 /dev/urandom > "$tmp/ordo-full.bin"
python3 - "$tmp" <<'PY'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1] + "/ordo-full.zip", "w", zipfile.ZIP_STORED) as z:
    z.write(sys.argv[1] + "/ordo-full.bin", "ordo-full.bin")
PY
mbin=$(md5sum < "$tmp/ordo-full.bin" | cut -d' ' -f1); mzip=$(md5sum < "$tmp/ordo-full.zip" | cut -d' ' -f1)
a shell "rm -rf $DIR; mkdir -p $DIR/ordo-out"
a push "$tmp/ordo-full.zip" "$DIR/ordo-full.zip" >/dev/null
check_or_abort "the ZIP is on the device byte for byte" eval '[ "$(dmd5 $DIR/ordo-full.zip)" = "$mzip" ]'

export E2E_SEE=12
launch
open_dir() {
    a shell am start -W -a android.intent.action.VIEW -d "file://$DIR" -t inode/directory \
        -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" >/dev/null
    ui wait ordo-full.zip 10
}
# The ZIP selected, "Extract", the folder ordo-out entered: the paste button is in front.
to_paste() {
    open_dir || return 1
    ui longtap ordo-full.zip >/dev/null; sleep 0.8
    ui tap selectionMoreButton >/dev/null; sleep 1.2
    more_entry "Extrahieren|Extract" >/dev/null
    ui tap "Extrahieren|Extract" >/dev/null; sleep 1
    ui tap ordo-out >/dev/null; sleep 1.2
    ui see "Hier entpacken|Extract here"
}
out_files() { a shell "find $DIR/ordo-out -type f" | tr -d '\r' | grep -c .; }
close_job_error() {
    local i
    for i in 1 2 3 4; do
        guard
        ui has "Abbrechen|Cancel" button2 && ui tap "Abbrechen|Cancel" button2 >/dev/null ||
            { ui has "Überspringen|Skip" && ui tap "Überspringen|Skip" >/dev/null; } || break
        sleep 1.5
    done
}

check_or_abort "the paste button for extracting is in front" to_paste
# With the storage full even a screen read fails: read the button now, tap it blind.
read -r px1 py1 px2 py2 < <(ui bounds "Hier entpacken|Extract here" | head -1)
[ -n "${py2:-}" ] || { fail "the Extract here button has bounds"; finish; }
free=$(free_kb)
echo "INFO free before filling: ${free:-?} KB"
a shell "fallocate -l $(( ${free:-0} > 256 ? free - 128 : 0 ))K $FILL 2>/dev/null || dd if=/dev/zero of=$FILL bs=1048576 count=$(( ${free:-0} / 1024 )) 2>/dev/null"
a shell "dd if=/dev/zero of=$FILL.2 bs=4096 2>/dev/null; dd if=/dev/zero of=$FILL.3 bs=512 2>/dev/null"
left=$(free_kb)
echo "INFO free after filling: ${left:-?} KB"
if [ "${left:-999999}" -gt 4 ]; then
    unfill
    echo "SKIP the storage could not be filled (${left:-?} KB left; /data/local/tmp may not share it with $DIR)"
    finish
fi
guard
a shell input tap $(((px1 + px2) / 2)) $(((py1 + py2) / 2)); sleep 6
unfill; sleep 2
guard
close_job_error
guard
check "no cut-off file stands under the real name" eval 'p=$(a shell "find $DIR/ordo-out -type f -name ordo-full.bin" | tr -d "\r" | head -1); [ -z "$p" ] || [ "$(dmd5 "$p")" = "$mbin" ]'
check "the ZIP is unchanged" eval '[ "$(dmd5 $DIR/ordo-full.zip)" = "$mzip" ]'
check "Ordo is still in front" eval 'ordo_front'

# Space again: extracting the same ZIP into the same folder gives the right bytes.
a shell "rm -rf $DIR/ordo-out/*"
check_or_abort "the paste button is in front again" to_paste
ui tap "Hier entpacken|Extract here" >/dev/null
check "extracting again gives the original's MD5" eventually 30 eval 'p=$(a shell "find $DIR/ordo-out -type f -name ordo-full.bin" | tr -d "\r" | head -1); [ -n "$p" ] && [ "$(dmd5 "$p")" = "$mbin" ]'
guard
finish
