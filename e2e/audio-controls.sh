#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: timeout=900
# Music player controls, WRITES: creates /storage/emulated/0/ordo-e2e-controls with three silent 16-bit stereo WAV files
# (01-one, 02-two, 03-three, 90 s each) and removes it again. Opened from the folder list: Next shows the second title and
# Previous the first again; Shuffle turns "on" and "off" (its description follows the player's state); Repeat walks
# Off -> All -> One -> Off; Play/Pause flips the media session between PLAYING and PAUSED; the queue sheet (toolbar
# overflow) lists the three titles and a tap on the third makes it the playing one; the favourite heart adds and removes
# the title (the toolbar entry changes its title, Snackbar "Added to favorites"), Favorites.m3u8 is put back; the sound
# sheet opens, and its sleep timer shows "min left" for 15 min and nothing for Off; "Edit info" opens the tag editor and Back
# returns to the player. The player's sound settings and timer are left as they were.
. "$(dirname "$0")/lib.sh" "$@"
DIR=/storage/emulated/0/ordo-e2e-controls
PLAYLISTS=/storage/emulated/0/Music/Playlists
FAVORITES_BEFORE=$(a shell "[ -f $PLAYLISTS/Favorites.m3u8 ] && echo yes" | tr -d '\r')
tmp=$(mktemp -d)
cleanup() {
    a shell am force-stop "$PKG"
    if [ "$FAVORITES_BEFORE" = yes ]; then a shell "sed -i /ordo-e2e-controls/d $PLAYLISTS/Favorites.m3u8"; else a shell "rm -f $PLAYLISTS/Favorites.m3u8"; fi
    a shell "rm -rf $DIR"; rm -rf "$tmp"
}
trap cleanup EXIT

python3 -I - "$tmp" <<'PY'
import pathlib, struct, sys, wave
root = pathlib.Path(sys.argv[1])
for name in ("01-one.wav", "02-two.wav", "03-three.wav"):
    with wave.open(str(root / name), "wb") as out:
        out.setnchannels(2); out.setsampwidth(2); out.setframerate(44100)
        out.writeframes(struct.pack("<hh", 0, 0) * (44100 * 90))
PY
a shell "rm -rf $DIR; mkdir -p $DIR"
for f in 01-one.wav 02-two.wav 03-three.wav; do push_checked "$tmp/$f" "$DIR/$f" || { echo "ABORT: push failed"; exit 3; }; done

wake; grant; a logcat -b crash -c
a shell am force-stop "$PKG"
pause_playback() { a shell input keyevent KEYCODE_MEDIA_PAUSE >/dev/null; }
# paused_ui: the playing screen changes every second, so each read is made on a paused player.
paused_ui() { pause_playback; sleep 0.3; ui "$@"; }
song() { paused_ui texts | awk -F'|' '$2 == "title" { print $1; exit }'; }
song_is() { local i; for i in 1 2 3 4 5 6; do [[ "$(song)" == $1 ]] && return 0; sleep 0.7; done; return 1; }
# player_menu ID TITLE: a toolbar entry by its id, or through the overflow when the bar has no room for it.
player_menu() {
    if paused_ui has "$1"; then ui tap "$1" >/dev/null
    else ui tap "Weitere Optionen|More options" >/dev/null; sleep 0.8; ui tap "$2" >/dev/null; fi
    sleep 1
}

a shell am start -W -a android.intent.action.VIEW -d "file://$DIR" -t inode/directory \
    -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" >/dev/null
guard
check_or_abort "the folder lists the first title" paused_ui wait 01-one.wav 10
paused_ui tap 01-one.wav >/dev/null; sleep 3; guard
check_or_abort "a tap opens the player" wait_on viewer.audio.AudioPlayerActivity 8
check "the player shows the first title" song_is "01-one*"

check "Next shows the second title" eval 'paused_ui tap next >/dev/null; song_is "02-two*"'
check "Previous shows the first title again" eval 'paused_ui tap previous >/dev/null; song_is "01-one*"'

check "Shuffle turns on (its description says so)" eval 'paused_ui tap shuffle >/dev/null; sleep 0.8; paused_ui has "Zufällige Reihenfolge an|Shuffle on"'
check "and off again" eval 'paused_ui tap shuffle >/dev/null; sleep 0.8; paused_ui has "Zufällige Reihenfolge aus|Shuffle off"'
check "Repeat starts off" paused_ui has "Wiederholen aus|Repeat off"
check "Repeat goes to all" eval 'paused_ui tap repeat >/dev/null; sleep 0.8; paused_ui has "Alle wiederholen|Repeat all"'
check "then to this title" eval 'paused_ui tap repeat >/dev/null; sleep 0.8; paused_ui has "Diesen Titel wiederholen|Repeat this song"'
check "and off again" eval 'paused_ui tap repeat >/dev/null; sleep 0.8; paused_ui has "Wiederholen aus|Repeat off"'

# The button's spot is read once, paused: a screen read while the title plays is unreliable.
read -r px1 py1 px2 py2 < <(paused_ui bounds playPause | head -1)
tap_pp() { guard; a shell input tap $(((px1 + px2) / 2)) $(((py1 + py2) / 2)); }
tap_pp; media_wait PLAY 4
check "Play starts the media session" eventually 6 session_playing
tap_pp; media_wait PAUSE 4
check "Pause stops it" eventually 6 eval '! session_playing'

# Queue sheet.
player_menu actionQueue "Warteschlange|Queue"
check_or_abort "the queue sheet opens and lists the third title" ui wait "03-three|03-three.wav" 6
check "it lists the first title" ui has "01-one|01-one.wav"
check "it lists the third title" ui has "03-three|03-three.wav"
ui tap "03-three|03-three.wav" >/dev/null; sleep 1.5
back 1
check "a tap on the third title plays it" song_is "03-three*"

# Favourite heart.
check "the heart is offered" paused_ui has actionFavorite
paused_ui tap actionFavorite >/dev/null
check "adding says so" ui see "Zu Favoriten hinzugefügt|Added to favorites"
check "the entry now offers to remove it" eventually 6 eval 'paused_ui has "Aus Favoriten entfernen|Remove from favorites"'
check "Favorites.m3u8 holds the title" eventually 6 eval 'a shell "cat $PLAYLISTS/Favorites.m3u8" | grep -q 03-three.wav'
sleep 3 # the Snackbar's own time
paused_ui tap actionFavorite >/dev/null
check "removing says so" ui see "Aus Favoriten entfernt|Removed from favorites"
check "Favorites.m3u8 no longer holds it" eventually 6 eval '! a shell "cat $PLAYLISTS/Favorites.m3u8 2>/dev/null" | grep -q 03-three.wav'

# Sound sheet and its sleep timer.
paused_ui tap actionSound >/dev/null
check_or_abort "the sound sheet opens" ui wait "Equalizer" 6
# On a landscape phone (A15) twelve swipes from the top ended at the balance card; the sleep card is six cards on.
check "the sleep card reaches 15 min" scroll_to sleepOption1 30
ui tap sleepOption1 >/dev/null; sleep 1.5
check "15 min starts the timer (min left)" eval 'ui texts | grep -Eq "(Noch [0-9]+ Min\.|[0-9]+ min left)"'
ui tap sleepOption0 >/dev/null; sleep 1.5
check "Off cancels it" eval '! ui texts | grep -Eq "(Noch [0-9]+ Min\.|[0-9]+ min left)"'
back 1
check "Back closes the sheet and the player is there" on viewer.audio.AudioPlayerActivity

# Edit info and back.
player_menu actionEditTags "Infos bearbeiten|Edit info"
check "Edit info opens the tag editor" wait_on viewer.audio.MusicTagEditorActivity 6
back 1.5
ui has "Verwerfen|Discard" && { ui tap "Verwerfen|Discard" >/dev/null; sleep 1; }
check "Back returns to the player" on viewer.audio.AudioPlayerActivity
finish
