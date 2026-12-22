#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once
# A confirmed delete in Recent files must take the card off the home row at once (issue #230), not after the media
# scan and the home screen's quiet time. Restoring that file from the trash brings the card back. A delete that
# fails while the screen rotates must bring it back too. WRITES: one text file in /sdcard/ordo-e2e-recentdel, moved
# to the trash through the recent-file menu, restored, then deleted again so the job fails, then removed. Nothing
# else is touched. Rotation is put back.
. "$(dirname "$0")/lib.sh" "$@"
# The moment the card leaves is a debug log (HomeViewModel "recent drop"); release builds stay quiet.
a shell dumpsys package "$PKG" | grep -q "flags=\[.*DEBUGGABLE" || { echo "SKIP: needs a debug build"; exit 0; }
DIR=/sdcard/ordo-e2e-recentdel
NAME=e2e-recdel.txt
ROOT=/storage/emulated/0/ordo-e2e-recentdel
OLD_ROT=$(a shell settings get system user_rotation | tr -d '\r')
OLD_AUTO=$(a shell settings get system accelerometer_rotation | tr -d '\r')
trap 'a shell settings put system user_rotation "${OLD_ROT:-0}" >/dev/null 2>&1; a shell settings put system accelerometer_rotation "${OLD_AUTO:-1}" >/dev/null 2>&1; trash_drop ordo-e2e-recentdel; a shell rm -rf "$DIR" "$ROOT" >/dev/null 2>&1' EXIT
# Newer than everything else on the device, so the home row lists it first. Touch before the scan: MediaStore keeps
# the mtime it reads then.
stamp=$(date -d '1 day' +%Y%m%d%H%M.%S)
a shell "mkdir -p $DIR && echo recent-delete > $DIR/$NAME && touch -t $stamp $DIR/$NAME"
a shell "content call --uri content://media --method scan_file --arg $ROOT/$NAME" >/dev/null 2>&1
indexed=0
for _ in $(seq 1 20); do
    indexed=$(a shell "content query --uri content://media/external/file --projection _display_name --where \"_display_name='$NAME'\"" | grep -c "$NAME" | tr -d '\r')
    [ "${indexed:-0}" -ge 1 ] && break
    sleep 0.5
done
check_or_abort "MediaStore lists the test file" test "${indexed:-0}" -ge 1
launch
check_or_abort "the test file is on the home screen" eval 'scroll_to "$NAME" 6 scrollView && ui see "$NAME" nameText'
guard
ui longtap "$NAME" nameText >/dev/null
check_or_abort "long-press opens the file menu" ui see "Löschen|Delete"
ui tap "Löschen|Delete" >/dev/null
check_or_abort "delete offers the trash" ui see "In den Papierkorb|Move to trash"
# Time on the device, around the tap itself: a host-side clock would count the adb round trip.
read -r x1 y1 x2 y2 < <(ui bounds "In den Papierkorb|Move to trash" | head -1)
[ -n "${y2:-}" ] || { fail "the trash button has no bounds"; finish; }
a logcat -c
read -r t0 t1 < <(a shell "t0=\$(date +%s%3N); input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2)); t1=\$(date +%s%3N); echo \$t0 \$t1" | tr -d '\r')
case ${t0:-} in
    ''|*[!0-9]*) fail "device clock (date +%s%3N) returned '${t0:-empty}'"; finish ;;
esac
# The tap is injected before this shell returns; the log line may land a moment later. Polling only waits to read it.
# The clock is the line's own timestamp, so a late read still fails a slow drop.
log_ms=
for _ in $(seq 1 10); do
    log_ms=$(a logcat -d -v epoch -s HomeViewModel:D | python3 -c '
import re, sys
for line in sys.stdin:
    if "recent drop" not in line:
        continue
    match = re.search(r"(\d{10,}\.\d+)", line)
    if match:
        print(int(float(match.group(1)) * 1000))
        break
')
    [ -n "$log_ms" ] && break
    sleep 0.2
done
delta=$(( ${log_ms:-0} - t0 ))
echo "  recent card logged gone ${delta} ms after the tap (window ${t0:-?}..${t1:-?}, log ${log_ms:-none})"
# 400 ms is inside the old pause (the home screen waits 800 ms of quiet after MediaStore, on top of the scan).
check "the recent card leaves within 400 ms" test -n "$log_ms" -a "$delta" -ge 0 -a "$delta" -le 400
check "the recent card is gone from the home screen" ui waitgone "$NAME" 3
check "the test file is in the trash" test "$(trash_count ordo-e2e-recentdel)" -ge 1

# Restore is a different job from the delete. The card has to come back from that job, not from leaving the app.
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
check_or_abort "the trash screen opens" open_trash
check_or_abort "the test file is listed in the trash" scroll_to "$NAME" 12
ui tap "$NAME" nameText >/dev/null
check_or_abort "the test file is selected" ui has "1 ausgewählt|1 selected"
ui tap "Wiederherstellen|Restore" restoreButton >/dev/null
check "the restored file is back on disk" eventually 15 a shell "test -f $ROOT/$NAME"
back
check_or_abort "home is back after restore" wait_on home.HomeActivity 6
check "restoring from the trash brings the recent card back" eventually 15 eval 'scroll_to "$NAME" 6 scrollView && ui see "$NAME" nameText'

# The delete has to fail, and the screen has to rotate before the job is dismissed. The file is removed once the
# question is up, so the move to the trash fails; the same bytes are put back while the error is showing. Cancelling
# then ends the job. The card has to be there afterwards.
check_or_abort "the restored file is on the home screen" eval 'scroll_to "$NAME" 6 scrollView && ui see "$NAME" nameText'
ui longtap "$NAME" nameText >/dev/null
check_or_abort "long-press opens the file menu again" ui see "Löschen|Delete"
ui tap "Löschen|Delete" >/dev/null
check_or_abort "delete offers the trash again" ui see "In den Papierkorb|Move to trash"
a shell rm -f "$ROOT/$NAME" "$DIR/$NAME"
read -r x1 y1 x2 y2 < <(ui bounds "In den Papierkorb|Move to trash" | head -1)
[ -n "${y2:-}" ] || { fail "the trash button has no bounds"; finish; }
a shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2))
check_or_abort "the delete fails because the file is already gone" ui wait "Fehler beim Verschieben in den Papierkorb|Error while moving to trash" 8
a shell "mkdir -p $DIR && echo recent-delete > $DIR/$NAME && touch -t $stamp $DIR/$NAME"
a shell "content call --uri content://media --method scan_file --arg $ROOT/$NAME" >/dev/null 2>&1
indexed=0
for _ in $(seq 1 20); do
    indexed=$(a shell "content query --uri content://media/external/file --projection _display_name --where \"_display_name='$NAME'\"" | grep -c "$NAME" | tr -d '\r')
    [ "${indexed:-0}" -ge 1 ] && break
    sleep 0.5
done
check_or_abort "MediaStore lists the file again" test "${indexed:-0}" -ge 1
other=1
[ "${OLD_ROT:-0}" = 1 ] && other=0
a shell settings put system accelerometer_rotation 0
a shell settings put system user_rotation "$other"
# A fresh UI lookup waits for the rotated dialog without an additional fixed delay.
E2E_FAST=0 ui tap "Abbrechen|Cancel" >/dev/null
a shell settings put system user_rotation "${OLD_ROT:-0}"
a shell settings put system accelerometer_rotation "${OLD_AUTO:-1}"
sleep 2 # deliberate: rotation back, then the card has to be read again
check_or_abort "home is showing after the failed delete" wait_on home.HomeActivity 8
check "the file is on disk after the failed delete" a shell "test -f $ROOT/$NAME"
check "a failed delete during rotation brings the recent card back" eventually 15 eval 'scroll_to "$NAME" 6 scrollView && ui see "$NAME" nameText'

trash_drop ordo-e2e-recentdel
a shell rm -rf "$DIR" "$ROOT"
check "no test file left in the trash" test "$(trash_count ordo-e2e-recentdel)" = 0
finish
