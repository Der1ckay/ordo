#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: needs=shots timeout=600
# Mini player on the home screen and in the file list (#258), WRITES: creates /storage/emulated/0/ordo-e2e-mini with
# a WAV and removes it afterwards. Plays the song, goes back to home: the bar names the song, pauses, opens the
# player, and its X ends playback and hides the bar. The same again in the file list; with nothing playing neither
# screen shows a bar, and no notification of the playback service appears because of it.
. "$(dirname "$0")/lib.sh" "$@"
DIR=/storage/emulated/0/ordo-e2e-mini
PLAYER=viewer.audio.AudioPlayerActivity
LIST=me.zhanghai.android.files.filelist.FileListActivity
tmp=$(mktemp -d); trap 'a shell "rm -rf $DIR"; rm -rf "$tmp"' EXIT

python3 - "$tmp" <<'PY'
import pathlib, struct, sys, wave
with wave.open(str(pathlib.Path(sys.argv[1]) / "mini-song.wav"), "wb") as out:
    out.setnchannels(2); out.setsampwidth(2); out.setframerate(44100)
    out.writeframes(struct.pack("<hh", 24, -24) * (44100 * 120))
PY
a shell "rm -rf $DIR; mkdir -p $DIR"
a push "$tmp/mini-song.wav" "$DIR/" >/dev/null

session_state() { a shell dumpsys media_session | grep -A25 "package=$PKG" | grep -q "state=$1"; }
playing() { eventually 10 session_state PLAYING; }
paused() { eventually 5 session_state PAUSED; }
ended() { eventually 5 eval '! session_state PLAYING && ! session_state PAUSED'; }
bar() { eventually 5 ui visible miniPlayer; }
bar_gone() { eventually 5 eval '! ui visible miniPlayer'; }
bar_names_song() { ui texts | grep -Eq "\|miniPlayer\|(Läuft gerade|Now playing): .*mini-song"; }
close_x() { ui tap "Wiedergabe beenden|Stop playback"; }
service_gone() { ! a shell dumpsys activity services "$PKG" | grep -q AudioPlaybackService; }
notification_shown() { a shell dumpsys notification --noredact | grep -q "pkg=$PKG.*MediaStyle\|pkg=$PKG.*Ordo.*mini-song"; }

# Plays the song from the folder page, then leaves the player with Back.
start_song() {
    a shell am start -W -a android.intent.action.VIEW -d "file://$DIR" -t inode/directory -n "$PKG/$LIST" >/dev/null
    guard
    ui wait mini-song.wav 10 >/dev/null || return 1
    ui tap mini-song.wav >/dev/null
    wait_on $PLAYER 8 && playing
}

launch
# Nothing plays and the service is not running: no bar on the home screen, no notification made by the bar.
check "home shows no bar without playback" eval '! ui visible miniPlayer'
check "asking for the bar starts no playback notification" eval '! notification_shown'

check_or_abort "the song plays" start_song
back 2
# Back from the player lands in the folder page; one more Back, then home, whichever page is below.
n=0
until on home.HomeActivity; do back 2; [ $((++n)) -ge 4 ] && break; done
check_or_abort "back reaches the home screen" on home.HomeActivity
check "the bar shows on the home screen" bar
check "the bar names the song" bar_names_song
check "the song still plays" session_state PLAYING
check "the bar pauses" ui tap playPause
check "playback is paused" paused
check "the bar plays again" ui tap playPause
check "playback runs again" playing
check "the bar opens the player" eval 'ui tap miniPlayer && wait_on '"$PLAYER"' 6'
back 2
check_or_abort "back returns to the home screen" wait_on home.HomeActivity 6
check "the bar is still there" bar
check "the close button is in the bar" ui has "Wiedergabe beenden|Stop playback"
check "X closes the bar" eval 'close_x && bar_gone'
check "X ended the playback" ended
check "no media notification is left" eval '! notification_shown'
check "the playback service is gone" eventually 8 service_gone

# The same in the file list.
check_or_abort "the song plays again" start_song
back 2
check "the folder page is in front" on filelist.FileListActivity
check "the file list shows the bar" bar
check "the file list bar names the song" bar_names_song
check "the file list bar pauses" ui tap playPause
check "playback is paused (file list)" paused
check "the file list bar opens the player" eval 'ui tap miniPlayer && wait_on '"$PLAYER"' 6'
back 2
check_or_abort "back returns to the folder page" wait_on filelist.FileListActivity 6
check "X closes the file list bar" eval 'close_x && bar_gone'
check "X ended the playback (file list)" ended
check "the playback service is gone (file list)" eventually 8 service_gone
check "the last row is still reachable and the list intact" ui has mini-song.wav
a shell am force-stop "$PKG"
finish
