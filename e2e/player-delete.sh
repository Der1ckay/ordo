#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=900
# Delete from inside the players, WRITES: /storage/emulated/0/ordo-e2e-playerdel/audio holds three different WAV
# files (01-a, 02-b, 03-c) and /video three different clips made by ffmpeg on the host (the video half is SKIP without
# ffmpeg); the folder is removed at the end and so are the trash entries the run made. For each player:
#   - the middle title is opened and "Delete" is chosen (audio: toolbar overflow, video: the "More" sheet): Cancel
#     and Back leave the file where it is and the player open; "Move to trash" takes it off the disk, the trash has
#     the same bytes (MD5 of the file in .OrdoTrash/files against the original), and the player goes on with the next
#     title, which plays;
#   - the title that is now last is deleted: no next title, the player closes and the folder list is in front;
#   - the folder is opened again with its single remaining file: deleting it closes the player too.
# The files that were deleted stay out of the folder list, the others are untouched (MD5).
. "$(dirname "$0")/lib.sh" "$@"
ROOT=/storage/emulated/0/ordo-e2e-playerdel
REL=ordo-e2e-playerdel
tmp=$(mktemp -d)
cleanup() {
    a shell am force-stop "$PKG" >/dev/null 2>&1
    trash_drop "$REL"
    a shell "rm -rf $ROOT"
    rm -rf "$tmp"
}
trap cleanup EXIT
export E2E_SEE=10

dmd5() { a shell "md5sum $1" 2>/dev/null | tr -d '\r' | cut -d' ' -f1; }
# The trashed copy of NAME (from folder $1): its MD5, found through the .info file that records the old path.
trashed_md5() {
    local info base
    info=$(a shell "grep -lE '^path=(/storage/emulated/0|/sdcard)/$REL/$1/$2\$' /storage/emulated/0/.OrdoTrash/info/*.info 2>/dev/null" | tr -d '\r' | head -1)
    [ -n "$info" ] || return 1
    base=$(basename "$info" .info)
    dmd5 "/storage/emulated/0/.OrdoTrash/files/$base"
}
open_folder() {
    a shell am start -W -a android.intent.action.VIEW -d "file://$ROOT/$1" -t inode/directory \
        -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" >/dev/null
    ui wait "$2" 10
}
in_player() { on "viewer.$1.${1^}PlayerActivity"; }
list_front() { on filelist.FileListActivity; }
# run_player KIND EXT: KIND is audio or video. Names are 01-a… for audio and 01-red… for video.
delete_menu() {
    if [ "$1" = audio ]; then
        ui tap "Weitere Optionen|More options" >/dev/null; sleep 1
        ui tap "Löschen|Delete" >/dev/null
    else
        video_menu "Löschen|Delete"
    fi
    ui see "In den Papierkorb|Move to trash" button1
}
# The title now playing comes from Ordo's media session (metadata description): while the waveform animates the
# screen dump stays empty (Tab S9 Ultra, 6.12.2026).
session_title() { a shell dumpsys media_session | grep -A30 "package=$PKG" | grep -m1 -o 'description=.*' | tr -d '\r'; }
title_is() { session_title | grep -qF -- "$1"; }
playing_soon() { eventually 12 session_playing; }

run_player() {
    local kind=$1 ext=$2 n1=$3 n2=$4 n3=$5 act
    act=$kind
    local d=$ROOT/$kind
    local m1 m2 m3; m1=$(dmd5 "$d/$n1.$ext"); m2=$(dmd5 "$d/$n2.$ext"); m3=$(dmd5 "$d/$n3.$ext")

    open_folder "$kind" "$n2.$ext" || { fail "$kind: the folder opens"; return; }
    ui tap "$n2.$ext" >/dev/null
    check_or_abort "$kind: the middle title opens in Ordo's player" wait_on "viewer.$kind.${kind^}PlayerActivity" 10
    sleep 2; guard
    media_key PAUSE >/dev/null

    # Careless: Cancel, then Back with the dialog up.
    check_or_abort "$kind: Delete asks first" delete_menu "$kind"
    ui tap button2 >/dev/null; sleep 1
    check "$kind: Cancel keeps the file" eval '[ "$(dmd5 $d/$n2.$ext)" = "$m2" ]'
    check "$kind: Cancel keeps the player open on the same title" eval 'in_player $kind && title_is "$n2"'
    media_key PAUSE >/dev/null
    check_or_abort "$kind: Delete asks again" delete_menu "$kind"
    back 1.5
    check "$kind: Back closes the question only" eval 'in_player $kind && ! ui has button1'
    check "$kind: Back keeps the file" eval '[ "$(dmd5 $d/$n2.$ext)" = "$m2" ]'
    check "$kind: nothing is in the trash yet" eval '[ "$(trash_count $REL/$kind)" = 0 ]'

    # The middle title.
    media_key PAUSE >/dev/null
    check_or_abort "$kind: Delete asks once more" delete_menu "$kind"
    ui tap button1 >/dev/null
    check "$kind: the file is off the disk" eventually 15 eval '! a shell "test -e $d/$n2.$ext"'
    check "$kind: it is in the trash" eventually 10 eval '[ "$(trash_count $REL/$kind)" = 1 ]'
    check "$kind: the trashed bytes are the original's" eval '[ "$(trashed_md5 $kind $n2.$ext)" = "$m2" ]'
    check "$kind: the player is still open and shows the next title" eventually 15 eval 'in_player $kind && title_is "$n3"'
    check "$kind: the next title plays" playing_soon
    check "$kind: the others are untouched" eval '[ "$(dmd5 $d/$n1.$ext)" = "$m1" ] && [ "$(dmd5 $d/$n3.$ext)" = "$m3" ]'
    guard

    # The last title of the queue.
    media_key PAUSE >/dev/null
    check_or_abort "$kind: Delete asks for the last title" delete_menu "$kind"
    ui tap button1 >/dev/null
    check "$kind: the last file is off the disk" eventually 15 eval '! a shell "test -e $d/$n3.$ext"'
    check "$kind: it is in the trash with its bytes" eventually 10 eval '[ "$(trashed_md5 $kind $n3.$ext)" = "$m3" ]'
    check "$kind: the player closes or moves back to the first title" eventually 15 eval '! in_player $kind || title_is "$n1"'
    guard
    check "$kind: the first file is untouched" eval '[ "$(dmd5 $d/$n1.$ext)" = "$m1" ]'

    # One file left: opened from the list, then deleted.
    check_or_abort "$kind: the folder lists the remaining file only" eval 'open_folder "$kind" "$n1.$ext" && ! ui has "$n2.$ext" && ! ui has "$n3.$ext"'
    ui tap "$n1.$ext" >/dev/null
    check_or_abort "$kind: the single file opens in the player" wait_on "viewer.$kind.${kind^}PlayerActivity" 10
    sleep 2; media_key PAUSE >/dev/null
    check_or_abort "$kind: Delete asks for the only title" delete_menu "$kind"
    ui tap button1 >/dev/null
    check "$kind: the only file is off the disk" eventually 15 eval '! a shell "test -e $d/$n1.$ext"'
    check "$kind: the player closes: nothing is left to play" eventually 15 eval '! in_player $kind'
    check "$kind: Ordo shows its folder list, not the home screen of the phone" eventually 8 list_front
    check "$kind: all three are in the trash" eventually 10 eval '[ "$(trash_count $REL/$kind)" = 3 ]'
    check "$kind: the last one has its bytes in the trash" eval '[ "$(trashed_md5 $kind $n1.$ext)" = "$m1" ]'
    guard
}

# --- audio
python3 - "$tmp" <<'PY'
import pathlib, sys, wave
root = pathlib.Path(sys.argv[1])
for name, level in (("01-a", 100), ("02-b", 150), ("03-c", 200)):
    with wave.open(str(root / (name + ".wav")), "wb") as out:
        out.setnchannels(1); out.setsampwidth(1); out.setframerate(8000)
        out.writeframes(bytes([level, 256 - level]) * 240000)
PY
a shell "rm -rf $ROOT; mkdir -p $ROOT/audio $ROOT/video"
a push "$tmp/01-a.wav" "$tmp/02-b.wav" "$tmp/03-c.wav" "$ROOT/audio/" >/dev/null
launch
run_player audio wav 01-a 02-b 03-c

# --- video
if command -v ffmpeg >/dev/null; then
    for spec in 01-red:red:440 02-green:green:550 03-blue:blue:660; do
        IFS=: read -r name color hz <<<"$spec"
        ffmpeg -v error -f lavfi -i "color=c=$color:size=320x240:rate=15:duration=90" -f lavfi -i "sine=frequency=$hz:duration=90" \
            -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a aac -shortest "$tmp/$name.mp4" || echo "FAIL ffmpeg could not make $name.mp4"
    done
    a push "$tmp/01-red.mp4" "$tmp/02-green.mp4" "$tmp/03-blue.mp4" "$ROOT/video/" >/dev/null
    run_player video mp4 01-red 02-green 03-blue
else
    echo "SKIP video player delete (no ffmpeg on the host)"
fi
finish
