#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# --write: three findings of one device run (issue #244). Creates /storage/emulated/0/ordo-e2e-alias with 24 tiny
# files and opens it as another app's link does, spelled /sdcard/…: the paste button reads "Copy here" in normal
# writing, deleting offers the trash and records the real path, and in the trash, with a row selected, the last row
# ends above the bar "Restore / Delete permanently". One own entry is restored through the screen and compared by
# MD5. The trash is global: only an own row is ever selected, Restore is tapped only while the bar counts 1, and
# the folder and the trash entries that came from it are removed at the end. Other entries stay untouched.
. "$(dirname "$0")/lib.sh" "$@"
REL=ordo-e2e-alias
DIR=/storage/emulated/0/$REL
N=24 # 24 rows of 58 dp: the trash scrolls on every screen, even when it holds nothing else
trap 'trash_drop $REL; a shell "rm -rf $DIR"' EXIT
a shell "rm -rf $DIR; mkdir -p $DIR && cd $DIR && for i in \$(seq -w 1 $N); do echo ordo-e2e-alias \$i > ordo-alias-\$i.txt; done"
before=$(a shell "cd $DIR && md5sum *" | tr -d '\r')
real_entries() { a shell "grep -l '^path=$DIR/ordo-alias-' /storage/emulated/0/.OrdoTrash/info/*.info 2>/dev/null | wc -l" | tr -d '\r'; }
launch
a shell am start -W -a android.intent.action.VIEW -d "file:///sdcard/$REL" -t inode/directory \
    -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" >/dev/null
check_or_abort "the folder opens through /sdcard" ui wait ordo-alias-01.txt 8; guard

ui longtap ordo-alias-01.txt >/dev/null; sleep 1
ui tap "Kopieren|Copy" selectionCopyButton >/dev/null
ui wait action_paste 5 >/dev/null
check "the paste button is in normal writing" eval 'ui texts | grep -qE "^(Copy here|Hierher kopieren)\|action_paste\|"'
ui tap "Schließen|Close" >/dev/null; sleep 1

ui longtap ordo-alias-01.txt >/dev/null; sleep 1
ui tap selectionMoreButton >/dev/null; ui tap "Alles auswählen|Select all" >/dev/null; sleep 1
ui tap selectionDeleteButton >/dev/null; sleep 1
t=$(ui texts)
# Anything but the trash question (above all "will be deleted permanently") is closed with Back, never answered.
if grep -qE "^(Move $N items to trash\?|$N Elemente in den Papierkorb verschieben\?)\|message\|" <<<"$t" &&
    grep -qE "^(Move to trash|In den Papierkorb)\|button1\|" <<<"$t"; then
    pass "deleting through /sdcard offers the trash"
else
    fail "deleting through /sdcard offers the trash"; back; echo "ABORT: not the trash question"; finish
fi
ui tap button1 >/dev/null
check "the trash records the real path of all $N files" eventually 20 eval '[ "$(real_entries)" = $N ]'

# The trash screen is not exported, so it is opened as a user does: side menu > Trash.
launch
ui tap menuButton >/dev/null; sleep 1
for _ in 1 2 3 4 5 6; do ui has "Papierkorb|Trash" titleText && break; scroll_in up titleText; done
ui tap "Papierkorb|Trash" titleText >/dev/null
check_or_abort "the trash screen opens" wait_on trash.TrashActivity 5
own=$(ui texts | awk -F'|' '$2 == "nameText" { print $1; exit }')
[[ $own == ordo-alias-??.txt ]] || { fail "the newest trash entry is not this test's ($own)"; finish; }
ui tap "$own" nameText >/dev/null; sleep 1
check_or_abort "one own entry is selected" ui has "1 ausgewählt|1 selected"
# To the end of the list, however long the device's trash is (given up after 60 swipes: SKIP).
last=; end=0
for _ in $(seq 60); do
    scroll_in up
    now=$(ui texts | awk -F'|' '$2 == "nameText" { n = $1 } END { print n }')
    [ "$now" = "$last" ] && { end=1; break; }; last=$now
done
if [ $end = 1 ]; then
    row=$(ui bounds descriptionText | awk '$4 > m { m = $4 } END { print m + 0 }')
    bar=$(ui bounds restoreDeleteBar | awk '{ print $2; exit }')
    check "the last trash row ends above the selection bar ($row <= $bar)" test "$row" -le "${bar:-0}"
else
    echo "SKIP the last trash row ends above the selection bar (the trash did not end within 60 swipes)"
fi
if ui has "1 ausgewählt|1 selected"; then
    ui tap "Wiederherstellen|Restore" restoreButton >/dev/null
    check "the restored file is back in its folder, byte for byte" eventually 20 eval \
        '[ "$(a shell "md5sum $DIR/$own" | tr -d "\r" | sed "s|$DIR/||")" = "$(grep " $own\$" <<<"$before")" ]'
else
    fail "the selection changed while scrolling: nothing restored"
fi
back
finish
