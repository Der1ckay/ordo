#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=900
# Cancel a move from its notification (the "Cancel" action sends "cancel" with the job id to FileJobReceiver, which is not
# exported). Whatever the moment, every file must be whole at the source or whole at the destination, never half, and
# no ".ordo-part" file may be left. Two moments: (1) a move blocked on a name clash dialog (inside one volume), (2) in
# the middle of a big copy-and-delete onto the SD card (SKIP without a writable card).
# How the cancel is sent: first `am broadcast` to the receiver (works with adb root only: the receiver is not exported,
# and the broadcast's silence cannot be read, so the effect is: the notification is gone); otherwise, with E2E_SHADE=1,
# the notification shade is opened and Ordo's own Cancel button is tapped (only when it is the only Cancel in the shade).
# Neither possible: SKIP with the steps by hand.
# WRITES: creates /storage/emulated/0/ordo-e2e-move-cancel (and <card>/ordo-e2e-move-cancel) and removes both at the end.
. "$(dirname "$0")/lib.sh" "$@"
DIR=/storage/emulated/0/ordo-e2e-move-cancel
SRC=$DIR/src
DST=$DIR/dst
P1=ordoe2e-cn-1.txt; P2=ordoe2e-cn-2.txt; CL=ordoe2e-cn-clash.txt; BIG=ordoe2e-cn-big.bin
SD=$(mv_sd)
trap 'a shell cmd statusbar collapse >/dev/null 2>&1; mv_unrotate; a shell rm -rf "$DIR" >/dev/null 2>&1; [ -z "$SD" ] || a shell rm -rf "$SD/ordo-e2e-move-cancel" >/dev/null 2>&1' EXIT

a shell "rm -rf $DIR; mkdir -p $SRC $DST"
a shell "printf 'one-%s' $$ > $SRC/$P1; printf 'two-%s' $$ > $SRC/$P2; printf 'NEW-%s' $$ > $SRC/$CL; printf 'OLD-%s' $$ > $DST/$CL"
S1=$(mv_sum $SRC/$P1); S2=$(mv_sum $SRC/$P2); SCL=$(mv_sum $SRC/$CL); OCL=$(mv_sum $DST/$CL)
check_or_abort "the test files are in place" test -n "$S1" -a -n "$S2" -a "$SCL" != "$OCL"
# at_one_place FILE SUM: the file is whole in exactly one of the two folders (SRC, DST), with that content.
at_one_place() {
    local n=0; [ "$(mv_sum $SRC/$1)" = "$2" ] && n=$((n + 1)); [ "$(mv_sum $DST/$1)" = "$2" ] && n=$((n + 1)); [ $n = 1 ]
}
# at_one_place_sd: the big file is whole at the phone (card side absent), whole on the card (phone side gone), or whole at
# both (cancelled after the copy, before the delete); a card file of any other content is a half file.
at_one_place_sd() {
    local s d; s=$(mv_sum $SRC/$BIG); d=$(mv_sum $SDD/$BIG)
    { [ "$s" = "$SBIG" ] && { [ -z "$d" ] || [ "$d" = "$SBIG" ]; }; } || { [ -z "$s" ] && [ "$d" = "$SBIG" ]; }
}
no_part_files() { [ "$(a shell "find $DIR ${SD:+$SD/ordo-e2e-move-cancel} -name '*ordo-part*' 2>/dev/null | wc -l" | tr -d '\r')" = 0 ]; }
# job_id: id of Ordo's running move notification (= the job id: FileJobService posts it under that id), empty if none.
job_id() {
    a shell "dumpsys notification --noredact" | tr -d '\r' | awk -v pkg="$PKG" '
        /NotificationRecord\(/ { id = ""; if (match($0, "pkg=" pkg " ")) { if (match($0, / id=-?[0-9]+/)) id = substr($0, RSTART + 4, RLENGTH - 4) } }
        id != "" && /android.title=(Moving|Verschiebe)/ { print id; exit }'
}
# cancel_job ID: sends the cancel. 0 when the notification is gone afterwards, 1 when this device offers no way.
cancel_job() {
    local id=$1
    a shell am broadcast -n "$PKG/me.zhanghai.android.files.filejob.FileJobReceiver" -a cancel --ei jobId "$id" >/dev/null 2>&1
    eventually 6 eval '[ "$(job_id)" != "$id" ]' && return 0
    [ "${E2E_SHADE:-}" = 1 ] || return 1
    a shell cmd statusbar expand-notifications >/dev/null 2>&1; sleep 2
    local cancels x1 y1 x2 y2
    cancels=$(ui bounds "Abbrechen|Cancel")
    if [ "$(wc -l <<<"$cancels")" = 1 ] && [ -n "$cancels" ]; then
        read -r x1 y1 x2 y2 <<<"$cancels"
        guard; a shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2)); sleep 2
    fi
    a shell cmd statusbar collapse >/dev/null 2>&1; sleep 1
    [ "$(job_id)" != "$id" ]
}

launch

# 1. A move blocked on the name clash dialog: the two plain files are moved already, the third waits for an answer.
mv_open "$SRC"
check_or_abort "the source folder opens" ui see $CL
check_or_abort "three files are selected" mv_select $P1 $P2 $CL
mv_pick move
mv_open "$DST"
check_or_abort "the paste offer is there" mv_paste_bar move 3
ui tap action_paste >/dev/null; sleep 2; guard
check_or_abort "the job waits on the name clash dialog" mv_conflict $CL
ID=$(job_id)
if [ -z "$ID" ]; then
    echo "SKIP cancel from the notification (the job's notification was not found in dumpsys). By hand: start a move that asks about a name clash, pull the shade, tap Cancel."
elif cancel_job "$ID"; then
    pass "the job's notification is gone after the cancel"
    check "after the cancel $P1 is whole in one place" at_one_place $P1 "$S1"
    check "after the cancel $P2 is whole in one place" at_one_place $P2 "$S2"
    check "after the cancel the clashing target is not replaced" test "$(mv_sum $DST/$CL)" = "$OCL"
    check "after the cancel the clashing source is not lost" test "$(mv_sum $SRC/$CL)" = "$SCL"
    check "after the cancel the dialog of the stopped job closes" eventually 6 mv_no_dialog
    if ! mv_no_dialog; then
        # Observation: the dialog of a cancelled job stays. Answering it must not change anything on disk.
        ui tap "Ersetzen|Replace" button1 >/dev/null; sleep 3; guard
        check "answering the stale dialog with Replace changes nothing on disk" test "$(mv_sum $DST/$CL)" = "$OCL" -a "$(mv_sum $SRC/$CL)" = "$SCL"
        mv_no_dialog || { back; sleep 1; }
    fi
    check "no part file is left" no_part_files
else
    echo "SKIP cancel from the notification (the receiver is not reachable by adb here: set E2E_SHADE=1 to tap Cancel in the shade). By hand: pull the shade and tap Cancel."
    ui tap "Abbrechen|Cancel" button3 >/dev/null 2>&1; sleep 2 # the job is ended through the dialog's own Cancel, so the next part starts clean
fi
a shell "rm -rf $DST/* $SRC/*"

# 2. In the middle of a big move onto the SD card.
if [ -n "$SD" ]; then
    SDD=$SD/ordo-e2e-move-cancel; MB=300
    free_mb=$(a shell "df -k /storage/emulated/0 | tail -1" | awk '{print int($4 / 1024)}')
    if [ "${free_mb:-0}" -lt $((MB + 128)) ]; then
        echo "SKIP SD cancel (${free_mb:-?} MB free, $((MB + 128)) needed)"
    else
        a shell "mkdir -p $SDD; dd if=/dev/urandom of=$SRC/$BIG bs=1M count=$MB 2>/dev/null"
        SBIG=$(mv_sum $SRC/$BIG)
        mv_open "$SRC"
        check_or_abort "the big file is listed" ui see $BIG
        check_or_abort "it is selected" mv_select $BIG
        mv_pick move
        mv_open "$SDD"
        check_or_abort "the paste offer is there on the card" mv_paste_bar move 1
        ui tap action_paste >/dev/null
        # The copy has begun when the card's folder holds an entry (the part file); only then the job's id can be read.
        if eventually 20 eval '[ -n "$(a shell "ls -A $SDD" | tr -d "\r")" ]'; then ID=$(job_id); else ID=; fi
        if [ -z "$ID" ]; then
            echo "SKIP SD cancel (the move was over, or its notification not found, before the cancel could be sent)"
            eventually 120 eval '[ -n "$(mv_sum $SDD/$BIG)" ]'
        elif cancel_job "$ID"; then
            pass "the job's notification is gone after the cancel"
            sleep 3
            check "SD cancel: the file is whole in exactly one place (source or card)" at_one_place_sd
            check "SD cancel: no part file is left on the card or the phone" eventually 15 no_part_files
            check "SD cancel: no dialog is open" mv_no_dialog
        else
            echo "SKIP SD cancel (the receiver is not reachable by adb here: set E2E_SHADE=1)"
            eventually 120 eval '[ -n "$(mv_sum $SDD/$BIG)" ]'
        fi
    fi
else
    echo "SKIP SD cancel (no writable SD card). By hand: move a 300 MB file to the card, tap Cancel in the notification: the file is whole at the phone or whole on the card, no .ordo-part file."
fi

finish
