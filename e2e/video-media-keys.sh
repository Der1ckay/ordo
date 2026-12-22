#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# Media keys and the video (#303), WRITES: creates /storage/emulated/0/ordo-e2e-media-keys with two clips and a song made
# by ffmpeg on the host and removes it again.
# 1 A clip alone: PAUSE pauses it, PLAY_PAUSE plays it again, HEADSETHOOK (the headset button) pauses it.
# 2 The order that left "Media button session is null" (Tab S9, 11.12.2026): a song plays in Ordo Music, clip A opens,
#   Back, clip B opens at once. PAUSE, PLAY_PAUSE and HEADSETHOOK reach clip B, and Ordo Music does not start playing.
# 3 The song alone after the clips: PAUSE pauses it (the music keeps its keys).
# A real Bluetooth or wired headset needs a hand: SKIP.
. "$(dirname "$0")/lib.sh" "$@"
DIR=/storage/emulated/0/ordo-e2e-media-keys
tmp=$(mktemp -d); trap 'a shell "rm -rf $DIR"; rm -rf "$tmp"' EXIT
command -v ffmpeg >/dev/null || { echo "SKIP media keys (no ffmpeg on the host)"; exit 0; }

for c in a b; do
    ffmpeg -v error -f lavfi -i "testsrc=size=640x360:rate=25:duration=90" -f lavfi -i "sine=frequency=440:duration=90" \
        -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a aac -shortest "$tmp/clip-$c.mp4" \
        || echo "FAIL ffmpeg could not make clip-$c.mp4"
done
ffmpeg -v error -f lavfi -i "sine=frequency=330:duration=120" -c:a aac -metadata title="Keys Song" "$tmp/song.m4a" \
    || echo "FAIL ffmpeg could not make song.m4a"
a shell "rm -rf $DIR; mkdir -p $DIR"
a push "$tmp/." "$DIR/" >/dev/null

wake; grant; a logcat -b crash -c
a shell am force-stop "$PKG"
# state video|music: PlaybackState of Ordo's video session, or of its other (music) session.
state() {
    a shell dumpsys media_session | awk -v pkg="$PKG" -v want="$1" '
        /^    [^ ].*\(userId=/ { cur = ($0 ~ pkg) ? (($0 ~ /id\.video\./) ? "video" : "music") : "" }
        cur == want && /state=PlaybackState/ { match($0, /\{state=[A-Z_]+/); print substr($0, RSTART + 7, RLENGTH - 7); exit }'
}
is() { local i; for i in $(seq 1 12); do [ "$(state "$1")" = "$2" ] && return 0; sleep 0.5; done; return 1; }
music_not_playing() { sleep 1.5; [ "$(state music)" != PLAYING ]; }
key() { a shell input keyevent "KEYCODE_$1"; }
open_file() {
    a shell am start -W -a android.intent.action.VIEW -d "file://$DIR" -t inode/directory \
        -n "$PKG/me.zhanghai.android.files.filelist.FileListActivity" >/dev/null
    guard; ui wait "$1" 10 >/dev/null
    ui tap "$1" >/dev/null
}

# 1. A clip alone.
open_file clip-a.mp4
check_or_abort "clip A opens in the video player" wait_on viewer.video.VideoPlayerActivity 8
check_or_abort "clip A plays" is video PLAYING
key MEDIA_PAUSE
check "PAUSE pauses the clip" is video PAUSED
key MEDIA_PLAY_PAUSE
check "PLAY_PAUSE plays it again" is video PLAYING
key HEADSETHOOK
check "the headset button (HEADSETHOOK) pauses it" is video PAUSED
a shell am force-stop "$PKG"

# 2. Song, then clip A, Back, clip B at once.
open_file song.m4a
check_or_abort "the song plays in Ordo Music" is music PLAYING
open_file clip-a.mp4
wait_on viewer.video.VideoPlayerActivity 8; is video PLAYING
a shell input keyevent BACK; sleep 0.3
ui tap clip-b.mp4 >/dev/null
check_or_abort "clip B opens and plays" eval 'wait_on viewer.video.VideoPlayerActivity 8 && is video PLAYING'
sleep 1
echo "INFO $(a shell dumpsys media_session | grep -m1 'Media button session' | tr -s ' ')"
key MEDIA_PAUSE
check "PAUSE pauses clip B" is video PAUSED
key MEDIA_PLAY_PAUSE
check "PLAY_PAUSE plays clip B again" is video PLAYING
check "and Ordo Music stays quiet" music_not_playing
key HEADSETHOOK
check "the headset button pauses clip B" is video PAUSED
check "and Ordo Music still stays quiet" music_not_playing
back; back

# 3. The song alone again.
a shell am force-stop "$PKG"
open_file song.m4a
check_or_abort "the song plays again" is music PLAYING
back
key MEDIA_PAUSE
check "PAUSE pauses the song" is music PAUSED

echo "SKIP a real Bluetooth or wired headset (by hand)"
check "no crash in the whole run" test "$(crashes)" = 0
a shell am force-stop "$PKG"
finish
