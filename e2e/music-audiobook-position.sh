#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: needs=shots timeout=900
# An audiobook keeps its own position (#271), WRITES: a silent 21-minute WAV (long-form by its length) in one folder
# and a 30-s WAV in another under /storage/emulated/0, removed afterwards. Play the long file, seek to three
# quarters, pause; play the other file; open the long one again: it goes on at the stored position and says
# "Continues at ..." with "From the beginning". The same after the app was killed. "From the beginning" seeks to
# 0 and playback goes on there. The short file starts at 0. A 12-s file in the book's folder that sorts first runs into
# the long file by itself: it starts near 0, not at its stored position. Positions come from `dumpsys media_session`.
. "$(dirname "$0")/lib.sh" "$@"
BOOK_DIR=/storage/emulated/0/ordo-e2e-book
SONG_DIR=/storage/emulated/0/ordo-e2e-song
tmp=$(mktemp -d); trap 'a shell "rm -rf $BOOK_DIR $SONG_DIR /sdcard/ordo-e2e-ui.xml"; rm -rf "$tmp"' EXIT
python3 - "$tmp" <<'PY'
import pathlib, sys, wave
root = pathlib.Path(sys.argv[1])
for name, seconds in (("book.wav", 21 * 60), ("song.wav", 30), ("a-intro.wav", 12)):
    with wave.open(str(root / name), "wb") as out:
        out.setnchannels(1); out.setsampwidth(1); out.setframerate(8000)
        out.writeframes(bytes([128]) * 8000 * seconds)
PY
a shell "rm -rf $BOOK_DIR $SONG_DIR; mkdir -p $BOOK_DIR $SONG_DIR"
a push "$tmp/book.wav" "$BOOK_DIR/" >/dev/null
a push "$tmp/song.wav" "$SONG_DIR/" >/dev/null
a push "$tmp/a-intro.wav" "$BOOK_DIR/" >/dev/null
# The file names are the same in every run, so an earlier run's positions would still apply: start from none.
a shell am force-stop "$PKG"
is_debuggable && a shell "run-as $PKG rm -f shared_prefs/audio_long_form_positions.xml"
wake; grant; a logcat -b crash -c
pos() { a shell dumpsys media_session | grep -A25 "package=$PKG" | grep -m1 "position=" | grep -o "position=[0-9]*" \
    | head -1 | cut -d= -f2; }
playing() { a shell dumpsys media_session | grep -A25 "package=$PKG" | grep -q "state=PLAYING"; }
on_screen() {
    a shell rm -f /sdcard/ordo-e2e-ui.xml
    a shell uiautomator dump /sdcard/ordo-e2e-ui.xml >/dev/null 2>&1 &&
        a shell cat /sdcard/ordo-e2e-ui.xml | grep -qE "$1"
}
between() {
    case "$1" in ''|*[!0-9]*) return 1;; esac
    test "$1" -gt "$2" -a "$1" -lt "$3"
}
# near POS EXPECTED [PLAYED_S]: POS lies at EXPECTED, give or take 2 s, plus at most PLAYED_S seconds the book may
# have played on since it was opened (default 28 s).
near() {
    case "$1:$2" in *[!0-9:]*|:|*:|*:) return 1;; esac
    test "$1" -ge "$(($2 - 2000))" -a "$1" -lt "$(($2 + ${3:-28} * 1000 + 2000))"
}
# Opens the folder in Ordo's file list and taps the file: audio opens in the player and plays; then pauses at once.
open_file() {
    a shell am start -W --activity-clear-task -a android.intent.action.VIEW -d "file://$1" -t inode/directory \
        -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" >/dev/null
    sleep 2; guard
    ui tap "$2" >/dev/null; wait_on viewer.audio.AudioPlayerActivity 8
}
seek_three_quarters() {
    # The bar does not move while the screen stays the same; the second dump can come back empty during a transition.
    [ -n "${xb:-}" ] && { a shell input tap $xb $y; sleep 1.5; return; }
    local try x1="" bottom="" x2="" top=""
    for try in 1 2 3 4 5; do
        top=$(ui bounds "artist|lyricsChip|queueChip" | awk '$4 > m { m = $4 } END { print m }')
        read -r x1 bottom _ _ < <(ui bounds elapsed | head -1)
        read -r _ _ x2 _ < <(ui bounds remaining | head -1)
        [ -n "$top" ] && [ "${x1:-0}" -gt 0 ] 2>/dev/null && [ "${x2:-0}" -gt 0 ] && [ -n "$bottom" ] && break
        top=""; sleep 1
    done
    [ -n "$top" ] || { echo "FAIL seek bar bounds stayed empty after 5 reads"; FAILS=$((FAILS + 1)); return 1; }
    y=$(((top + bottom) / 2)); xb=$((x1 + (x2 - x1) * 3 / 4))
    echo "INFO seek tap at $xb,$y (top $top, bar row $bottom, x $x1..$x2)"
    a shell input tap $xb $y; sleep 1.5
}
a shell am force-stop "$PKG"
open_file "$BOOK_DIR" book.wav
check_or_abort "the long file opens in the player" on viewer.audio.AudioPlayerActivity
media_wait PLAY 6
check "the first start is at the beginning" between "$(pos)" -1 15000
# The wave flows while the book plays and uiautomator waits for a still screen (empty dumps, farm 1.1.1): every screen
# read below happens paused. The bar seeks paused too.
media_key PAUSE 2
# The slider hides its own node from uiautomator: it lies between the artist line (or the pills under it) and the times.
seek_three_quarters
stored=$(pos)
# Three quarters of 21 min is 945 s; the slider's inset leaves a few seconds either way.
check "a tap on the bar seeks into the file (${stored:-?} ms)" between "$stored" 800000 1100000
sleep 3 # the position is written on pause; the preferences file is flushed in the background
back 2
open_file "$SONG_DIR" song.wav
media_wait PLAY 6
check "the 30-s file starts at the beginning" between "$(pos)" -1 15000
media_key PAUSE 2
back 2
opened=$SECONDS
open_file "$BOOK_DIR" book.wav
# The notice shows for 6 s from the moment the book is current: paused as soon as it plays, then read; the position
# check allows exactly the seconds that passed since the book was opened.
clock_of() { printf '%d:%02d' $(($1 / 60000)) $(($1 % 60000 / 1000)); }
# The notice shows the position the book was resumed at, which may round one second either side of the stored one.
notice_at="($(clock_of $((stored - 1000)))|$(clock_of "$stored")|$(clock_of $((stored + 1000))))"
media_wait PLAY 6
media_key PAUSE 2
check "it says where it continues, at the stored time $notice_at" \
    eventually 4 on_screen "(Continues at|Weiter bei) $notice_at"
now=$(pos)
check "after other playback the book goes on where it stopped ($stored -> $now ms, $((SECONDS - opened)) s after opening)" \
    near "$now" "$stored" "$((SECONDS - opened))"
# The same after the app was killed.
sleep 3
a shell am force-stop "$PKG"
opened=$SECONDS
open_file "$BOOK_DIR" book.wav
# Wait for playback (the session reports 0 until then) and tap the notice within its 6 s; the position check allows
# the seconds since opening.
media_wait PLAY 6
again=$(pos)
check "after the app was killed the book goes on at the stored position ($again ms)" \
    near "$again" "$now" "$((SECONDS - opened))"
# From the beginning: the snackbar's action seeks to 0 and playback goes on from there (played again after the tap).
media_key PAUSE 2
check_or_abort "the notice offers from the beginning and its action is tapped" \
    ui tap "Von vorn|From the beginning"
check_or_abort "the tapped resume notice closes" ui waitgone "Von vorn|From the beginning" 3
sleep 1.5
zero=$(pos)
check "from the beginning goes to 0 (${zero:-?} ms)" between "$zero" -1 15000
media_key PLAY 3; sleep 3 # deliberate: the playing time is the point
later=$(pos)
check "playback goes on from the beginning (${zero:-?} -> ${later:-?} ms)" \
    between "$later" "${zero:-}" 30000
# The queue moving on by itself starts the next file at 0, although it has a stored position: seek the book again,
# pause, then let the 12-s file in front of it (same folder, sorts first) run into it.
media_key PAUSE 2
seek_three_quarters
stored_again=$(pos)
check "the book has a stored position again (${stored_again:-?} ms)" between "$stored_again" 800000 1100000
sleep 3
back 2
open_file "$BOOK_DIR" a-intro.wav
media_wait PLAY 6
sleep 16
next=$(pos)
# The title from the media session: the playing screen's dump stays empty while the wave flows (farm 1.1.1).
session_title() { a shell dumpsys media_session | grep -A30 "package=$PKG" | grep -m1 -o 'description=.*' | tr -d '\r'; }
check "the long file follows by itself" eventually 8 eval 'session_title | grep -qF book'
check "the long file is playing after the automatic transition" playing
check "it starts at its beginning, not at its stored position (${next:-?} ms)" between "$next" -1 60000
media_key PAUSE 1
back 2
finish
