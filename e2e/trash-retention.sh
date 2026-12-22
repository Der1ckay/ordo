#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=1500
# --write: Settings › Trash: the retention ("Empty trash automatically") and the switch "Move deleted files to
# trash". The app judges an entry's age by "deletedAt" in its info file, not by a file's time (Trash.isExpired), and
# purges once per process start (AppInitializers.purgeExpiredTrash). So: with "After 7 days", an entry 8 days old and
# one 400 days old are gone after a restart, one 6 days old, a fresh one, and one whose files and info have a file
# time 40 days ago but a fresh deletedAt stay. With "Never" nothing goes, however old. With the trash switched off the
# two dependent rows are disabled, the entries already in the trash stay on disk and in the screen after a restart
# and after switching on again, and one of them restores byte for byte. The last step only reports (INFO) whether
# the retention still purges while the trash is off. Other entries of the device are held aside (trash-common.bash).
# WRITES: /storage/emulated/0/ordo-e2e-retention and the trash folder; the three settings are put back.
. "$(dirname "$0")/lib.sh" "$@"
. "$(dirname "$0")/trash-common.bash"
REL=ordo-e2e-retention
DIR=/storage/emulated/0/$REL
DAY=86400
ORIG_ON=on; ORIG_RET=$R30
# The retention row is disabled while the trash is off: switch on, set the retention, then the switch as it was.
trap 'set_trash_switch "$T_ENABLED" on >/dev/null 2>&1; set_retention "$ORIG_RET" >/dev/null 2>&1
      set_trash_switch "$T_ENABLED" "$ORIG_ON" >/dev/null 2>&1; trash_drop $REL; restore_rotation
      restore_foreign_trash >/dev/null 2>&1 || echo "WARNING: entries of the trash are still in <volume>/$HOLD_NAME"; a shell "rm -rf $DIR"' EXIT
a shell "rm -rf $DIR; mkdir -p $DIR"
check_or_abort "other entries of the trash are held aside" hold_foreign_trash
launch
check_or_abort "the trash settings open" open_trash_settings
ui checked "$T_ENABLED" || ORIG_ON=off
ORIG_RET=$(current_retention) || ORIG_RET=$R30
check "the retention row shows one of the four choices" test -n "$ORIG_RET"
check_or_abort "'After 7 days' can be chosen" set_retention "$R7"

# --- 7 days: age comes from deletedAt ------------------------------------------------------------------------------
OLD=$(mk_entry $REL old-8d.txt $((8 * DAY)))
ANC=$(mk_entry $REL ancient-400d.txt $((400 * DAY)))
NEW=$(mk_entry $REL new-6d.txt $((6 * DAY)))
FRESH=$(mk_entry $REL fresh.txt 60)
TOUCHED=$(mk_entry $REL touched-40d.txt 60)
stamp=$(date -d '40 days ago' +%Y%m%d%H%M.%S)
a shell "touch -t $stamp $TRASH/files/$TOUCHED $TRASH/info/$TOUCHED.info"
check_or_abort "five own entries are in the trash before the restart" entries_alive $OLD $ANC $NEW $FRESH $TOUCHED
launch
check "an entry 8 days old is purged after a restart" eventually 25 entries_gone $OLD
check "an entry 400 days old is purged after a restart" eventually 25 entries_gone $ANC
sleep 4 # deliberate: the purge is one background pass; what must NOT go is checked after it ran
check "an entry 6 days old stays (limit 7)" entries_alive $NEW
check "a fresh entry stays" entries_alive $FRESH
check "an entry with a file time of 40 days ago but a fresh deletedAt stays" entries_alive $TOUCHED
check_or_abort "the trash screen opens" open_trash
check "the screen lists the three that stayed" eval 'ui wait fresh.txt 8 >/dev/null && ui has new-6d.txt nameText && ui has touched-40d.txt nameText'
check "the screen does not list the purged ones" eval '! ui has old-8d.txt nameText && ! ui has ancient-400d.txt nameText'

# --- Never: nothing goes -------------------------------------------------------------------------------------------
check_or_abort "'Never' can be chosen" set_retention "$R0"
ANC2=$(mk_entry $REL ancient-1000d.txt $((1000 * DAY)))
launch
sleep 8 # deliberate: nothing happens is only believable after the purge pass had time to run
check "Never: an entry 1000 days old stays after a restart" entry_alive $ANC2
check "Never: the others stay too" entries_alive $NEW $FRESH $TOUCHED

# --- switched off: the entries stay ----------------------------------------------------------------------------------
check_or_abort "the trash switch turns off" set_trash_switch "$T_ENABLED" off
check "off: 'Delete permanently' offer row is disabled" ui disabled "$T_OFFER"
check "off: the retention row is disabled" ui disabled "$T_RETENTION"
check "off: the entries are still on disk" entries_alive $ANC2 $NEW $FRESH $TOUCHED
launch
sleep 4 # deliberate: a purge or a delete that the switch should not cause would have run by now
check "off: the entries are still on disk after a restart" entries_alive $ANC2 $NEW $FRESH $TOUCHED
check_or_abort "off: the trash screen still opens" open_trash
check "off: the screen still lists the entries" eval 'ui wait fresh.txt 8 >/dev/null && ui has new-6d.txt nameText && ui has ancient-1000d.txt nameText'
ui tap fresh.txt nameText >/dev/null
check_or_abort "off: one entry is selected" ui see "1 ausgewählt|1 selected"
ui tap "Wiederherstellen|Restore" restoreButton >/dev/null
check "off: restore puts the file back, byte for byte" eventually 20 eval \
    '[ "$(a shell "cat $DIR/fresh.txt" | tr -d "\r")" = "ordo-e2e-trash fresh.txt" ]'
check "off: restore removed the entry from the trash" eventually 20 entry_gone $FRESH
check "off: the other entries stay" entries_alive $ANC2 $NEW $TOUCHED
check_or_abort "the trash switch turns on again" set_trash_switch "$T_ENABLED" on
check "on again: the dependent rows are enabled" eval '! ui disabled "$T_OFFER" && ! ui disabled "$T_RETENTION"'
check "on again: the entries are still on disk" entries_alive $ANC2 $NEW $TOUCHED

# --- report only: does the retention purge while the trash is off? ----------------------------------------------------
set_retention "$R7" >/dev/null 2>&1
OFFOLD=$(mk_entry $REL off-old-9d.txt $((9 * DAY)))
set_trash_switch "$T_ENABLED" off >/dev/null 2>&1
launch
if eventually 25 entry_gone $OFFOLD; then
    echo "INFO retention 7 days, trash switched off: an entry 9 days old WAS purged after a restart (the greyed-out setting still acts)"
else
    echo "INFO retention 7 days, trash switched off: an entry 9 days old was kept after a restart"
fi
guard
finish
