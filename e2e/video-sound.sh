#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# Video sound, WRITES: creates /storage/emulated/0/ordo-e2e-video-sound with two clips made by ffmpeg on the host
# (H.264 with a 5.1 AAC track (German) and a stereo AAC track (English); H.264 with AC3 5.1) and removes it again.
# ⋮ › Sound opens the sheet with "Only for videos", the 5.1 note, Clear dialogue, Night mode and Mono; each switch on
# keeps the film playing (dumpsys media_session state=PLAYING), Strong too; ⋮ › Audio track lists both tracks with
# their language, "5.1" and "Stereo"; choosing English keeps it playing; "Sound later" twice says 100 ms later and it
# plays on, the sheet names the output it applies to; a tap on the value goes back to 0 ms; 50 ms later survives a
# restart (kept per output device) and Reset clears it. The AC3 clip on a device without an AC3 decoder marks its track as
# not playable. Everything is switched off again at the end. Whether it sounds right needs ears: SKIP, by hand.
. "$(dirname "$0")/lib.sh" "$@"
DIR=/storage/emulated/0/ordo-e2e-video-sound
tmp=$(mktemp -d); trap 'a shell "rm -rf $DIR"; rm -rf "$tmp"' EXIT
command -v ffmpeg >/dev/null || { echo "SKIP video sound (no ffmpeg on the host)"; exit 0; }

# 120 s: on the Tab the effect and track steps take longer than 30 s, the film ended before the track switch (20.11.2026).
ffmpeg -v error -f lavfi -i "testsrc=size=1280x720:rate=30:duration=120" \
    -f lavfi -i "sine=frequency=440:duration=120" -f lavfi -i "sine=frequency=660:duration=120" \
    -filter_complex "[1:a]pan=5.1|FL=c0|FR=c0|FC=c0|LFE=c0|BL=c0|BR=c0[s51]" \
    -map 0:v -map "[s51]" -map 2:a -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a aac -b:a 192k \
    -ac:a:1 2 -metadata:s:a:0 language=deu -metadata:s:a:1 language=eng -shortest "$tmp/01-surround.mp4" \
    || echo "FAIL ffmpeg could not make 01-surround.mp4"
ffmpeg -v error -f lavfi -i "testsrc=size=640x360:rate=25:duration=10" -f lavfi -i "sine=frequency=550:duration=10" \
    -ac 6 -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a ac3 -shortest "$tmp/02-ac3.mkv" \
    || echo "FAIL ffmpeg could not make 02-ac3.mkv"
a shell "rm -rf $DIR; mkdir -p $DIR"
a push "$tmp/." "$DIR/" >/dev/null

wake; grant; a logcat -b crash -c
a shell am force-stop "$PKG"
session() {
    local d; d=$(a shell dumpsys media_session)
    { grep -A25 "id\.video\.[-0-9a-f]* $PKG" <<<"$d" || grep -A25 "package=$PKG" <<<"$d"; } | grep -m1 'state=PlaybackState'
}
playing() { session | grep -q 'state=PLAYING'; }
wait_playing() { local i; for i in $(seq 1 16); do playing && return 0; sleep 0.5; done; return 1; }
open_clip() {
    a shell am start -W -a android.intent.action.VIEW -d "file://$DIR" -t inode/directory \
        -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" >/dev/null
    guard; ui wait "$1" 10 >/dev/null
    ui tap "$1" >/dev/null; wait_on viewer.video.VideoPlayerActivity 8
}
# ⋮ › entry, also while the film plays (video_menu in lib.sh).
menu() { video_menu "$1"; }
# The sheet is longer than a phone screen: scrolled until the switch shows.
# The sheet scrolls by a quick screen-wide swipe (swipe_up), not scroll_to: in the curve each band is a scrollable
# (SeekBar) node, the deepest one wins in scroll_to, and its slow short swipe drags that band instead (31 Hz +12 dB, A15).
sheet_to() { local i; for i in $(seq 1 "${2:-6}"); do ui has "$1" && return 0; swipe_up; done; ui has "$1"; }
switch_set() {
    sheet_to "$1" || return 1
    local checked=0; ui checked "$1" && checked=1
    if [ "$checked" != "$2" ]; then ui tap "$1" >/dev/null; sleep 1.5; fi
}
switch_on() { switch_set "$1" 1; }
switch_off() { switch_set "$1" 0; }
# part REGEX: a text, id or description on screen contains it (notes and track lines are longer than their key words).
part() { ui texts | grep -E -- "$1" >/dev/null; }

# 1. The sound sheet.
open_clip 01-surround.mp4
check "the surround clip plays" wait_playing
menu "Klang|Sound"
check "the sound sheet opens with its own settings" part "^(Nur für Videos|Only for videos)"
# Before changing effects, their saved state may already hold back the system's spatializer.
# Full English/German resource texts only; once Clear dialogue is on, system pass-through is not valid.
surround_note() {
    local mix='File Explorer mix: 5\.1 sound is mixed for two speakers, with voices kept clear|Datei-Explorer-Abmischung: 5\.1-Ton wird für zwei Lautsprecher gemischt, Stimmen bleiben klar'
    local held="File Explorer mix: 5\.1 sound is mixed by File Explorer while clear dialogue, night mode or mono is on, instead of the system's spatial audio|Datei-Explorer-Abmischung: Solange Dialog-Verstärker, Nachtmodus oder Mono an sind, mischt Datei-Explorer den 5\.1-Ton statt des Raumklangs vom System"
    local system='System spatial audio: 5\.1 sound goes to Android unchanged|Raumklang vom System: 5\.1-Ton geht unverändert an Android'
    local virtual='Virtual surround: 5\.1 sound plays as speakers around you|Virtueller Raumklang: 5\.1-Ton spielt wie Lautsprecher um dich herum'
    local valid="$mix|$held|$virtual"
    [ "$1" = saved ] && valid="$valid|$system"
    part "^($valid)\|surroundNote\|$"
}
sheet_to surroundNote # below the curve and the presets on a landscape phone (A15, qa8)
check "a 5.1 track says how it is played (Ordo mix, virtual or system surround)" surround_note saved
switch_on "Dialog-Verstärker|Clear dialogue"
check "with Clear dialogue on it plays on" wait_playing
# The note is above the switches: reopen at the top instead of scrolling further down looking for it.
back; menu "Klang|Sound"
sheet_to surroundNote
check "Clear dialogue keeps the 5.1 mix in Ordo" surround_note effects
sheet_to dialogStrong; ui tap dialogStrong >/dev/null; sleep 1.5  # "Strong" alone is also the bass boost's
check "with Clear dialogue strong it plays on" wait_playing
switch_on "Nachtmodus|Night mode"
check "with Night mode on it plays on" wait_playing
switch_on "Mono-Audio|Mono audio"
check "with Mono on it plays on" wait_playing
ui tap "Mehr links|More left" >/dev/null 2>&1; sleep 1
check "balance and all effects at once: still playing" wait_playing
check "no crash with every effect on" test "$(crashes)" = 0
back

# 2. The audio track sheet and A/V sync.
menu "Tonspur|Audio track"
check "both tracks are listed by language" eval 'ui has "Deutsch|German" && ui has "Englisch|English"'
check "channels are named" eval 'part "· 5\.1\|" && part "· Stereo\|"'
ui tap "Englisch|English" >/dev/null; sleep 2
check "the English track plays" wait_playing
menu "Tonspur|Audio track"
# On a landscape phone the sync row lies below the two tracks: scrolled into sight first.
scroll_to "Ton später|Sound later" 3 >/dev/null
ui tap "Ton später|Sound later" >/dev/null
ui tap "Ton später|Sound later" >/dev/null
check "two steps later say 100 ms" ui see "Ton 100 ms später|Sound 100 ms later"
check "with the sound 100 ms later it plays on" wait_playing
check "the sync says which output it applies to" part "^(Gilt für|Applies to): "
ui tap "Ton 100 ms später|Sound 100 ms later" >/dev/null; sleep 1
check "a tap on the value puts it back in sync" part "^(Synchron|In sync)"
# Kept per output device (0.18.0): still there after the app is closed, also for another film; Reset clears it.
ui tap "Ton später|Sound later" >/dev/null; sleep 1 # deliberate: the choice is taken over before the next step leaves the screen
back
a shell am force-stop "$PKG"
open_clip 02-ac3.mkv; sleep 2
menu "Tonspur|Audio track"
check "the output's delay is back after a restart" scroll_to "Ton 50 ms später|Sound 50 ms later" 3
scroll_to "Zurücksetzen|Reset" 3 >/dev/null
ui tap "Zurücksetzen|Reset" >/dev/null; sleep 1 # deliberate: the row is redrawn before it is read
check "Reset puts it back in sync" part "^(Synchron|In sync)"
back; back 2
open_clip 01-surround.mp4
check "the surround clip plays again" wait_playing

# 3. Everything off again, so the next run and the owner start clean.
menu "Klang|Sound"
switch_off "Dialog-Verstärker|Clear dialogue"
switch_off "Nachtmodus|Night mode"
switch_off "Mono-Audio|Mono audio"
ui tap "Mehr rechts|More right" >/dev/null 2>&1; sleep 1 # deliberate: the choice is taken over before the next step leaves the screen
back; back 2

# 4. An AC3 track this device cannot decode is marked, not hidden.
open_clip 02-ac3.mkv
sleep 2
menu "Tonspur|Audio track"
if part "nicht abspielbar|can't play"; then
    pass "the AC3 track is marked as not playable here"
else
    check "the AC3 track plays (this device decodes AC3)" eval 'part "AC-?3" && wait_playing'
fi
back; back 2

echo "SKIP how dialogue, night mode and the 5.1 mix sound (by ear, with headphones and the speaker)"
check "no crash in the whole run" test "$(crashes)" = 0
a shell am force-stop "$PKG"
finish
