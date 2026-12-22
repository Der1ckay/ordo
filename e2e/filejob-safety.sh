#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=900
# File jobs lose nothing (night). Only with FARM_NIGHT=1 or E2E_FILEJOB=1, otherwise SKIP. WRITES: creates
# /storage/emulated/0/.ordo-e2e-filejob-<seed>-<time>-<pid> with files of seeded names (FILEJOB_SEED, default 71) and contents, copies, moves and
# trashes them through Ordo's UI, name clashes included, and force-stops the app in the middle of a copy-replace, a
# move and a delete. Then adb checks by MD5: no file lost, no clashing file replaced without a "Replace", no half
# file under a real name, everything in the trash comes back. The folder and exactly its own trash entries are
# removed at the end, also on Ctrl-C. Nothing else on the device is touched: the folder name is unique per run
# (.ordo-e2e-filejob-<seed>-<time>-<pid>), FILEJOB_SEED must be digits only (else abort), each stop waits for proof on the
# device that the job is mid-run (else FAIL), the run aborts if it exists, holds a marker file with the run id, is deleted only
# if the marker matches, and only trash entries with a file name this run created are removed.
# The path is the volume's real one (a path spelled /sdcard/… has its own test, trash-alias.sh). Every dialog is
# read before it is answered: one that is not the expected question (above all "will be deleted permanently" where
# the trash was meant) is closed with Back, fails and ends the run.
. "$(dirname "$0")/lib.sh" "$@"
[ "${FARM_NIGHT:-}" = 1 ] || [ "${E2E_FILEJOB:-}" = 1 ] || { echo "SKIP filejob-safety (night only: FARM_NIGHT=1 or E2E_FILEJOB=1)"; exit 0; }

SEED=${FILEJOB_SEED:-71}
case $SEED in ''|*[!0-9]*) echo "ABORT filejob-safety: FILEJOB_SEED must be digits only (^[0-9]+\$), nothing touched"; exit 1 ;; esac
[ ${#SEED} -le 9 ] || { echo "ABORT filejob-safety: FILEJOB_SEED has more than 9 digits, nothing touched"; exit 1; }
PREFIX=/storage/emulated/0/.ordo-e2e-filejob-
RUN_ID="$SEED-$(date +%Y%m%d%H%M%S)-$$"
REL=.ordo-e2e-filejob-$RUN_ID
DIR=$PREFIX$RUN_ID
MARKER=$DIR/.ordo-e2e-run
DEVTAR=/data/local/tmp/.ordo-e2e-filejob-$RUN_ID.tar # run-unique: never a foreign file
CREATED=0
BIG_MB=64 # measured on the emulator (02.12.2026): 64 MiB copy in 0.2 s, a force-stop lands 0.04 s after the part file is seen
N_MOVE=120 # a move inside one volume is one rename per file (5 ms each): only many files have a middle
N_TRASH=40
STOP_PID=
TMP=$(mktemp -d)
# Removes only trash entries of this run's folder whose file name this run created ($TMP/names).
trash_drop_own() {
    [ -s "$TMP/names" ] || return 0
    a shell "cd /storage/emulated/0/.OrdoTrash/info 2>/dev/null || exit 0; for i in \$(grep -lE '$(trash_pattern "$REL")' *.info); do
        p=\$(grep -h '^path=' \$i); n=\${p##*/}
        case ' $(tr '\n' ' ' < "$TMP/names") ' in *\" \$n \"*) rm -rf ../files/\${i%.info} \$i;; esac; done" >/dev/null 2>&1
}
cleanup() {
    [ -z "$STOP_PID" ] || kill "$STOP_PID" 2>/dev/null
    if [ "$CREATED" = 1 ] && [[ "$DIR" == "$PREFIX"* ]] && [[ "$RUN_ID" =~ ^[0-9]+-[0-9]{14}-[0-9]+$ ]] \
        && [ "$(a shell "cat $MARKER 2>/dev/null" | tr -d '\r')" = "$RUN_ID" ]; then
        a shell "rm -rf $DIR; rm -f $DEVTAR" >/dev/null 2>&1
        trash_drop_own
    fi
    rm -rf "$TMP"
}
trap cleanup EXIT

# Seeded names and contents, packed on the host (names look like ordoe2e-3f9a1c-<time>-<pid>.dat: unique per run, so no foreign
# trash entry shares a name; the same seed gives the same contents). manifest: "<md5> <folder>/<name>" for everything that must survive.
python3 - "$TMP" "$SEED" "$N_TRASH" "${RUN_ID#*-}" "$N_MOVE" <<'PY'
import hashlib, io, random, sys, tarfile
tmp, seed = sys.argv[1], int(sys.argv[2])
rnd = random.Random(seed)
def name(): return "ordoe2e-%06x-%s.dat" % (rnd.getrandbits(24), sys.argv[4])
def blob(): return rnd.randbytes(rnd.randint(2048, 9000))
files = {}
for _ in range(4): files["copysrc/" + name()] = blob()
clash = list(files)[:2]
for c in clash: files["copydst/" + c.split("/")[1]] = blob() # old targets with other content
files["copydst/" + name()] = blob()                            # a bystander
for _ in range(int(sys.argv[3])): files["trash/" + name()] = blob()
for _ in range(int(sys.argv[5])): files["mvsrc/" + name()] = blob()
with tarfile.open(tmp + "/files.tar", "w") as out:
    for path, data in files.items():
        info = tarfile.TarInfo(path); info.size = len(data); out.addfile(info, io.BytesIO(data))
with open(tmp + "/manifest", "w") as m:
    for path, data in files.items(): m.write(hashlib.md5(data).hexdigest() + " " + path + "\n")
PY
awk '{n=split($2, a, "/"); print a[n]}' "$TMP/manifest" > "$TMP/names"
echo ordoe2e-big.bin >> "$TMP/names"
[ "$(sort "$TMP/names" | uniq -d | wc -l)" = 2 ] || { echo "ABORT filejob-safety: the seeded names clash beyond the two meant to, nothing touched"; exit 1; }
[ -n "$(a shell "ls -d /storage/emulated/0/Android 2>/dev/null" | tr -d '\r')" ] || { echo "ABORT filejob-safety: /storage/emulated/0 is not this device's storage, nothing touched"; exit 1; }
free_mb=$(a shell "df -k /storage/emulated/0 | tail -1" | awk '{print int($4 / 1024)}')
[ "${free_mb:-0}" -ge $((BIG_MB * 2 + 64)) ] || { echo "ABORT filejob-safety: ${free_mb:-?} MB free, $((BIG_MB * 2 + 64)) needed, nothing touched"; exit 1; }
if [ -n "$(a shell "ls -d $DIR 2>/dev/null" | tr -d '\r')" ]; then
    echo "ABORT filejob-safety: $DIR already exists, nothing touched"; exit 1
fi
if [ -n "$(a shell "ls -d $DEVTAR 2>/dev/null" | tr -d '\r')" ]; then
    echo "ABORT filejob-safety: $DEVTAR already exists, nothing touched"; exit 1
fi
a shell "mkdir $DIR" || { echo "ABORT filejob-safety: cannot create $DIR"; exit 1; }
CREATED=1
a shell "echo $RUN_ID > $MARKER; mkdir -p $DIR/bigcopy/src $DIR/bigcopy/dst $DIR/mvdst"
a push "$TMP/files.tar" "$DEVTAR" >/dev/null
a shell "tar -xf $DEVTAR -C $DIR"; a shell "rm -f $DEVTAR"
a shell "dd if=/dev/urandom of=$DIR/bigcopy/src/ordoe2e-big.bin bs=1M count=$BIG_MB 2>/dev/null"
a shell "dd if=/dev/urandom of=$DIR/bigcopy/dst/ordoe2e-big.bin bs=1M count=1 2>/dev/null"

sum() { a shell "md5sum $1 2>/dev/null" | awk '{print $1}'; }
man() { awk -v p="$1" '$2 == p { print $1 }' "$TMP/manifest"; }
count() { a shell "ls $DIR/$1 2>/dev/null | wc -l" | tr -d '\r'; }
# sums FOLDER...: "<md5> <folder>/<name>" of every file in these folders of the test, in one device call.
sums() { a shell "cd $DIR && for d in $*; do md5sum \$d/* 2>/dev/null; done" | tr -d '\r' | awk '{print $1, $2}'; }
SRC_NAMES=$(awk '{print $2}' "$TMP/manifest" | grep '^copysrc/')
DST_NAMES=$(awk '{print $2}' "$TMP/manifest" | grep '^copydst/')
CLASH=$(head -2 <<<"$SRC_NAMES")
TRASH_NAMES=$(awk '{print $2}' "$TMP/manifest" | grep '^trash/')
OWN_TRASH=$(sed 's|.*/||' <<<"$TRASH_NAMES" | paste -sd'|') # every own trash name, as one ui.py target
BIG_SUM=$(sum $DIR/bigcopy/src/ordoe2e-big.bin); BIG_OLD=$(sum $DIR/bigcopy/dst/ordoe2e-big.bin)
check "the test files are in place" test "$(a shell "find $DIR -type f | wc -l" | tr -d '\r')" = $(($(wc -l < "$TMP/manifest") + 3)) # plus the marker and the two big files
check "the test files were written right" test "$(sums copysrc copydst trash mvsrc | sort)" = "$(sort "$TMP/manifest")"

# Every trash entry of this test whose file is there: "<md5> path=<original path>".
trashed() {
    a shell "cd /storage/emulated/0/.OrdoTrash 2>/dev/null || exit 0; for i in \$(grep -lE '$(trash_pattern "$REL")' info/*.info); do
        id=\${i#info/}; id=\${id%.info}; [ -e files/\$id ] && echo \$(md5sum files/\$id | cut -d' ' -f1) \$(grep -h '^path=' \$i); done" | tr -d '\r'
}
# The trash entries that are not this test's (other files of the device), "<id> <file if there>": they must all
# still be there at the end.
foreign_trash() {
    a shell "cd /storage/emulated/0/.OrdoTrash 2>/dev/null || exit 0; for i in \$(grep -LE '$(trash_pattern "$REL")' info/*.info 2>/dev/null); do
        id=\${i#info/}; id=\${id%.info}; echo \$id \$(ls -d files/\$id 2>/dev/null); done" | tr -d '\r' | sort
}

# first_row: the first file row on screen, if it is one of this test's files (Ordo sorts names its own way).
first_row() { local n; n=$(ui texts | awk -F'|' '$2 == "nameText" { print $1; exit }'); grep -qxF "$n" "$TMP/names" && echo "$n"; }
open_dir() {
    a shell am start -W -a android.intent.action.VIEW -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" \
        -d "file://$DIR/$1" >/dev/null; sleep 2; guard
}
# select_all NAME N: selects NAME, then all, and goes on only when the bar counts exactly the N files of the folder.
select_all() {
    ui longtap "$1" >/dev/null; sleep 1
    if [ "$2" != 1 ]; then ui tap selectionMoreButton >/dev/null; ui tap "Alles auswählen|Select all" >/dev/null; sleep 1; fi
    check_or_abort "$2 file(s) are selected" ui see "$2 ausgewählt|$2 selected"
}
# pick copy|move: the selection bar's own button for it, by id and label.
pick() {
    if [ "$1" = copy ]; then ui tap "Kopieren|Copy" selectionCopyButton >/dev/null; else ui tap "Verschieben|Move" selectionMoveButton >/dev/null; fi
    sleep 1
}
# paste_offered copy|move N: the paste bar (it replaces the selection bar after Copy or Move and stays while another
# folder is opened) offers exactly that for N files. Its button is action_paste.
paste_offered() {
    local t label="copy here|hierher kopieren"; [ "$1" = copy ] || label="move here|hierher verschieben"
    ui wait action_paste 5 >/dev/null 2>&1; t=$(ui texts)
    grep -qiE "^($label)\|action_paste\|" <<<"$t" && grep -qE "^$2 (selected|ausgewählt)\|" <<<"$t"
}
# clash_name: the file the open name clash dialog asks about (empty when that dialog is not open).
clash_name() {
    ui wait targetNameText 5 >/dev/null 2>&1 || return 0
    ui texts | sed -nE 's/^Replace file “(.*)”\?\|alertTitle\|$/\1/p; s/^Datei "(.*)" überschreiben\?\|alertTitle\|$/\1/p'
}
# refuse WHAT: a dialog that is not the one this step expects is closed with Back, never answered; the run ends.
refuse() {
    local t; t=$(ui texts | tr '\n' ' ' | cut -c1-300)
    back
    fail "$1 (closed with Back, not answered). On screen: $t"
    echo "ABORT: $1"; finish
}
# trash_asked N [NAME]: the open dialog asks to move exactly these N files to the trash (NAME when N is 1) and its
# confirming button says so. The other delete dialog ("… can't be moved to trash and will be deleted permanently",
# OK/Cancel) never passes: confirming it would delete the test's files for good and look like data loss.
trash_asked() {
    local t want="Move $1 items to trash\?|$1 Elemente in den Papierkorb verschieben\?"
    [ "$1" != 1 ] || want="Move “$2” to trash\?|„$2“ in den Papierkorb verschieben\?"
    ui wait button1 5 >/dev/null 2>&1; t=$(ui texts)
    grep -qE "^($want)\|message\|" <<<"$t" && grep -qE "^(Move to trash|In den Papierkorb)\|button1\|" <<<"$t" &&
        ! grep -qiE "permanently\.|endgültig gelöscht" <<<"$t"
}
# trash_folder: selects all that is left in the trash folder, asks to delete and reads the dialog; button1 is not tapped yet.
trash_folder() {
    local n first; n=$(count trash)
    open_dir trash; first=$(first_row)
    check_or_abort "the trash test folder opens" test -n "$first"
    select_all "$first" "$n"
    ui tap "Löschen|Delete" selectionDeleteButton >/dev/null; sleep 1; guard
    if trash_asked "$n" "$first"; then pass "the delete dialog asks to move $n file(s) to the trash"
    else refuse "the delete dialog is not the question to move $n file(s) to the trash"; fi
}

# arm_stop CONDITION: starts a watcher on the device that force-stops the app in the same device call the moment
# CONDITION (a shell test that is only true while the job is running) holds. It is armed before the tap that starts
# the job: these jobs are over in 0.2-0.5 s, sooner than a tap returns. stopped_midrun: waits for it; false when the
# condition never held, i.e. the job was not seen running.
arm_stop() {
    a shell "i=0; while [ \$i -lt 1500 ]; do if $1; then am force-stop $PKG; echo SEEN; break; fi; i=\$((i+1)); sleep 0.01; done" > "$TMP/stop" &
    STOP_PID=$!; sleep 1
}
stopped_midrun() {
    wait "$STOP_PID"; STOP_PID=
    a shell am force-stop "$PKG"; sleep 1
    grep -q SEEN "$TMP/stop"
}
# launch empties the crash log: what crashed before it is counted first.
relaunch() {
    [ "$(crashes)" = 0 ] || { fail "no crash before this restart"; crash_report | sed 's/^/    /'; }
    launch
}

launch

# 1. Copy with name clashes: every clash is answered "Skip", so the old targets must stay byte for byte.
open_dir copysrc
check_or_abort "the source folder opens" ui see "$(head -1 <<<"$SRC_NAMES" | cut -d/ -f2)"
select_all "$(head -1 <<<"$SRC_NAMES" | cut -d/ -f2)" 4
pick copy
open_dir copydst
check_or_abort "paste is offered: copy here, 4 files" paste_offered copy 4
ui tap action_paste >/dev/null
asked=""
for _ in 1 2 3; do
    n=$(clash_name); [ -n "$n" ] || break
    grep -qx "copysrc/$n" <<<"$CLASH" && ! grep -qx "$n" <<<"$asked" && ui has "Überspringen|Skip" button2 ||
        refuse "an unexpected name clash dialog (for '$n')"
    asked=$(printf '%s\n%s' "$asked" "$n")
    ui tap button2 >/dev/null; sleep 1
done
check "exactly the two clashing files were asked about" test "$(grep -c . <<<"$asked")" = 2
new=$(grep -vxF "$CLASH" <<<"$SRC_NAMES" | head -1)
eventually 10 eval '[ -n "$(sum "$DIR/copydst/${new#*/}")" ]'; sleep 1
for n in $SRC_NAMES; do
    if grep -qx "$n" <<<"$CLASH"; then
        check "skipped clash ${n#*/}: the old file stays" test "$(sum "$DIR/copydst/${n#*/}")" = "$(man "copydst/${n#*/}")"
    else
        check "new file ${n#*/} was copied intact" test "$(sum "$DIR/copydst/${n#*/}")" = "$(man "$n")"
    fi
    check "source ${n#*/} is untouched" test "$(sum "$DIR/$n")" = "$(man "$n")"
done
bystander=$(grep -vxFf <(sed 's/^copysrc/copydst/' <<<"$SRC_NAMES") <<<"$DST_NAMES")
check "the bystander is untouched" test "$(sum "$DIR/$bystander")" = "$(man "$bystander")"

# 2. Copy-replace, replace allowed, app stopped in the middle: the target is the old or the new file, never a part.
open_dir bigcopy/src
select_all ordoe2e-big.bin 1
pick copy
open_dir bigcopy/dst
check_or_abort "paste is offered: copy here, 1 file" paste_offered copy 1
ui tap action_paste >/dev/null
[ "$(clash_name)" = ordoe2e-big.bin ] && ui has "Ersetzen|Replace" button1 || refuse "the replace dialog for ordoe2e-big.bin did not come"
pass "the replace dialog asks first"
# (ls fails when one of two patterns matches nothing, so its output decides)
arm_stop "ls $DIR/bigcopy/dst/.*.ordo-part* $DIR/bigcopy/dst/.ordo-part-* 2>/dev/null | grep -q ."
ui tap button1 >/dev/null
check "the copy was running when the app was stopped (part file seen)" stopped_midrun
got=$(sum $DIR/bigcopy/dst/ordoe2e-big.bin)
check "after the stop the target is whole: the old or the new file" test "$got" = "$BIG_OLD" -o "$got" = "$BIG_SUM"
if [ "$got" = "$BIG_OLD" ]; then echo "INFO the stopped replace left the old target"; else echo "INFO the stopped replace did not leave the old target"; fi
check "the copy's source is untouched" test "$(sum $DIR/bigcopy/src/ordoe2e-big.bin)" = "$BIG_SUM"

# 3. Move of many files, app stopped in the middle: each file is whole in the source or the target. (One big file
# has no middle here: inside one volume Ordo moves by rename, and a device with one volume has no other target.)
relaunch
open_dir mvsrc; first=$(first_row)
check_or_abort "the move's source folder opens" test -n "$first"
select_all "$first" "$N_MOVE"
pick move
open_dir mvdst
check_or_abort "paste is offered: move here, $N_MOVE files" paste_offered move "$N_MOVE"
arm_stop "n=\$(ls $DIR/mvdst | wc -l); [ \$n -gt 0 ] && [ \$n -lt $N_MOVE ]"
ui tap action_paste >/dev/null
check "the move was running when the app was stopped (some, not all files in the target)" stopped_midrun
moved=$(count mvdst)
check "the move had neither finished nor not started at the stop" test "$moved" -ge 1 -a "$moved" -lt "$N_MOVE"
echo "INFO the stopped move left $moved of $N_MOVE files in the target"
# per file: is it there with its own content; any other content under a test name is a half or wrong file
lost=$(sums mvsrc mvdst | sed 's|^\([0-9a-f]*\) mvdst/|\1 mvsrc/|' | awk '
    NR == FNR { if ($2 ~ /^mvsrc\//) want[$2] = $1; next }
    { if (want[$2] == $1) seen[$2]++; else print "wrong content: " $2 }
    END { for (p in want) if (!seen[p]) print "lost: " p }' "$TMP/manifest" -)
check "after the stopped move every file is whole in the source or the target" test -z "$lost"
[ -z "$lost" ] || head -5 <<<"$lost" | sed 's/^/    /'

# 4. Delete to the trash, app stopped right after the confirmation: each file is in its folder or in the trash.
relaunch
trash_folder
arm_stop "[ \$(ls $DIR/trash | wc -l) -lt $N_TRASH ]"
ui tap button1 >/dev/null
check "the delete was running when the app was stopped (some, not all files gone from the folder)" stopped_midrun
left_n=$(count trash)
check "the delete had neither finished nor not started at the stop" test "$left_n" -ge 1 -a "$left_n" -lt "$N_TRASH"
echo "INFO the stopped delete left $left_n of $N_TRASH files in the folder"
in_folder=$(sums trash); in_trash=$(trashed)
for n in $TRASH_NAMES; do
    grep -qx "$(man "$n") $n" <<<"$in_folder" || grep -q "^$(man "$n") path=.*/$REL/$n\$" <<<"$in_trash" ||
        fail "${n#*/} is in neither its folder nor the trash"
done

# What the stop left in the folder goes to the trash now, without a stop, so all files are in the trash.
relaunch
if [ "$(count trash)" != 0 ]; then
    trash_folder
    ui tap button1 >/dev/null
    eventually 20 eval '[ "$(count trash)" = 0 ]'
fi
check "nothing is left in the folder" test "$(count trash)" = 0
in_trash=$(trashed)
for n in $TRASH_NAMES; do
    check "${n#*/} is in the trash with its own content" grep -q "^$(man "$n") path=.*/$REL/$n\$" <<<"$in_trash"
done

# 5. The trash gives everything back: through Ordo's trash screen, to their own places, byte for byte. The screen is
# not exported, so it is opened as a user does: side menu > Trash.
foreign=$(foreign_trash)
relaunch
ui tap menuButton >/dev/null; sleep 1
for _ in 1 2 3 4 5 6; do ui has "Papierkorb|Trash" titleText && break; scroll_in up titleText; done
ui tap "Papierkorb|Trash" titleText >/dev/null
check_or_abort "the trash screen opens" wait_on trash.TrashActivity 5
# The trash is global ("Select all" would restore other files' entries too): only rows with a run-unique name of
# this test are selected, a screenful at a time, and Restore is tapped only when the bar counts exactly those.
restore_own() {
    local before rows x1 y1 x2 y2 bar taps k misses=0
    while before=$(trashed | wc -l); [ "$before" != 0 ]; do
        rows=$(ui bounds "$OWN_TRASH" nameText)
        if [ -z "$rows" ]; then
            misses=$((misses + 1)); [ $misses -le 8 ] && scroll_in up && continue
            fail "the trash screen does not list this test's $before entries"; return 1
        fi
        read -r x1 y1 x2 y2 <<<"$rows"
        guard; a shell input swipe $(((x1 + x2) / 2)) $(((y1 + y2) / 2)) $(((x1 + x2) / 2)) $(((y1 + y2) / 2)) 900; sleep 1
        bar=$(ui bounds restoreButton | awk '{print $2; exit}')
        [ -n "$bar" ] && ui has "1 ausgewählt|1 selected" || { back; fail "a long tap on an own trash entry did not select exactly it"; return 1; }
        # the other own rows, but none near the bar: its Restore and "Delete permanently" lie over the last rows
        taps=$(ui bounds "$OWN_TRASH" nameText | awk -v first="$y1" -v bar="$bar" '$2 != first && $4 + 150 < bar { printf "input tap %d %d; ", ($1 + $3) / 2, ($2 + $4) / 2 }')
        k=$(($(grep -o tap <<<"$taps" | wc -l) + 1))
        [ -z "$taps" ] || { guard; a shell "$taps"; sleep 0.5; }
        ui has "$k ausgewählt|$k selected" && ui has "Wiederherstellen|Restore" restoreButton ||
            { back; fail "the trash screen did not select exactly the $k own entries tapped"; return 1; }
        ui tap restoreButton >/dev/null
        eventually 20 eval '[ "$(trashed | wc -l)" = $((before - k)) ]' || { fail "restoring $k entries did not take exactly them out of the trash"; return 1; }
    done
}
restore_own
back
back_there=$(sums trash)
for n in $TRASH_NAMES; do
    check "restored ${n#*/} is back at its place" grep -qx "$(man "$n") $n" <<<"$back_there"
done
check "nothing else appeared in the folder" test "$(count trash)" = "$N_TRASH"
check "no own entry is left in the trash" test "$(trashed | wc -l)" = 0
check "the other trash entries of the device are all still there" test -z "$(comm -23 <(echo "$foreign") <(foreign_trash))"
parts=$(a shell "find $DIR -name '*.ordo-part*'" | tr -d '\r')
check "no left-over part files" test -z "$parts"
[ -z "$parts" ] || a shell "ls -la $parts" | sed 's/^/    /'
finish
